package dev.bending;

import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.decoration.DisplayEntity.BlockDisplayEntity;
import net.minecraft.screen.PlayerScreenHandler;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Draws bending water and wind. The server sends them as block displays of water (whose block has no model) and
 * structure void (invisible): vanilla draws nothing, so this draws a wobbling blob with the animated water texture
 * for water, and spinning translucent wind streaks for air, using the display's own position, size and rotation.
 */
final class Visuals {
    static final int LAT = 8, LON = 14;

    static void register() { WorldRenderEvents.AFTER_ENTITIES.register(Visuals::render); }

    static void render(WorldRenderContext ctx) {
        MinecraftClient c = MinecraftClient.getInstance();
        if (c.world == null || ctx.consumers() == null) return;
        Vec3d cam = ctx.camera().getPos();
        float td = ctx.tickDelta(), time = c.world.getTime() + td;
        var atlas = c.getBakedModelManager().getAtlas(PlayerScreenHandler.BLOCK_ATLAS_TEXTURE);
        Sprite water = atlas.getSprite(new Identifier("block/water_still")), white = atlas.getSprite(new Identifier("block/white_concrete"));
        VertexConsumer vc = ctx.consumers().getBuffer(RenderLayer.getEntityTranslucent(PlayerScreenHandler.BLOCK_ATLAS_TEXTURE));
        MatrixStack m = ctx.matrixStack();
        for (Entity e : c.world.getEntities()) {
            if (!(e instanceof BlockDisplayEntity d) || e.squaredDistanceTo(cam) > 96 * 96 || d.getRenderState() == null) continue;
            BlockState s = d.getBlockState();
            boolean isWater = s.isOf(Blocks.WATER);
            if (!isWater && !s.isOf(Blocks.STRUCTURE_VOID)) continue;
            Vec3d at = e.getLerpedPos(td).subtract(cam);
            m.push();
            m.translate(at.x, at.y, at.z);
            m.multiplyPositionMatrix(d.getRenderState().transformation().interpolate(d.getLerpProgress(td)).getMatrix());
            if (isWater) blob(m, vc, water, WorldRenderer.getLightmapCoordinates(c.world, e.getBlockPos()), time, e.getId());
            else wind(m, vc, white, time, e.getId());
            m.pop();
        }
    }

    /** Sphere in the unit cube (what the display's transformation scales and places), its surface rippling over time. */
    static void blob(MatrixStack m, VertexConsumer vc, Sprite sp, int light, float time, int seed) {
        Matrix4f pm = m.peek().getPositionMatrix();
        Matrix3f nm = m.peek().getNormalMatrix();
        for (int i = 0; i < LAT; i++)
            for (int j = 0; j < LON; j++) {
                int[][] q = {{i, j}, {i + 1, j}, {i + 1, j + 1}, {i, j + 1}};
                for (int[] k : q) {
                    Vector3f p = sphere(k[0], k[1], time, seed);
                    Vector3f n = new Vector3f(p).sub(0.5f, 0.5f, 0.5f).normalize();
                    // Water's own texture, tinted like water in a plains biome, moving slowly over the blob.
                    vc.vertex(pm, p.x, p.y, p.z).color(0.35f, 0.6f, 1f, 0.78f)
                            .texture(sp.getFrameU((k[1] * 16.0 / LON * 2 + time * 0.2) % 16), sp.getFrameV(k[0] * 16.0 / LAT))
                            .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(nm, n.x, n.y, n.z).next();
                }
            }
    }

    static Vector3f sphere(int i, int j, float time, int seed) {
        double th = Math.PI * i / LAT, ph = 2 * Math.PI * j / LON;
        double r = 0.5 * (1 + 0.1 * Math.sin(3 * ph + time * 0.3 + seed) * Math.sin(2 * th + time * 0.22));
        return new Vector3f((float) (0.5 + r * Math.sin(th) * Math.cos(ph)), (float) (0.5 + r * Math.cos(th)), (float) (0.5 + r * Math.sin(th) * Math.sin(ph)));
    }

    /** Four tapering, fading streaks of air whirling around the center on different tilted axes. */
    static void wind(MatrixStack m, VertexConsumer vc, Sprite sp, float time, int seed) {
        Matrix4f pm = m.peek().getPositionMatrix();
        Matrix3f nm = m.peek().getNormalMatrix();
        int full = LightmapTextureManager.MAX_LIGHT_COORDINATE, n = 16;
        float u = sp.getFrameU(8), v = sp.getFrameV(8);
        for (int k = 0; k < 4; k++) {
            Quaternionf q = new Quaternionf().rotateXYZ(seed * 0.7f + k * 2.1f, k * 1.3f, 0).rotateY(time * (0.45f + k * 0.12f) + k * 2);
            float rad = 0.3f + 0.06f * k, span = 4.2f;
            for (int i = 0; i < n; i++) {
                float t0 = i / (float) n, t1 = (i + 1f) / n; // 0 = faint tail, 1 = bright head
                Vector3f[] quad = {edge(q, rad, span * t0, 0.16f * t0, time, k), edge(q, rad, span * t1, 0.16f * t1, time, k),
                        edge(q, rad, span * t1, -0.16f * t1, time, k), edge(q, rad, span * t0, -0.16f * t0, time, k)};
                float[] alpha = {(float) Math.sqrt(t0), (float) Math.sqrt(t1), (float) Math.sqrt(t1), (float) Math.sqrt(t0)}; // fades only near the tail
                for (int c = 0; c < 4; c++)
                    vc.vertex(pm, quad[c].x, quad[c].y, quad[c].z).color(0.95f, 0.98f, 1f, alpha[c] * 0.8f).texture(u, v)
                            .overlay(OverlayTexture.DEFAULT_UV).light(full).normal(nm, 0, 1, 0).next();
            }
        }
    }

    /** Point on a streak: angle a around the axis, w across the band (the band leans in and out like a curling gust). */
    static Vector3f edge(Quaternionf q, float rad, float a, float w, float time, int k) {
        float r = rad + w * 0.6f, y = w + (float) Math.sin(a * 2 + time * 0.3f + k) * 0.06f;
        return q.transform(new Vector3f((float) Math.cos(a) * r, y, (float) Math.sin(a) * r)).add(0.5f, 0.5f, 0.5f);
    }
}
