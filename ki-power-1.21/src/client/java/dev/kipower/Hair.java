package dev.kipower;

import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.entity.feature.FeatureRendererContext;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import org.joml.Vector3f;

/** Glowing transformed hair (colour and style from the form), built from pyramids that follow the head. */
final class Hair extends FeatureRenderer<AbstractClientPlayerEntity, PlayerEntityModel<AbstractClientPlayerEntity>> {
    static final Identifier WHITE = Identifier.of(KiPower.ID, "textures/white.png");
    // {base x,y,z, tip x,y,z, base radius} in head pixels: head spans x,z -4..4, y -8 (top)..0, face at z = -4.
    static final float[][] SPIKES = {
            {0, -7, 0, 0, -15.5f, 2, 3.2f},
            {-2.5f, -7, -1.5f, -5.5f, -14, -2.5f, 2.6f}, {2.5f, -7, -1.5f, 5.5f, -14, -2.5f, 2.6f},
            {-3.5f, -6, 1.5f, -9.5f, -10, 3, 2.6f}, {3.5f, -6, 1.5f, 9.5f, -10, 3, 2.6f},
            {0, -7, 3, 0, -13.5f, 9.5f, 3}, {-2.5f, -5, 3.5f, -6.5f, -8, 9.5f, 2.6f}, {2.5f, -5, 3.5f, 6.5f, -8, 9.5f, 2.6f},
            {0, -3, 3.5f, 0, -3, 10, 2.6f},
            {-1.8f, -7.6f, -3.6f, -2.6f, -4.2f, -5.4f, 1.4f}, {1.6f, -7.6f, -3.6f, 1.2f, -4.8f, -5.4f, 1.2f}}; // bangs
    static final float[][] BANG2 = {{0.4f, -7.6f, -3.6f, 0.2f, -3.4f, -5.8f, 1}}; // SSJ2's single extra bang
    static final float[][] LONG = { // SSJ3's mane down the back
            {0, -6, 4, 0, 14, 12, 3.4f}, {-3, -5, 3.5f, -5, 12, 11, 2.8f}, {3, -5, 3.5f, 5, 12, 11, 2.8f},
            {-4, -3, 2, -6, 8, 8, 2.4f}, {4, -3, 2, 6, 8, 8, 2.4f}};

    Hair(FeatureRendererContext<AbstractClientPlayerEntity, PlayerEntityModel<AbstractClientPlayerEntity>> ctx) { super(ctx); }

    @Override
    public void render(MatrixStack ms, VertexConsumerProvider vcp, int light, AbstractClientPlayerEntity p, float limbAngle, float limbDistance,
                       float tickDelta, float animationProgress, float headYaw, float headPitch) {
        Forms.Form F = Forms.get(KiClient.flags(p.getId()));
        if (F.hairStyle() == 0 || p.isInvisible()) return;
        int st = F.hairStyle();
        float len = st == 2 ? 1.2f : st == 4 ? 0.55f : 1; // spikier for SSJ2, short and neat for God / UI
        ms.push();
        getContextModel().head.rotate(ms);
        ms.scale(1 / 16f, 1 / 16f, 1 / 16f);
        VertexConsumer vc = vcp.getBuffer(RenderLayer.getEntityTranslucentEmissive(WHITE));
        float glow = 0.85f + 0.15f * MathHelper.sin(animationProgress * 0.4f);
        for (float[] s : SPIKES) {
            Vector3f base = new Vector3f(s[0], s[1], s[2]);
            spike(vc, ms.peek(), base, new Vector3f(s[3], s[4], s[5]).sub(base).mul(len).add(base), s[6], glow, F.hair(), F.hairTip());
        }
        if (st == 2) for (float[] s : BANG2) spike(vc, ms.peek(), new Vector3f(s[0], s[1], s[2]), new Vector3f(s[3], s[4], s[5]), s[6], glow, F.hair(), F.hairTip());
        if (st == 3) for (float[] s : LONG) spike(vc, ms.peek(), new Vector3f(s[0], s[1], s[2]), new Vector3f(s[3], s[4], s[5]), s[6], glow, F.hair(), F.hairTip());
        ms.pop();
    }

    static void spike(VertexConsumer vc, MatrixStack.Entry e, Vector3f base, Vector3f tip, float r, float glow, int root, int tipCol) {
        Vector3f axis = new Vector3f(tip).sub(base).normalize();
        Vector3f u = new Vector3f(axis).cross(Math.abs(axis.y) < 0.9f ? new Vector3f(0, 1, 0) : new Vector3f(1, 0, 0)).normalize(r);
        Vector3f w = new Vector3f(axis).cross(u).normalize(r);
        Vector3f[] c = {new Vector3f(base).add(u), new Vector3f(base).add(w), new Vector3f(base).sub(u), new Vector3f(base).sub(w)};
        for (int i = 0; i < 4; i++) {
            Vector3f a = c[i], b = c[(i + 1) % 4];
            Vector3f n = new Vector3f(b).sub(a).cross(new Vector3f(tip).sub(a)).normalize();
            // both windings, so faces show whichever way the layer culls
            Vector3f[][] faces = {{a, b, tip, tip}, {tip, tip, b, a}};
            for (Vector3f[] f : faces) for (Vector3f q : f) {
                int col = q == tip ? tipCol : root;
                float red = (col >> 16 & 255) / 255f * glow, green = (col >> 8 & 255) / 255f * glow, blu = (col & 255) / 255f * glow;
                vc.vertex(e.getPositionMatrix(), q.x, q.y, q.z).color(red, green, blu, 1f)
                        .texture(0.5f, 0.5f).overlay(OverlayTexture.DEFAULT_UV).light(0xF000F0).normal(e, n.x, n.y, n.z);
            }
        }
    }
}
