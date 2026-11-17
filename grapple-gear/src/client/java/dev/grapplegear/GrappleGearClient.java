package dev.grapplegear;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;

import java.util.*;

/** Physics runs here because Minecraft lets the client move its own player; the server only gets anchors for wires and fall damage. */
public class GrappleGearClient implements ClientModInitializer {
    private static final KeyBinding[] KEYS = {key("left", GLFW.GLFW_KEY_Z), key("right", GLFW.GLFW_KEY_X)};
    /** anchor == null: the hook missed; it stays "used" until the key is released. */
    private record Hook(Vec3d anchor, long fired, long attach) {}
    private static final Hook[] hooks = new Hook[2];
    private static Vec3d[] sent = new Vec3d[2];
    private static final Map<UUID, Vec3d[]> others = new HashMap<>();

    private static KeyBinding key(String name, int code) {
        return KeyBindingHelper.registerKeyBinding(new KeyBinding("key.grapplegear." + name, InputUtil.Type.KEYSYM, code, "key.categories.grapplegear"));
    }

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(GrappleGearClient::tick);
        WorldRenderEvents.AFTER_TRANSLUCENT.register(GrappleGearClient::render);
        ClientPlayNetworking.registerGlobalReceiver(GrappleGear.HOOKS, (client, handler, buf, sender) -> {
            UUID id = buf.readUuid();
            Vec3d[] h = GrappleGear.readHooks(buf);
            client.execute(() -> others.put(id, h));
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> { others.clear(); Arrays.fill(hooks, null); sent = new Vec3d[2]; });
    }

    private static void tick(MinecraftClient mc) {
        ClientPlayerEntity p = mc.player;
        if (p == null) return;
        long now = p.getWorld().getTime();
        boolean worn = GrappleGear.wearing(p) && p.isAlive();
        Vec3d vel = p.getVelocity();
        boolean pulling = false;
        for (int i = 0; i < 2; i++) {
            if (!worn || !KEYS[i].isPressed()) { hooks[i] = null; continue; }
            if (hooks[i] == null) hooks[i] = fire(mc, p, now);
            Hook h = hooks[i];
            if (h.anchor == null || now < h.attach) continue;
            vel = Rope.pull(vel, p.getPos().add(0, 1, 0), h.anchor);
            pulling = true;
        }
        if (pulling) {
            // Steer with WASD like on the ground (same formula as vanilla movement input).
            float f = p.input.movementForward, s = p.input.movementSideways, yaw = p.getYaw() * MathHelper.RADIANS_PER_DEGREE;
            vel = vel.add(new Vec3d(s * MathHelper.cos(yaw) - f * MathHelper.sin(yaw), 0, f * MathHelper.cos(yaw) + s * MathHelper.sin(yaw)).multiply(Rope.STEER));
            p.setVelocity(Rope.cap(vel));
            p.fallDistance = 0;
        }
        Vec3d[] attached = new Vec3d[2];
        for (int i = 0; i < 2; i++) if (hooks[i] != null && hooks[i].anchor != null && now >= hooks[i].attach) attached[i] = hooks[i].anchor;
        if (!Arrays.equals(attached, sent)) {
            sent = attached;
            PacketByteBuf buf = PacketByteBufs.create();
            GrappleGear.writeHooks(buf, attached);
            ClientPlayNetworking.send(GrappleGear.HOOKS, buf);
        }
    }

    private static Hook fire(MinecraftClient mc, ClientPlayerEntity p, long now) {
        p.playSound(SoundEvents.ENTITY_FISHING_BOBBER_THROW, 1f, 1.6f);
        HitResult hit = p.raycast(Rope.RANGE, 1f, false);
        if (hit.getType() != HitResult.Type.BLOCK) { p.playSound(SoundEvents.BLOCK_DISPENSER_FAIL, 0.6f, 1.8f); return new Hook(null, now, now); }
        Vec3d a = hit.getPos();
        return new Hook(a, now, now + (long) Math.ceil(a.distanceTo(p.getEyePos()) / Rope.HOOK_SPEED));
    }

    /** Wires from each hip to its anchor; your own wires visibly shoot out first. */
    private static void render(WorldRenderContext ctx) {
        float td = ctx.tickDelta();
        Vec3d cam = ctx.camera().getPos();
        VertexConsumerProvider.Immediate imm = MinecraftClient.getInstance().getBufferBuilders().getEntityVertexConsumers();
        VertexConsumer vc = imm.getBuffer(RenderLayer.getLines());
        MatrixStack.Entry e = ctx.matrixStack().peek();
        boolean any = false;
        for (PlayerEntity p : ctx.world().getPlayers()) {
            Vec3d[] ends = new Vec3d[2];
            if (p == MinecraftClient.getInstance().player) {
                for (int i = 0; i < 2; i++) {
                    Hook h = hooks[i];
                    if (h == null || h.anchor == null) continue;
                    double t = h.attach == h.fired ? 1 : Math.min(1, (p.getWorld().getTime() + td - h.fired) / (h.attach - h.fired));
                    ends[i] = hip(p, i, td).lerp(h.anchor, t);
                }
            } else ends = others.getOrDefault(p.getUuid(), ends);
            for (int i = 0; i < 2; i++) {
                if (ends[i] == null) continue;
                any = true;
                Vec3d a = hip(p, i, td).subtract(cam), b = ends[i].subtract(cam), n = b.subtract(a).normalize();
                for (Vec3d v : new Vec3d[]{a, b})
                    vc.vertex(e.getPositionMatrix(), (float) v.x, (float) v.y, (float) v.z).color(0.15f, 0.15f, 0.18f, 1f).normal(e.getNormalMatrix(), (float) n.x, (float) n.y, (float) n.z).next();
            }
        }
        if (any) imm.draw(RenderLayer.getLines());
    }

    /** Hook launchers sit on the hips, left (0) and right (1). */
    private static Vec3d hip(PlayerEntity p, int side, float td) {
        float yaw = MathHelper.lerp(td, p.prevBodyYaw, p.bodyYaw) * MathHelper.RADIANS_PER_DEGREE;
        double o = side == 0 ? 0.35 : -0.35;
        return p.getLerpedPos(td).add(MathHelper.cos(yaw) * o, 0.85, MathHelper.sin(yaw) * o);
    }
}
