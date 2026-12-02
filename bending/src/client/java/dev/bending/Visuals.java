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
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.decoration.DisplayEntity.BlockDisplayEntity;
import net.minecraft.screen.PlayerScreenHandler;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Draws bending fire, water and wind. The server sends them as block displays of cave air, water (whose block has no
 * model) and structure void: vanilla draws nothing, so this draws glowing camera-facing flames, a wobbling blob with the
 * animated water texture, and spinning translucent wind streaks, using the display's own position, size and rotation.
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
        Sprite[] flames = {atlas.getSprite(new Identifier("block/fire_0")), atlas.getSprite(new Identifier("block/fire_1"))};
        // The particle atlas belongs to the particle manager, not the model manager: fetch it from the texture manager.
        Sprite glow = ((SpriteAtlasTexture) c.getTextureManager().getTexture(SpriteAtlasTexture.PARTICLE_ATLAS_TEXTURE)).getSprite(new Identifier("flash"));
        var consumers = ctx.consumers();
        MatrixStack m = ctx.matrixStack();
        for (Entity e : c.world.getEntities()) {
            if (!(e instanceof BlockDisplayEntity d) || e.squaredDistanceTo(cam) > 96 * 96 || d.getRenderState() == null) continue;
            BlockState s = d.getBlockState();
            boolean isWater = s.isOf(Blocks.WATER), isFire = s.isOf(Blocks.CAVE_AIR);
            if (!isWater && !isFire && !s.isOf(Blocks.STRUCTURE_VOID)) continue;
            Vec3d at = e.getLerpedPos(td).subtract(cam);
            Matrix4f shape = d.getRenderState().transformation().interpolate(d.getLerpProgress(td)).getMatrix();
            m.push();
            m.translate(at.x, at.y, at.z);
            if (isFire) {
                // Flames always face the camera like real fire; only the display's center and size are used.
                Vector3f center = shape.transformPosition(new Vector3f(0.5f));
                float size = new Vector3f(shape.getScale(new Vector3f())).length() / 1.732f;
                m.translate(center.x, center.y, center.z);
                m.multiply(ctx.camera().getRotation());
                fire(m, consumers, flames, glow, size, time, e.getId());
            } else {
                m.multiplyPositionMatrix(shape);
                VertexConsumer vc = consumers.getBuffer(RenderLayer.getEntityTranslucent(PlayerScreenHandler.BLOCK_ATLAS_TEXTURE));
                if (isWater) { // lit from within a little, so bending water stays visible at night and in caves
                    int l = WorldRenderer.getLightmapCoordinates(c.world, e.getBlockPos());
                    blob(m, vc, water, LightmapTextureManager.pack(Math.max(LightmapTextureManager.getBlockLightCoordinates(l), 10), LightmapTextureManager.getSkyLightCoordinates(l)), time, e.getId());
                }
                else wind(m, vc, white, time, e.getId());
            }
            m.pop();
        }
    }

    /**
     * A living flame facing the camera: an orange halo of light behind two layers of animated fire (a wide orange body
     * and a smaller, hotter yellow-white core), flickering in size and swaying, all glowing at full brightness.
     */
    static void fire(MatrixStack m, net.minecraft.client.render.VertexConsumerProvider consumers, Sprite[] flames, Sprite glow, float size, float time, int seed) {
        float flicker = 1 + 0.12f * (float) Math.sin(time * 1.7f + seed) + 0.06f * (float) Math.sin(time * 4.3f + seed * 2);
        float s = size * flicker;
        if (s < 0.03f) return;
        m.multiply(RotationAxis.POSITIVE_Z.rotation(0.15f * (float) Math.sin(time * 0.9f + seed)));
        quad(m, consumers.getBuffer(RenderLayer.getEntityTranslucentEmissive(SpriteAtlasTexture.PARTICLE_ATLAS_TEXTURE)), glow, s * 2.6f, s * 2.6f, 0, 1f, 0.45f, 0.1f, 0.4f);
        VertexConsumer vc = consumers.getBuffer(RenderLayer.getEntityTranslucentEmissive(PlayerScreenHandler.BLOCK_ATLAS_TEXTURE));
        Sprite body = flames[Math.floorMod(seed, 2)], core = flames[Math.floorMod(seed + 1, 2)];
        quad(m, vc, body, s * 1.3f, s * 1.7f, s * 0.25f, 1f, 0.55f, 0.18f, 0.95f);
        m.translate(0, 0, 0.01f); // in front of the body
        quad(m, vc, core, s * 0.8f, s * 1.1f, s * 0.1f, 1f, 0.92f, 0.6f, 1f);
    }

    /** Camera-facing rectangle, w wide and h tall, raised by `up` (flames sit above their center). */
    static void quad(MatrixStack m, VertexConsumer vc, Sprite sp, float w, float h, float up, float r, float g, float b, float a) {
        Matrix4f pm = m.peek().getPositionMatrix();
        Matrix3f nm = m.peek().getNormalMatrix();
        float x = w / 2, y0 = up - h / 2, y1 = up + h / 2;
        float[][] corners = {{-x, y0, sp.getMinU(), sp.getMaxV()}, {x, y0, sp.getMaxU(), sp.getMaxV()}, {x, y1, sp.getMaxU(), sp.getMinV()}, {-x, y1, sp.getMinU(), sp.getMinV()}};
        for (float[] q : corners)
            vc.vertex(pm, q[0], q[1], 0).color(r, g, b, a).texture(q[2], q[3]).overlay(OverlayTexture.DEFAULT_UV)
                    .light(LightmapTextureManager.MAX_LIGHT_COORDINATE).normal(nm, 0, 0, 1).next();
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
