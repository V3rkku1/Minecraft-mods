package dev.kipower;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityFeatureRendererRegistrationCallback;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.util.Hand;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.random.Random;
import net.minecraft.util.math.Vec3d;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

import static dev.kipower.KiPower.*;

public class KiClient implements ClientModInitializer {
    static KeyBinding chargeKey, kameKey, ssjKey, uiKey, tpKey;
    static boolean chargeDown, kameDown;
    static float ki, maxKi = 100;
    static long ticks;
    static float shake, shakeYaw, shakePitch;
    static int flash, flashLen, flashColor;

    /** Another player's (or our own) state; {@code since} = tick its current form began, for the power-up burst. */
    record St(int flags, int charge, long seen, long since) {}
    record Beam(float len, float width, int age, int total, long seen) {}
    record Fx(int kind, Vec3d pos, float size, int color, long start) {}
    static final Map<Integer, St> STATES = new HashMap<>();
    static final Map<Integer, Beam> BEAMS = new HashMap<>();
    static final List<Fx> FXS = new ArrayList<>();

    public static int flags(int id) { St s = STATES.get(id); return s == null ? 0 : s.flags; }

    static KeyBinding key(String name, int code) {
        return KeyBindingHelper.registerKeyBinding(new KeyBinding("key.kipower." + name, InputUtil.Type.KEYSYM, code, "key.categories.kipower"));
    }

    static void on(CustomPayload.Id<Raw> id, BiConsumer<MinecraftClient, PacketByteBuf> h) {
        ClientPlayNetworking.registerGlobalReceiver(id, (pl, ctx) -> h.accept(ctx.client(), pl.buf()));
    }

    static void send(int action) {
        PacketByteBuf b = PacketByteBufs.create();
        b.writeByte(action);
        ClientPlayNetworking.send(Raw.of(KEY, b));
    }

    @Override
    public void onInitializeClient() {
        chargeKey = key("charge", GLFW.GLFW_KEY_C);
        kameKey = key("kame", GLFW.GLFW_KEY_R);
        ssjKey = key("ssj", GLFW.GLFW_KEY_G);
        uiKey = key("ui", GLFW.GLFW_KEY_V);
        tpKey = key("tp", GLFW.GLFW_KEY_X);

        on(KI, (c, b) -> { float k = b.readFloat(), m = b.readFloat(); c.execute(() -> { ki = k; maxKi = m; }); });
        on(STATE, (c, b) -> {
            int id = b.readInt(), f = b.readUnsignedByte(), ch = b.readUnsignedByte();
            c.execute(() -> {
                St old = STATES.get(id);
                int form = f & (SSJ | UI);
                long since = old != null && (old.flags & (SSJ | UI)) == form ? old.since : ticks;
                STATES.put(id, new St(f, ch, ticks, since));
            });
        });
        on(BEAM, (c, b) -> {
            int id = b.readInt();
            float len = b.readFloat(), w = b.readFloat();
            int age = b.readUnsignedByte(), total = b.readUnsignedByte();
            c.execute(() -> BEAMS.put(id, new Beam(len, w, age, total, ticks)));
        });
        on(FX, (c, b) -> {
            int kind = b.readByte();
            Vec3d at = new Vec3d(b.readDouble(), b.readDouble(), b.readDouble());
            float size = b.readFloat();
            int color = b.readInt(), owner = b.readInt();
            c.execute(() -> {
                FXS.add(new Fx(kind, at, size, color, ticks));
                if (c.player == null) return;
                double d = c.player.getPos().distanceTo(at);
                if (kind == FX_BURST || kind == FX_IMPACT) shake = Math.max(shake, (float) (size * 1.2 * Math.max(0, 1 - d / (size * 6))));
                if (kind == FX_BURST && owner == c.player.getId()) { flash = flashLen = 10; flashColor = color; }
            });
        });
        ClientPlayConnectionEvents.DISCONNECT.register((h, c) -> { STATES.clear(); BEAMS.clear(); FXS.clear(); });

        ClientTickEvents.END_CLIENT_TICK.register(KiClient::tick);
        HudRenderCallback.EVENT.register(KiClient::hud);
        LivingEntityFeatureRendererRegistrationCallback.EVENT.register((type, renderer, helper, ctx) -> {
            if (renderer instanceof PlayerEntityRenderer pr) helper.register(new Hair(pr));
        });
        Render.register();
    }

