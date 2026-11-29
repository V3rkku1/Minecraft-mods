package dev.grapplegear;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.sound.MovingSoundInstance;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;

import java.util.*;
import java.util.function.ToDoubleFunction;

/** Physics runs here because Minecraft lets the client move its own player; the server only gets anchors for wires and fall damage. */
public class GrappleGearClient implements ClientModInitializer {
    private static final KeyBinding[] KEYS = {key("left", GLFW.GLFW_KEY_Z), key("right", GLFW.GLFW_KEY_X)};
    /** anchor == null: the hook missed; it stays "used" until the key is released. len < 0 until it bites. */
    static final class Hook {
        final Vec3d anchor;
        final long fired, attach;
        double len = -1;
        Hook(Vec3d anchor, long fired, long attach) { this.anchor = anchor; this.fired = fired; this.attach = attach; }
    }
    static final Hook[] hooks = new Hook[2];
    static final Map<UUID, Vec3d[]> others = new HashMap<>();
    private static final Map<UUID, LoopSound> reels = new HashMap<>();
    private static Vec3d[] sent = new Vec3d[2];
    private static float gas = Rope.GAS_MAX;
    private static boolean reeling;
    private static LoopSound wind;
    private static double fov, prevFov;

    private static KeyBinding key(String name, int code) {
        return KeyBindingHelper.registerKeyBinding(new KeyBinding("key.grapplegear." + name, InputUtil.Type.KEYSYM, code, "key.categories.grapplegear"));
    }

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(GrappleGearClient::tick);
        GearRenderer.register();
        GrappleGear.refillGas = () -> gas = Rope.GAS_MAX;
        HudRenderCallback.EVENT.register(GrappleGearClient::hud);
        ClientPlayNetworking.registerGlobalReceiver(GrappleGear.HOOKS, (client, handler, buf, sender) -> {
            UUID id = buf.readUuid();
            Vec3d[] h = GrappleGear.readHooks(buf);
            client.execute(() -> others.put(id, h));
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> { others.clear(); reels.clear(); Arrays.fill(hooks, null); sent = new Vec3d[2]; wind = null; });
    }

    public static double fovBoost(float tickDelta) { return MathHelper.lerp(tickDelta, prevFov, fov); }

    /** Where a player's hooks currently end (attached anchors, or your own hooks still flying out). */
    static Vec3d[] wireEnds(PlayerEntity p, float td) {
        if (p != MinecraftClient.getInstance().player) return others.getOrDefault(p.getUuid(), new Vec3d[2]);
        Vec3d[] ends = new Vec3d[2];
        for (int i = 0; i < 2; i++) {
            Hook h = hooks[i];
            if (h == null || h.anchor == null) continue;
            double t = h.attach == h.fired ? 1 : Math.min(1, (p.getWorld().getTime() + td - h.fired) / (h.attach - h.fired));
            ends[i] = hip(p, i, td).lerp(h.anchor, t);
        }
        return ends;
    }

    /** Hook launchers sit on the hips, left (0) and right (1), a little in front. */
    static Vec3d hip(PlayerEntity p, int side, float td) {
        float yaw = MathHelper.lerp(td, p.prevBodyYaw, p.bodyYaw) * MathHelper.RADIANS_PER_DEGREE;
        double o = side == 0 ? 0.44 : -0.44;
        return p.getLerpedPos(td).add(MathHelper.cos(yaw) * o - MathHelper.sin(yaw) * 0.3, 0.85, MathHelper.sin(yaw) * o + MathHelper.cos(yaw) * 0.3);
    }

    private static void tick(MinecraftClient mc) {
        ClientPlayerEntity p = mc.player;
        if (p == null) return;
        boolean jump = false;
        while (mc.options.jumpKey.wasPressed()) jump = true; // drain every tick so a ground jump never counts as a boost later
        long now = p.getWorld().getTime();
        boolean worn = GrappleGear.wearing(p) && p.isAlive();
        Vec3d vel = p.getVelocity();
        int pulling = 0;
        boolean onRope = false;
        for (int i = 0; i < 2; i++) {
            if (!worn || !KEYS[i].isPressed()) { hooks[i] = null; continue; }
            if (hooks[i] == null) hooks[i] = fire(p, now);
            Hook h = hooks[i];
            if (h.anchor == null || now < h.attach) continue;
            Vec3d from = p.getPos().add(0, 1, 0);
            double d = from.distanceTo(h.anchor);
            boolean reel = gas > 0; // out of gas: the rope still holds, you just swing
            h.len = Rope.reel(h.len < 0 ? d : h.len, d, reel);
            vel = Rope.constrain(vel, from, h.anchor, h.len);
            onRope = true;
            if (reel) { pulling++; puff(p, hip(p, i, 1), vel.multiply(-0.15), 1); }
        }
        if (onRope) {
            // Steer with WASD like on the ground (same formula as vanilla movement input).
            float f = p.input.movementForward, s = p.input.movementSideways, yaw = p.getYaw() * MathHelper.RADIANS_PER_DEGREE;
            vel = vel.add(new Vec3d(s * MathHelper.cos(yaw) - f * MathHelper.sin(yaw), 0, f * MathHelper.cos(yaw) + s * MathHelper.sin(yaw)).multiply(Rope.STEER));
            p.fallDistance = 0;
        }
        // Space in mid-air: gas burst where you look.
        if (worn && jump && !p.isOnGround() && gas >= Rope.GAS_BOOST) {
            Vec3d look = p.getRotationVec(1f);
            vel = vel.add(look.multiply(Rope.BOOST));
            gas -= Rope.GAS_BOOST;
            p.playSound(GrappleGear.GAS, 1f, 0.9f + p.getRandom().nextFloat() * 0.2f);
            for (int i = 0; i < 2; i++) puff(p, hip(p, i, 1), look.multiply(-0.4), 8);
        }
        if (onRope || jump && worn) p.setVelocity(Rope.cap(vel));
        gas = Rope.gas(gas, pulling, p.isOnGround());
        reeling = pulling > 0;

        Vec3d[] attached = new Vec3d[2];
        for (int i = 0; i < 2; i++) if (hooks[i] != null && hooks[i].anchor != null && now >= hooks[i].attach) attached[i] = hooks[i].anchor;
        if (!Arrays.equals(attached, sent)) {
            sent = attached;
            PacketByteBuf buf = PacketByteBufs.create();
            GrappleGear.writeHooks(buf, attached);
            ClientPlayNetworking.send(GrappleGear.HOOKS, buf);
        }

        // Others reeling: gas puffs from their hips.
        for (PlayerEntity o : p.getWorld().getPlayers()) {
            Vec3d[] h = others.get(o.getUuid());
            if (o != p && h != null) for (int i = 0; i < 2; i++) if (h[i] != null) puff(o, hip(o, i, 1), Vec3d.ZERO, 1);
        }
        sounds(mc, p);
        double speed = p.getVelocity().length();
        prevFov = fov;
        fov += ((worn && !p.isOnGround() ? MathHelper.clamp((speed - 0.5) * 15, 0, 25) : 0) - fov) * 0.15;
    }

