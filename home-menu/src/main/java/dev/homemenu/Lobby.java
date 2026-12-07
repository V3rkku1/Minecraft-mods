package dev.homemenu;

import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.DiffuseLighting;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.DefaultSkinHelper;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;

/**
 * The player standing on a small grass island in the middle of the main menu. Turns toward the mouse,
 * breathes and swings its arms. Skipped: a real loaded world as backdrop (needs a whole client world).
 */
public final class Lobby {
    static PlayerEntityModel<?> model;
    static boolean slim;
    static final BlockState GRASS = Blocks.GRASS_BLOCK.getDefaultState();
    static final BlockState[][] ISLAND = {{GRASS, GRASS, GRASS}, {GRASS, GRASS, GRASS}, {Blocks.MOSS_BLOCK.getDefaultState(), GRASS, GRASS}};
    static final BlockState[][] ON_TOP = {{Blocks.POPPY.getDefaultState(), null, null}, {null, null, null}, {null, null, Blocks.DANDELION.getDefaultState()}};

    /** cx, feetY = where the feet stand on screen; scale = pixels per block. */
    public static void render(DrawContext c, int cx, int feetY, float scale, int mx, int my) {
        MinecraftClient mc = MinecraftClient.getInstance();
        var profile = mc.getSession().getProfile();
        Identifier skin = mc.getSkinProvider().loadSkin(profile);
        if (model == null) {
            var tex = mc.getSkinProvider().getTextures(profile).get(MinecraftProfileTexture.Type.SKIN);
            slim = tex != null ? "slim".equals(tex.getMetadata("model")) : "slim".equals(DefaultSkinHelper.getModel(profile.getId()));
            model = new PlayerEntityModel<>(mc.getEntityModelLoader().getModelPart(slim ? EntityModelLayers.PLAYER_SLIM : EntityModelLayers.PLAYER), slim);
        }
        float t = (Util.getMeasuringTimeMs() % 1_000_000L) / 50f; // ticks
        float lookX = (float) Math.atan((mx - cx) / 120f), lookY = (float) Math.atan((my - (feetY - scale * 1.6f)) / 120f);

        MatrixStack m = c.getMatrices();
        m.push();
        m.translate(cx, feetY, 150);
        m.scale(scale, scale, -scale);
        m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(180)); // now y up, like an entity renderer
        m.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-18)); // camera slightly above
        m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(lookX * 25 + MathHelper.sin(t * 0.01f) * 8));
        DiffuseLighting.method_34742(); // entity-in-GUI lighting
        var consumers = c.getVertexConsumers();

        // Island: 3x3 blocks under the feet, one block deep.
        for (int x = 0; x < 3; x++) for (int z = 0; z < 3; z++) {
            m.push();
            m.translate(x - 1.5, -1, z - 1.5);
            mc.getBlockRenderManager().renderBlockAsEntity(ISLAND[x][z], m, consumers, LightmapTextureManager.MAX_LIGHT_COORDINATE, OverlayTexture.DEFAULT_UV);
            if (ON_TOP[x][z] != null) {
                m.translate(0, 1, 0);
                mc.getBlockRenderManager().renderBlockAsEntity(ON_TOP[x][z], m, consumers, LightmapTextureManager.MAX_LIGHT_COORDINATE, OverlayTexture.DEFAULT_UV);
            }
            m.pop();
        }

        // Player model (same transform as LivingEntityRenderer).
        m.push();
        m.scale(-1, -1, 1);
        m.translate(0, -1.501, 0);
        model.child = false;
        model.sneaking = false;
        model.head.yaw = lookX * 0.6f;
        model.head.pitch = lookY * 0.5f;
        model.hat.copyTransform(model.head);
        model.body.yaw = 0;
        float sway = MathHelper.cos(t * 0.09f) * 0.05f + 0.05f, swing = MathHelper.sin(t * 0.067f) * 0.05f;
        model.rightArm.pitch = swing; model.rightArm.roll = sway; model.rightArm.yaw = 0;
        model.leftArm.pitch = -swing; model.leftArm.roll = -sway; model.leftArm.yaw = 0;
        model.rightLeg.pitch = 0; model.leftLeg.pitch = 0;
        model.rightSleeve.copyTransform(model.rightArm); model.leftSleeve.copyTransform(model.leftArm);
        model.rightPants.copyTransform(model.rightLeg); model.leftPants.copyTransform(model.leftLeg);
        model.jacket.copyTransform(model.body);
        model.render(m, consumers.getBuffer(model.getLayer(skin)), LightmapTextureManager.MAX_LIGHT_COORDINATE, OverlayTexture.DEFAULT_UV, 1, 1, 1, 1);
        m.pop();

        c.draw();
        DiffuseLighting.enableGuiDepthLighting();
        m.pop();
    }
}