    static void tick(MinecraftClient c) {
        ticks++;
        STATES.values().removeIf(s -> ticks - s.seen > 10);
        BEAMS.values().removeIf(b -> ticks - b.seen > 2);
        FXS.removeIf(f -> ticks - f.start > 30);
        if (c.player == null || c.world == null) return;
        // Held keys: tell the server when they go down and up (opening a screen releases them).
        boolean ch = chargeKey.isPressed(), km = kameKey.isPressed();
        if (ch != chargeDown) send(ch ? A_CHARGE_ON : A_CHARGE_OFF);
        if (km != kameDown) send(km ? A_KAME_ON : A_KAME_OFF);
        chargeDown = ch; kameDown = km;
        while (ssjKey.wasPressed()) send(A_SSJ);
        while (uiKey.wasPressed()) send(A_UI);
        while (tpKey.wasPressed()) { send(A_TP); c.player.swingHand(Hand.MAIN_HAND); }

        float y = shake > 0.05f ? (c.player.getRandom().nextFloat() - 0.5f) * shake : 0, pt = shake > 0.05f ? (c.player.getRandom().nextFloat() - 0.5f) * shake : 0;
        c.player.setYaw(c.player.getYaw() - shakeYaw + y);
        c.player.setPitch(c.player.getPitch() - shakePitch + pt);
        shakeYaw = y; shakePitch = pt; shake *= 0.82f;
        if (flash > 0) flash--;
        if ((flags(c.player.getId()) & KAME_FIRE) != 0) shake = Math.max(shake, 0.6f);

        for (var en : STATES.entrySet()) if (c.world.getEntityById(en.getKey()) instanceof PlayerEntity p) particles(c, p, en.getValue());
    }

    static void particles(MinecraftClient c, PlayerEntity p, St s) {
        var w = c.world;
        Random r = p.getRandom();
        Vec3d at = p.getPos();
        int f = s.flags;
        if ((f & (CHARGE | SSJ | UI)) != 0 && r.nextInt((f & CHARGE) != 0 ? 1 : 3) == 0) { // ground chunks lifted by the aura
            BlockState below = w.getBlockState(p.getBlockPos().down());
            if (!below.isAir()) w.addParticle(new BlockStateParticleEffect(ParticleTypes.BLOCK, below),
                    at.x + (r.nextDouble() - 0.5) * 3, at.y + 0.1, at.z + (r.nextDouble() - 0.5) * 3, 0, 0.3 + r.nextDouble() * 0.4, 0);
        }
        if ((f & CHARGE) != 0) {
            double a = r.nextDouble() * Math.PI * 2;
            w.addParticle(ParticleTypes.POOF, at.x + Math.cos(a) * 0.6, at.y + 0.05, at.z + Math.sin(a) * 0.6, Math.cos(a) * 0.25, 0.01, Math.sin(a) * 0.25);
            w.addParticle(new DustParticleEffect(new Vector3f(0.6f, 0.85f, 1f), 1f), at.x + (r.nextDouble() - 0.5), at.y + r.nextDouble() * 2, at.z + (r.nextDouble() - 0.5), 0, 0.15, 0);
        }
        if ((f & SSJ) != 0) {
            if (r.nextBoolean()) w.addParticle(ParticleTypes.ELECTRIC_SPARK, at.x + (r.nextDouble() - 0.5) * 1.2, at.y + r.nextDouble() * 2.2, at.z + (r.nextDouble() - 0.5) * 1.2, (r.nextDouble() - 0.5) * 0.4, (r.nextDouble() - 0.5) * 0.4, (r.nextDouble() - 0.5) * 0.4);
            w.addParticle(new DustParticleEffect(new Vector3f(1f, 0.82f, 0.2f), 1.3f), at.x + (r.nextDouble() - 0.5) * 1.1, at.y + r.nextDouble() * 1.5, at.z + (r.nextDouble() - 0.5) * 1.1, 0, 0.2, 0);
        }
        if ((f & UI) != 0) {
            if (ticks % 2 == 0) w.addParticle(ParticleTypes.END_ROD, at.x + (r.nextDouble() - 0.5) * 1.4, at.y + r.nextDouble() * 2, at.z + (r.nextDouble() - 0.5) * 1.4, 0, 0.03, 0);
            w.addParticle(new DustParticleEffect(new Vector3f(0.8f, 0.85f, 1f), 0.9f), at.x + (r.nextDouble() - 0.5) * 1.2, at.y + r.nextDouble() * 2, at.z + (r.nextDouble() - 0.5) * 1.2, 0, 0.1, 0);
        }
        if ((f & KAME_CHARGE) != 0) { // sparks pulled into the ball
            Vec3d b = ballPos(p, 1);
            for (int i = 0; i < 2; i++) {
                Vec3d o = new Vec3d(r.nextDouble() - 0.5, r.nextDouble() - 0.5, r.nextDouble() - 0.5).normalize().multiply(1.6);
                w.addParticle(ParticleTypes.ELECTRIC_SPARK, b.x + o.x, b.y + o.y, b.z + o.z, -o.x * 0.22, -o.y * 0.22, -o.z * 0.22);
            }
        }
    }