    private static Hook fire(ClientPlayerEntity p, long now) {
        p.playSound(GrappleGear.FIRE, 1f, 0.9f + p.getRandom().nextFloat() * 0.2f);
        HitResult hit = p.raycast(Rope.RANGE, 1f, false);
        if (hit.getType() != HitResult.Type.BLOCK) return new Hook(null, now, now);
        Vec3d a = hit.getPos();
        return new Hook(a, now, now + (long) Math.ceil(a.distanceTo(p.getEyePos()) / Rope.HOOK_SPEED));
    }

    private static void puff(PlayerEntity p, Vec3d at, Vec3d v, int count) {
        for (int i = 0; i < count; i++)
            p.getWorld().addParticle(ParticleTypes.CLOUD, at.x, at.y, at.z, v.x + (p.getRandom().nextDouble() - 0.5) * 0.1, v.y + 0.02, v.z + (p.getRandom().nextDouble() - 0.5) * 0.1);
    }

    /** Winch whir for every reeling player; rushing wind for you that grows with speed. */
    private static void sounds(MinecraftClient mc, ClientPlayerEntity me) {
        for (PlayerEntity o : me.getWorld().getPlayers()) {
            if (reels.containsKey(o.getUuid()) || reelLevel(o) < 0) continue;
            LoopSound s = new LoopSound(GrappleGear.REEL, o, GrappleGearClient::reelLevel);
            reels.put(o.getUuid(), s);
            mc.getSoundManager().play(s);
        }
        reels.values().removeIf(LoopSound::isDone);
        if ((wind == null || wind.isDone()) && GrappleGear.wearing(me)) { // isPlaying() can lag a tick, which restarted the wind every tick
            wind = new LoopSound(GrappleGear.WIND, me, p -> GrappleGear.wearing(p) ? MathHelper.clamp((p.getVelocity().length() - 0.4) / 1.4, 0, 1) : -1);
            mc.getSoundManager().play(wind);
        }
    }

    private static double reelLevel(PlayerEntity p) {
        if (p == MinecraftClient.getInstance().player) return reeling ? 0.35 : -1;
        Vec3d[] h = others.get(p.getUuid());
        return h != null && (h[0] != null || h[1] != null) ? 0.35 : -1; // quiet: it plays the whole time you reel
    }

    private static void hud(net.minecraft.client.gui.DrawContext ctx, float td) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.options.hudHidden || !GrappleGear.wearing(mc.player) || gas >= Rope.GAS_MAX) return;
        int x = ctx.getScaledWindowWidth() / 2 - 20, y = ctx.getScaledWindowHeight() / 2 + 10;
        ctx.fill(x - 1, y - 1, x + 41, y + 3, 0x80000000);
        ctx.fill(x, y, x + (int) (40 * gas / Rope.GAS_MAX), y + 2, gas < Rope.GAS_BOOST ? 0xFFFF5555 : 0xFF9FE8FF);
    }

    /** Looping sound that follows a player; level < 0 ends it, otherwise it sets volume (0..1). */
    private static class LoopSound extends MovingSoundInstance {
        private final PlayerEntity player;
        private final ToDoubleFunction<PlayerEntity> level;

        LoopSound(SoundEvent sound, PlayerEntity player, ToDoubleFunction<PlayerEntity> level) {
            super(sound, SoundCategory.PLAYERS, SoundInstance.createRandom());
            this.player = player;
            this.level = level;
            repeat = true;
            tick();
        }

        @Override public boolean shouldAlwaysPlay() { return true; } // keep the wind running while silent

        @Override
        public void tick() {
            double l = level.applyAsDouble(player);
            if (player.isRemoved() || l < 0) { setDone(); return; }
            volume = (float) l;
            pitch = 0.8f + (float) l * 0.4f;
            x = player.getX(); y = player.getY(); z = player.getZ();
        }
    }
}
