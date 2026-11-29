package dev.energywave;

import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

/** Draws the energy ball and beam as glowing 3D shapes (additive "lightning" blending, no texture needed). */
final class BeamRenderer {
    private static final int SIDES = 16;
    // {radius, r, g, b, alpha}: white core first, then wider and bluer glow layers.
    private static final float[][] LAYERS = {{0.12f, 1f, 1f, 1f, 1f}, {0.3f, 0.45f, 0.8f, 1f, 0.6f}, {0.55f, 0.15f, 0.45f, 1f, 0.35f}, {0.85f, 0.05f, 0.25f, 1f, 0.15f}};

    static void render(WorldRenderContext ctx) {
        float td = ctx.tickDelta();
        Vec3d cam = ctx.camera().getPos();
        VertexConsumerProvider.Immediate imm = MinecraftClient.getInstance().getBufferBuilders().getEntityVertexConsumers();
        VertexConsumer vc = imm.getBuffer(RenderLayer.getLightning());
        Matrix4f m = ctx.matrixStack().peek().getPositionMatrix();
        boolean any = false;
        for (AbstractClientPlayerEntity p : ctx.world().getPlayers()) {
            int t = Beam.useTicks(p);
            if (!Beam.charging(t) && !Beam.firing(t)) continue;
            any = true;
            float time = t + td, pulse = 1 + 0.12f * MathHelper.sin(time * 1.7f);
            Vec3d hand = Beam.hand(p, td).subtract(cam);
            if (Beam.charging(t)) { ball(vc, m, hand, (0.15f + 0.55f * Beam.charge(time)) * pulse); continue; }
            double hit = Beam.hit(ctx.world(), p, td), len = Beam.length(time - Blast.CHARGE, hit);
            Vec3d end = p.getCameraPosVec(td).add(p.getRotationVec(td).multiply(len)).subtract(cam);
            for (float[] l : LAYERS) tube(vc, m, hand, end, l[0] * pulse, l);
            ball(vc, m, hand, 0.7f * pulse);
            if (len >= hit && hit < Blast.RANGE) ball(vc, m, end, 1.6f * pulse);
        }
        if (any) imm.draw(RenderLayer.getLightning());
    }

    private static void ball(VertexConsumer vc, Matrix4f m, Vec3d c, float size) {
        for (float[] l : LAYERS) sphere(vc, m, c, l[0] / LAYERS[LAYERS.length - 1][0] * size, l);
    }

    /** Open cylinder from a to b. */
    private static void tube(VertexConsumer vc, Matrix4f m, Vec3d a, Vec3d b, float r, float[] c) {
        Vec3d axis = b.subtract(a);
        if (axis.lengthSquared() < 1e-6) return;
        axis = axis.normalize();
        Vec3d side = axis.crossProduct(new Vec3d(0, 1, 0));
        Vec3d u = (side.lengthSquared() < 1e-4 ? new Vec3d(1, 0, 0) : side).normalize(), v = axis.crossProduct(u); // straight up/down has no "side"
        for (int i = 0; i < SIDES; i++) {
            Vec3d o0 = ring(u, v, r, i), o1 = ring(u, v, r, i + 1);
            quad(vc, m, c, a.add(o0), a.add(o1), b.add(o1), b.add(o0));
        }
    }

    private static void sphere(VertexConsumer vc, Matrix4f m, Vec3d c, float r, float[] col) {
        int stacks = 8;
        for (int s = 0; s < stacks; s++) {
            double p0 = Math.PI * s / stacks, p1 = Math.PI * (s + 1) / stacks;
            for (int i = 0; i < SIDES; i++) {
                double a0 = 2 * Math.PI * i / SIDES, a1 = 2 * Math.PI * (i + 1) / SIDES;
                quad(vc, m, col, c.add(pt(p0, a0, r)), c.add(pt(p0, a1, r)), c.add(pt(p1, a1, r)), c.add(pt(p1, a0, r)));
            }
        }
    }

    private static Vec3d ring(Vec3d u, Vec3d v, float r, int i) {
        double a = 2 * Math.PI * i / SIDES;
        return u.multiply(Math.cos(a) * r).add(v.multiply(Math.sin(a) * r));
    }

    private static Vec3d pt(double polar, double az, float r) {
        return new Vec3d(Math.sin(polar) * Math.cos(az) * r, Math.cos(polar) * r, Math.sin(polar) * Math.sin(az) * r);
    }

    /** Both windings, so the shape shows from inside and outside regardless of face culling. */
    private static void quad(VertexConsumer vc, Matrix4f m, float[] c, Vec3d... p) {
        for (int i : new int[]{0, 1, 2, 3, 3, 2, 1, 0})
            vc.vertex(m, (float) p[i].x, (float) p[i].y, (float) p[i].z).color(c[1], c[2], c[3], c[4]).next();
    }
}