    /** Where the charging beam ball floats: cupped at the right hip. */
    static Vec3d ballPos(PlayerEntity p, float td) {
        float yaw = MathHelper.lerp(td, p.prevBodyYaw, p.bodyYaw) * MathHelper.RADIANS_PER_DEGREE;
        Vec3d fwd = new Vec3d(-Math.sin(yaw), 0, Math.cos(yaw)), right = new Vec3d(-Math.cos(yaw), 0, -Math.sin(yaw));
        return p.getLerpedPos(td).add(0, 0.95, 0).add(right.multiply(0.5)).add(fwd.multiply(0.3));
    }

    static void hud(DrawContext g, RenderTickCounter t) {
        MinecraftClient c = MinecraftClient.getInstance();
        int W = g.getScaledWindowWidth(), H = g.getScaledWindowHeight();
        if (flash > 0) g.fill(0, 0, W, H, (int) (220f * flash / flashLen) << 24 | flashColor & 0xFFFFFF);
        if (c.player == null || c.options.hudHidden) return;
        var tr = c.textRenderer;
        int f = flags(c.player.getId()), x = 6, y = 6, bw = 120;
        int from = (f & UI) != 0 ? 0x8899CC : (f & SSJ) != 0 ? 0xFF9A10 : 0x2060FF;
        int to = (f & UI) != 0 ? 0xF0F4FF : (f & SSJ) != 0 ? 0xFFF060 : 0x80E0FF;
        float pulse = 0.85f + 0.15f * MathHelper.sin(ticks * 0.3f);
        g.fill(x - 2, y - 2, x + bw + 2, y + 10, 0xB0000000);
        int fillW = (int) (bw * Math.min(1, ki / Math.max(1, maxKi)));
        for (int i = 0; i < fillW; i++) { // gradient bar, brighter on top
            int col = lerpColor(from, to, i / (float) bw, pulse);
            g.fill(x + i, y, x + i + 1, y + 8, 0xFF000000 | col);
            g.fill(x + i, y, x + i + 1, y + 2, 0x60FFFFFF);
        }
        g.drawTextWithShadow(tr, "KI " + (int) ki + " / " + (int) maxKi, x + 3, y, 0xFFFFFF);
        int ly = y + 13;
        if ((f & (SSJ | UI)) != 0) {
            g.drawTextWithShadow(tr, (f & UI) != 0 ? "ULTRA INSTINCT" : "SUPER SAIYAN", x, ly, (f & UI) != 0 ? 0xDDE6FF : 0xFFD030);
            ly += 10;
        }
        St me = STATES.get(c.player.getId());
        if (me != null && (f & KAME_CHARGE) != 0) {
            g.drawTextWithShadow(tr, "KAMEHAMEHA " + me.charge * 100 / KAME_MAX + "%", x, ly, 0x80D0FF);
            ly += 10;
        }
        if (c.player.isCreative()) return;
        String[][] locked = {{"Super Saiyan", ssjKey.getBoundKeyLocalizedText().getString(), "" + SSJ_NEED},
                {"Instant Transmission", tpKey.getBoundKeyLocalizedText().getString(), "" + TP_NEED},
                {"Ultra Instinct", uiKey.getBoundKeyLocalizedText().getString(), "" + UI_NEED}};
        for (String[] l : locked) if (maxKi < Integer.parseInt(l[2])) {
            g.drawTextWithShadow(tr, "[" + l[1] + "] " + l[0] + ": " + l[2] + " max Ki", x, ly, 0x777777);
            ly += 10;
        }
    }

    static int lerpColor(int a, int b, float t, float bright) {
        int r = (int) (MathHelper.lerp(t, a >> 16 & 255, b >> 16 & 255) * bright), gg = (int) (MathHelper.lerp(t, a >> 8 & 255, b >> 8 & 255) * bright), bb = (int) (MathHelper.lerp(t, a & 255, b & 255) * bright);
        return Math.min(255, r) << 16 | Math.min(255, gg) << 8 | Math.min(255, bb);
    }

    static boolean firstPerson(Entity e) {
        MinecraftClient c = MinecraftClient.getInstance();
        return e == c.getCameraEntity() && c.options.getPerspective().isFirstPerson();
    }
}
