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
    static KeyBinding chargeKey, useKey, formKey, wheelKey;
    static boolean chargeDown, useDown, jumpDown;
    static float ki, maxKi = 100;
    static int kameCd, tpCd, bombCd, discCd, tech, using = -1;
    static long lastJump = -100;
    static int formHold = -1; // ticks the form key is held: a tap steps up, a hold opens the form wheel
    public static int jumpHold = -1, forceJump; // super jump: ticks jump held on the ground (-1 = not charging)

    /** Techniques on the wheel. off = action sent when the use key is released, -1 for tap techniques. */
    record Tech(String name, int need, int on, int off, int color) {}
    static final Tech[] TECHS = {
            new Tech("Ki Blast", 0, A_BLAST_ON, A_BLAST_OFF, 0x50B0FF),
            new Tech("Kamehameha", 0, A_KAME_ON, A_KAME_OFF, 0x60C8FF),
            new Tech("Instant Transmission", TP_NEED, A_TP, -1, 0xBFF4FF),
            new Tech("Spirit Bomb", BOMB_NEED, A_BOMB_ON, A_BOMB_OFF, 0xC0F0FF),
            new Tech("Final Flash", BEAM_NEED[1], A_FLASH_ON, A_KAME_OFF, 0xFFE040),
            new Tech("Destructo Disc", DISC_NEED, A_DISC_ON, A_DISC_OFF, 0xFFF4A0),
            new Tech("Galick Gun", BEAM_NEED[2], A_GALICK_ON, A_KAME_OFF, 0xC070FF),
            new Tech("Special Beam Cannon", BEAM_NEED[3], A_CANNON_ON, A_KAME_OFF, 0xFFF080)};

    static boolean unlocked(Tech t) { return unlocked(t.need); }

    static boolean unlocked(int need) { return maxKi >= need || MinecraftClient.getInstance().player != null && MinecraftClient.getInstance().player.isCreative(); }

    static int cooldown(int i) { return i == 1 || i == 4 || i == 6 || i == 7 ? kameCd : i == 2 ? tpCd : i == 3 ? bombCd : i == 5 ? discCd : 0; }
    static long ticks;
    static float shake, shakeYaw, shakePitch;
    static int flash, flashLen, flashColor;

    /** Another player's (or our own) state; {@code since} = tick its current form began, for the power-up burst. */
    record St(int flags, int charge, long seen, long since) {}
    record Beam(float len, float width, int age, int total, long seen) {}
    record Fx(int kind, Vec3d pos, Vec3d to, float size, int color, int owner, long start) {}
    record Shot(Vec3d pos, Vec3d vel, int color, long start, float disc) {} // disc > 0: Destructo Disc radius
    /** Spirit Bomb: prev/pos for smooth motion between server updates. */
    record Bomb(Vec3d prev, Vec3d pos, float r, boolean thrown, long seen) {}
    static final Map<Integer, Shot> SHOTS = new HashMap<>();
    static final Map<Integer, Bomb> BOMBS = new HashMap<>();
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

    static void send(int action) { send(action, 0); }

    static void send(int action, int arg) {
        PacketByteBuf b = PacketByteBufs.create();
        b.writeByte(action);
        if (action == A_FORM) b.writeByte(arg);
        ClientPlayNetworking.send(Raw.of(KEY, b));
    }

    @Override
    public void onInitializeClient() {
        chargeKey = key("charge_ki", GLFW.GLFW_KEY_LEFT_ALT); // C and X are vanilla hotbar keys: a shared key goes to only one binding
        useKey = key("technique", GLFW.GLFW_KEY_R);
        formKey = key("transform", GLFW.GLFW_KEY_G);
        wheelKey = key("wheel", GLFW.GLFW_KEY_V);

        on(KI, (c, b) -> {
            float k = b.readFloat(), m = b.readFloat();
            int kc = b.readShort(), tc = b.readShort(), bc = b.readShort(), dc = b.readShort();
            c.execute(() -> { ki = k; maxKi = m; kameCd = kc; tpCd = tc; bombCd = bc; discCd = dc; });
        });
        on(STATE, (c, b) -> {
            int id = b.readInt(), f = b.readInt(), ch = b.readUnsignedByte();
            c.execute(() -> {
                St old = STATES.get(id);
                int form = Forms.of(f);
                long since = old != null && Forms.of(old.flags) == form ? old.since : ticks;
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
            Vec3d at = new Vec3d(b.readDouble(), b.readDouble(), b.readDouble()), to = new Vec3d(b.readDouble(), b.readDouble(), b.readDouble());
            float size = b.readFloat();
            int color = b.readInt(), owner = b.readInt();
            c.execute(() -> {
                FXS.add(new Fx(kind, at, to, size, color, owner, ticks));
                if (c.player == null) return;
                if (kind == FX_CRATER || kind == FX_IMPACT) debris(c, at, size);
                double d = c.player.getPos().distanceTo(at);
                if (kind == FX_BURST || kind == FX_IMPACT || kind == FX_CRATER || kind == FX_DOME) shake = Math.max(shake, (float) (size * 1.2 * Math.max(0, 1 - d / (size * 6))));
                if (kind == FX_BURST && owner == c.player.getId()) { flash = flashLen = 10; flashColor = color; }
            });
        });
        on(BLASTS, (c, b) -> {
            int kind = b.readByte(), id = b.readInt();
            if (kind == 1) { c.execute(() -> SHOTS.remove(id)); return; }
            Vec3d pos = new Vec3d(b.readDouble(), b.readDouble(), b.readDouble()), vel = new Vec3d(b.readFloat(), b.readFloat(), b.readFloat());
            int color = b.readInt();
            float disc = kind == 2 ? b.readFloat() : 0;
            c.execute(() -> SHOTS.put(id, new Shot(pos, vel, color, ticks, disc)));
        });
        on(BOMB, (c, b) -> {
            int owner = b.readInt(), state = b.readByte();
            Vec3d pos = new Vec3d(b.readDouble(), b.readDouble(), b.readDouble());
            float r = b.readFloat();
            c.execute(() -> {
                if (state == 2) { BOMBS.remove(owner); return; }
                Bomb old = BOMBS.get(owner);
                BOMBS.put(owner, new Bomb(old == null ? pos : old.pos, pos, r, state == 1, ticks));
            });
        });
        ClientPlayConnectionEvents.DISCONNECT.register((h, c) -> { STATES.clear(); BEAMS.clear(); FXS.clear(); SHOTS.clear(); BOMBS.clear(); });

        ClientTickEvents.END_CLIENT_TICK.register(KiClient::tick);
        ClientTickEvents.END_CLIENT_TICK.register(Debris::tick);
        Debris.register();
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
        FXS.removeIf(f -> ticks - f.start > 40);
        SHOTS.values().removeIf(s -> ticks - s.start > 60);
        BOMBS.values().removeIf(b -> ticks - b.seen > 5);
        if (c.player == null || c.world == null) return;
        // Held keys: tell the server when they go down and up (opening a screen releases them).
        boolean ch = chargeKey.isPressed(), use = useKey.isPressed();
        if (ch != chargeDown) send(ch ? A_CHARGE_ON : A_CHARGE_OFF);
        chargeDown = ch;
        if (use && !useDown) { // remember which technique started, so changing selection mid-hold still releases it
            Tech t = TECHS[tech];
            if (!unlocked(t)) c.player.sendMessage(net.minecraft.text.Text.literal(t.name() + " needs " + t.need() + " max Ki."), true);
            else { using = tech; send(t.on()); if (t.off() < 0) c.player.swingHand(Hand.MAIN_HAND); }
        } else if (!use && useDown && using >= 0) {
            if (TECHS[using].off() >= 0) send(TECHS[using].off());
            using = -1;
        }
        useDown = use;
        while (formKey.wasPressed()) if (formHold < 0) formHold = 0;
        if (formHold >= 0) {
            if (!formKey.isPressed()) { send(A_SSJ); formHold = -1; }
            else if (++formHold >= 4) { formHold = -1; if (c.currentScreen == null) c.setScreen(Wheel.forms()); }
        }
        while (wheelKey.wasPressed()) if (c.currentScreen == null) c.setScreen(Wheel.techniques());
        // Super jump: sneak + hold jump on the ground to charge, let go to leap. Plain jumps stay instant.
        var pl = c.player;
        if (jumpHold >= 0) {
            if (c.options.jumpKey.isPressed() && pl.isOnGround()) { if (++jumpHold == 4) send(A_JUMP_ON); }
            else { if (jumpHold < 4) forceJump = 1; else send(A_JUMP_OFF); jumpHold = -1; }
        }
        // Flight: double-tap jump, like creative. Vanilla toggles flying itself while ki flight is on, so both stay in step.
        boolean jump = c.options.jumpKey.isPressed();
        if (jump && !jumpDown && !c.player.isCreative() && !c.player.isSpectator()) {
            if (ticks - lastJump < 7) { send(A_FLY); lastJump = -100; } else lastJump = ticks;
        }
        jumpDown = jump;

        float y = shake > 0.05f ? (c.player.getRandom().nextFloat() - 0.5f) * shake : 0, pt = shake > 0.05f ? (c.player.getRandom().nextFloat() - 0.5f) * shake : 0;
        c.player.setYaw(c.player.getYaw() - shakeYaw + y);
        c.player.setPitch(c.player.getPitch() - shakePitch + pt);
        shakeYaw = y; shakePitch = pt; shake *= 0.82f;
        if (flash > 0) flash--;
        if ((flags(c.player.getId()) & KAME_FIRE) != 0) shake = Math.max(shake, 0.6f);

        for (var en : STATES.entrySet()) if (c.world.getEntityById(en.getKey()) instanceof PlayerEntity p) particles(c, p, en.getValue());
    }

    static boolean jumpWas;

    /** Called from the movement input each tick, before the player moves, so a fresh press can be held back before vanilla jumps. */
    public static void jumpInput(net.minecraft.client.input.Input in) {
        var pl = MinecraftClient.getInstance().player;
        if (pl == null) return;
        if (jumpHold < 0 && in.jumping && in.sneaking && !jumpWas && pl.isOnGround() && !pl.isSprinting() && !pl.isTouchingWater() && !pl.isInLava()
                && !pl.isClimbing() && !pl.hasVehicle() && !pl.getAbilities().flying) jumpHold = 0;
        jumpWas = in.jumping;
        if (jumpHold >= 0) in.jumping = false;
        if (forceJump > 0) { in.jumping = true; forceJump--; }
    }

    /** Chunks of the ground flung out by an impact. */
    static void debris(MinecraftClient c, Vec3d at, float size) {
        BlockState ground = c.world.getBlockState(net.minecraft.util.math.BlockPos.ofFloored(at).down());
        if (ground.isAir()) ground = c.world.getBlockState(net.minecraft.util.math.BlockPos.ofFloored(at));
        if (ground.isAir()) return;
        Random r = c.world.random;
        for (int i = 0; i < 12 + size * 8; i++) {
            double a = r.nextDouble() * Math.PI * 2, sp = 0.2 + r.nextDouble() * 0.4 * Math.min(size, 4);
            c.world.addParticle(new BlockStateParticleEffect(ParticleTypes.BLOCK, ground), at.x, at.y + 0.3, at.z, Math.cos(a) * sp, 0.3 + r.nextDouble() * 0.6, Math.sin(a) * sp);
        }
        for (int i = 0; i < size * 3; i++) {
            double a = r.nextDouble() * Math.PI * 2;
            c.world.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, at.x + Math.cos(a) * size * 0.5, at.y + 0.2, at.z + Math.sin(a) * size * 0.5, Math.cos(a) * 0.05, 0.02, Math.sin(a) * 0.05);
        }
    }

    static void particles(MinecraftClient c, PlayerEntity p, St s) {
        var w = c.world;
        Random r = p.getRandom();
        Vec3d at = p.getPos();
        int f = s.flags;
        if ((f & (CHARGE | FORMS)) != 0 && p.isOnGround() && r.nextInt((f & CHARGE) != 0 ? 1 : 3) == 0) { // ground chunks lifted by the aura
            BlockState below = w.getBlockState(p.getBlockPos().down());
            if (!below.isAir()) w.addParticle(new BlockStateParticleEffect(ParticleTypes.BLOCK, below),
                    at.x + (r.nextDouble() - 0.5) * 3, at.y + 0.1, at.z + (r.nextDouble() - 0.5) * 3, 0, 0.3 + r.nextDouble() * 0.4, 0);
        }
        if ((f & CHARGE) != 0) {
            double a = r.nextDouble() * Math.PI * 2;
            w.addParticle(ParticleTypes.POOF, at.x + Math.cos(a) * 0.6, at.y + 0.05, at.z + Math.sin(a) * 0.6, Math.cos(a) * 0.25, 0.01, Math.sin(a) * 0.25);
            w.addParticle(new DustParticleEffect(new Vector3f(0.6f, 0.85f, 1f), 1f), at.x + (r.nextDouble() - 0.5), at.y + r.nextDouble() * 2, at.z + (r.nextDouble() - 0.5), 0, 0.15, 0);
        }
        int fi = Forms.of(f);
        if (fi > 0) { // per-form particles: coloured motes rising, plus each form's own flourish
            Forms.Form F = Forms.ALL[fi];
            Vector3f col = new Vector3f((F.aura() >> 16 & 255) / 255f, (F.aura() >> 8 & 255) / 255f, (F.aura() & 255) / 255f);
            w.addParticle(new DustParticleEffect(col, 1.3f), at.x + (r.nextDouble() - 0.5) * 1.1, at.y + r.nextDouble() * 1.5, at.z + (r.nextDouble() - 0.5) * 1.1, 0, 0.2, 0);
            if (F.bolts() > 0 && r.nextInt(6) < F.bolts())
                w.addParticle(ParticleTypes.ELECTRIC_SPARK, at.x + (r.nextDouble() - 0.5) * 1.2, at.y + r.nextDouble() * 2.2, at.z + (r.nextDouble() - 0.5) * 1.2, (r.nextDouble() - 0.5) * 0.4, (r.nextDouble() - 0.5) * 0.4, (r.nextDouble() - 0.5) * 0.4);
            switch (fi) {
                case Forms.KAIOKEN -> { if (r.nextInt(3) == 0) w.addParticle(ParticleTypes.WHITE_SMOKE, at.x + (r.nextDouble() - 0.5) * 0.8, at.y + 0.5 + r.nextDouble() * 1.3, at.z + (r.nextDouble() - 0.5) * 0.8, 0, 0.06, 0); } // steam off a straining body
                case 5 -> { if (r.nextBoolean()) w.addParticle(ParticleTypes.SMALL_FLAME, at.x + (r.nextDouble() - 0.5) * 0.9, at.y + r.nextDouble() * 2, at.z + (r.nextDouble() - 0.5) * 0.9, 0, 0.05, 0); } // god embers
                case 6 -> { if (r.nextBoolean()) w.addParticle(ParticleTypes.SOUL_FIRE_FLAME, at.x + (r.nextDouble() - 0.5) * 1.1, at.y + r.nextDouble() * 1.8, at.z + (r.nextDouble() - 0.5) * 1.1, 0, 0.06, 0); }
                case Forms.UI -> { if (ticks % 2 == 0) w.addParticle(ParticleTypes.END_ROD, at.x + (r.nextDouble() - 0.5) * 1.4, at.y + r.nextDouble() * 2, at.z + (r.nextDouble() - 0.5) * 1.4, 0, 0.03, 0); }
                case Forms.EGO -> { if (r.nextBoolean()) w.addParticle(ParticleTypes.WITCH, at.x + (r.nextDouble() - 0.5) * 1.2, at.y + r.nextDouble() * 2, at.z + (r.nextDouble() - 0.5) * 1.2, 0, 0.1, 0); }
                default -> {}
            }
        }
        if ((f & JUMP_CHARGE) != 0) { // dust sucked in toward the feet
            double a = r.nextDouble() * Math.PI * 2, d = 1.5 + r.nextDouble() * 2;
            w.addParticle(ParticleTypes.POOF, at.x + Math.cos(a) * d, at.y + 0.1, at.z + Math.sin(a) * d, -Math.cos(a) * 0.15, 0.02, -Math.sin(a) * 0.15);
        }
        if ((f & LEAP) != 0) w.addParticle(ParticleTypes.CLOUD, at.x + (r.nextDouble() - 0.5) * 0.6, at.y, at.z + (r.nextDouble() - 0.5) * 0.6, 0, -0.1, 0);
        if ((f & FLYING) != 0 && r.nextInt(3) == 0)
            w.addParticle(ParticleTypes.CLOUD, at.x + (r.nextDouble() - 0.5) * 0.4, at.y - 0.1, at.z + (r.nextDouble() - 0.5) * 0.4, 0, -0.05, 0);
        if ((f & BOMB_CHARGE) != 0 && BOMBS.get(p.getId()) instanceof Bomb bomb) { // energy gathered from everywhere rises into the ball
            for (int i = 0; i < 3; i++) {
                double a = r.nextDouble() * Math.PI * 2, d = 6 + r.nextDouble() * 14;
                Vec3d from = at.add(Math.cos(a) * d, r.nextDouble() * 3, Math.sin(a) * d), v = bomb.pos.subtract(from).multiply(0.04);
                w.addParticle(ParticleTypes.END_ROD, from.x, from.y, from.z, v.x, v.y, v.z);
            }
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
        firstPersonGlow(g, c, W, H);
        var tr = c.textRenderer;
        int f = flags(c.player.getId()), x = 6, y = 6, bw = 120;
        Forms.Form F = Forms.get(f);
        int from = F.bar(), to = F.tip();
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
        if (Forms.of(f) > 0) {
            g.drawTextWithShadow(tr, net.minecraft.text.Text.literal(F.name().toUpperCase()).styled(st -> st.withBold(true)), x, ly, F.tip());
            ly += 10;
        }
        if ((f & FLY) != 0) { g.drawTextWithShadow(tr, "FLIGHT", x, ly, 0xAAEEFF); ly += 10; }
        Tech sel = TECHS[tech];
        int cd = cooldown(tech);
        String line = "[" + useKey.getBoundKeyLocalizedText().getString() + "] " + sel.name() + (cd > 0 ? " " + (cd + 19) / 20 + "s" : "");
        g.drawTextWithShadow(tr, line, x, ly, !unlocked(sel) ? 0x777777 : cd > 0 ? 0xAAAAAA : sel.color());
        g.drawTextWithShadow(tr, "hold " + wheelKey.getBoundKeyLocalizedText().getString() + ": techniques", x + tr.getWidth(line) + 6, ly, 0x666666);
        ly += 10;
        if ((f & BOMB_CHARGE) != 0 && BOMBS.get(c.player.getId()) instanceof Bomb b) {
            g.drawTextWithShadow(tr, "SPIRIT BOMB " + (int) (b.r() * 100 / BOMB_MAX) + "%", x, ly, 0xC0F0FF);
            ly += 10;
        }
        St me = STATES.get(c.player.getId());
        if (me != null && (f & KAME_CHARGE) != 0) {
            int k = beamKind(f);
            g.drawTextWithShadow(tr, BEAM_NAME[k].toUpperCase() + " " + me.charge * 100 / KAME_MAX + "%", x, ly, BEAM_COLOR[k]);
            ly += 10;
        }
        if (me != null && (f & DISC) != 0) {
            g.drawTextWithShadow(tr, "DESTRUCTO DISC " + me.charge * 100 / (4 * DISC_MAX) + "%", x, ly, 0xFFF4A0);
            ly += 10;
        }
        for (Forms.Form k : Forms.ALL) if (!c.player.isCreative() && maxKi < k.need()) { // only the next locked form
            g.drawTextWithShadow(tr, "[" + formKey.getBoundKeyLocalizedText().getString() + "] " + k.name() + ": " + k.need() + " max Ki", x, ly, 0x777777);
            break;
        }
    }

    static int lerpColor(int a, int b, float t, float bright) {
        int r = (int) (MathHelper.lerp(t, a >> 16 & 255, b >> 16 & 255) * bright), gg = (int) (MathHelper.lerp(t, a >> 8 & 255, b >> 8 & 255) * bright), bb = (int) (MathHelper.lerp(t, a & 255, b & 255) * bright);
        return Math.min(255, r) << 16 | Math.min(255, gg) << 8 | Math.min(255, bb);
    }

    static final net.minecraft.util.Identifier VIGNETTE = net.minecraft.util.Identifier.ofVanilla("textures/misc/vignette.png");

    /** In first person you can't see your own aura, so the screen edges burn in its colour and heat rises from below. */
    static void firstPersonGlow(DrawContext g, MinecraftClient c, int W, int H) {
        int f = flags(c.player.getId());
        if (!firstPerson(c.player) || Forms.of(f) == 0 && (f & (CHARGE | JUMP_CHARGE)) == 0) return;
        int col = Forms.get(f).aura();
        float pulse = 0.75f + 0.25f * MathHelper.sin(ticks * 0.35f) * MathHelper.sin(ticks * 0.13f + 1), a = ((f & CHARGE) != 0 ? 1.3f : 0.9f) * pulse;
        com.mojang.blaze3d.systems.RenderSystem.disableDepthTest();
        com.mojang.blaze3d.systems.RenderSystem.depthMask(false);
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.blendFunc(com.mojang.blaze3d.platform.GlStateManager.SrcFactor.SRC_ALPHA, com.mojang.blaze3d.platform.GlStateManager.DstFactor.ONE); // additive: edges glow
        com.mojang.blaze3d.systems.RenderSystem.setShaderColor((col >> 16 & 255) / 255f * a, (col >> 8 & 255) / 255f * a, (col & 255) / 255f * a, 1);
        g.drawTexture(VIGNETTE, 0, 0, 0, 0, W, H, W, H);
        com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1, 1, 1, 1);
        com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
        com.mojang.blaze3d.systems.RenderSystem.depthMask(true);
        com.mojang.blaze3d.systems.RenderSystem.enableDepthTest();
        for (int i = 0; i < 24; i++) { // flickering flame tongues along the bottom edge
            float fl = 0.5f + 0.5f * MathHelper.sin(ticks * 0.7f + i * 2.1f) * MathHelper.sin(ticks * 0.31f + i);
            int x0 = W * i / 24, x1 = W * (i + 1) / 24, h = (int) (H * (0.08f + 0.14f * fl) * a);
            g.fillGradient(x0, H - h, x1, H, col & 0xFFFFFF, (int) (90 * a) << 24 | col & 0xFFFFFF);
        }
    }

    static boolean firstPerson(Entity e) {
        MinecraftClient c = MinecraftClient.getInstance();
        return e == c.getCameraEntity() && c.options.getPerspective().isFirstPerson();
    }
}
