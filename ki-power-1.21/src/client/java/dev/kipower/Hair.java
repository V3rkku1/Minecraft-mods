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

/** Glowing golden spiky hair on Super Saiyan players, built from pyramids that follow the head. */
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

    Hair(FeatureRendererContext<AbstractClientPlayerEntity, PlayerEntityModel<AbstractClientPlayerEntity>> ctx) { super(ctx); }

    @Override
    public void render(MatrixStack ms, VertexConsumerProvider vcp, int light, AbstractClientPlayerEntity p, float limbAngle, float limbDistance,
                       float tickDelta, float animationProgress, float headYaw, float headPitch) {
        int f = KiClient.flags(p.getId());
        if ((f & (KiPower.SSJ | KiPower.BLUE)) == 0 || p.isInvisible()) return;
        boolean blue = (f & KiPower.BLUE) != 0;
        ms.push();
        getContextModel().head.rotate(ms);
        ms.scale(1 / 16f, 1 / 16f, 1 / 16f);
        VertexConsumer vc = vcp.getBuffer(RenderLayer.getEntityTranslucentEmissive(WHITE));
        float glow = 0.85f + 0.15f * MathHelper.sin(animationProgress * 0.4f);
        for (float[] s : SPIKES) spike(vc, ms.peek(), new Vector3f(s[0], s[1], s[2]), new Vector3f(s[3], s[4], s[5]), s[6], glow, blue);
        ms.pop();
    }

    static void spike(VertexConsumer vc, MatrixStack.Entry e, Vector3f base, Vector3f tip, float r, float glow, boolean blue) {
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
                boolean isTip = q == tip;
                float red = isTip ? glow : glow * 0.78f, green = isTip ? glow * 0.97f : glow * 0.78f, blu = isTip ? 0.55f : 0.15f;
                if (blue) { red = isTip ? 0.6f : 0.1f; green = isTip ? 0.95f : 0.55f; blu = glow; }
                vc.vertex(e.getPositionMatrix(), q.x, q.y, q.z).color(red, green, blu, 1f)
                        .texture(0.5f, 0.5f).overlay(OverlayTexture.DEFAULT_UV).light(0xF000F0).normal(e, n.x, n.y, n.z);
            }
        }
    }
}
