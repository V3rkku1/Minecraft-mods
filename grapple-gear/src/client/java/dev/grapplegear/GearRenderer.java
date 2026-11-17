package dev.grapplegear;

import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityFeatureRendererRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.model.*;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.*;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.entity.feature.FeatureRendererContext;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import org.joml.Quaternionf;

import java.util.function.Consumer;

/** 3D gear on the player's body, plus wires and hook heads in the world. Models are built in code (skipped: Blockbench/JSON entity models). */
final class GearRenderer {
    // Texture: metal on top, leather below, dark steel in columns 60-63; each part's UV points into its colour.
    private static final Identifier TEX = new Identifier("grapplegear", "textures/entity/gear.png");
    private static final ModelPart GEAR = model(r -> {
        // Body space in pixels: neck at y=0, feet-ward is +y, front is -z, player's left is +x.
        add(r, "belt", 0, 32, -5.5f, 10, -3.5f, 11, 2, 7);
        add(r, "tank", 0, 16, -3, 1, 3, 6, 8, 2);
        for (int s : new int[]{1, -1}) {
            float x = s > 0 ? 5.5f : -8.5f;
            add(r, "canister" + s, 0, 0, x, 8, -4.5f, 3, 3, 8);
            add(r, "launcher" + s, 0, 12, x + 0.25f, 6.5f, -3.5f, 2.5f, 1.5f, 3);
            add(r, "tip" + s, 60, 20, x + 1, 7, -5.5f, 1, 1, 1);
            add(r, "pipe" + s, 40, 0, s > 0 ? 2.5f : -3.5f, 9, 3, 1, 1, 4); // tank to canister hose
        }
    });
    /** Hook head pointing along +z, tip at the origin. */
    private static final ModelPart HOOK = model(r -> {
        add(r, "shaft", 24, 0, -1, -1, -5, 2, 2, 4);
        add(r, "head", 24, 8, -1.5f, -1.5f, -1, 3, 3, 2);
        add(r, "prongs", 24, 16, -3, -0.5f, -2.5f, 6, 1, 1);
    });
    /** 1-pixel-thick wire, one block long along +y; scaled to length when drawn. */
    private static final ModelPart WIRE = model(r -> add(r, "wire", 60, 40, -0.5f, 0, -0.5f, 1, 16, 1));

    private static ModelPart model(Consumer<ModelPartData> parts) {
        ModelData d = new ModelData();
        parts.accept(d.getRoot());
        return TexturedModelData.of(d, 64, 64).createModel();
    }

    private static void add(ModelPartData r, String name, int u, int v, float x, float y, float z, float w, float h, float d) {
        r.addChild(name, ModelPartBuilder.create().uv(u, v).cuboid(x, y, z, w, h, d), ModelTransform.NONE);
    }

    static void register() {
        LivingEntityFeatureRendererRegistrationCallback.EVENT.register((type, renderer, helper, ctx) -> {
            if (renderer instanceof PlayerEntityRenderer r) helper.register(new Worn(r));
        });
        WorldRenderEvents.AFTER_TRANSLUCENT.register(GearRenderer::wires);
    }

    private static class Worn extends FeatureRenderer<AbstractClientPlayerEntity, PlayerEntityModel<AbstractClientPlayerEntity>> {
        Worn(FeatureRendererContext<AbstractClientPlayerEntity, PlayerEntityModel<AbstractClientPlayerEntity>> ctx) { super(ctx); }

        @Override
        public void render(MatrixStack m, VertexConsumerProvider vcp, int light, AbstractClientPlayerEntity p, float limbAngle, float limbDistance, float tickDelta, float animationProgress, float headYaw, float headPitch) {
            if (!GrappleGear.wearing(p)) return;
            m.push();
            getContextModel().body.rotate(m); // follow the torso when sneaking
            GEAR.render(m, vcp.getBuffer(RenderLayer.getEntityCutout(TEX)), light, OverlayTexture.DEFAULT_UV);
            m.pop();
        }
    }

    private static void wires(WorldRenderContext ctx) {
        float td = ctx.tickDelta();
        Vec3d cam = ctx.camera().getPos();
        MatrixStack m = ctx.matrixStack();
        VertexConsumerProvider.Immediate imm = MinecraftClient.getInstance().getBufferBuilders().getEntityVertexConsumers();
        VertexConsumer vc = imm.getBuffer(RenderLayer.getEntityCutout(TEX));
        boolean any = false;
        for (PlayerEntity p : ctx.world().getPlayers()) {
            Vec3d[] ends = GrappleGearClient.wireEnds(p, td);
            for (int i = 0; i < 2; i++) {
                if (ends[i] == null) continue;
                any = true;
                Vec3d a = GrappleGearClient.hip(p, i, td), b = ends[i], d = b.subtract(a);
                if (d.lengthSquared() < 1e-4) continue;
                Vec3d n = d.normalize();
                m.push();
                m.translate(a.x - cam.x, a.y - cam.y, a.z - cam.z);
                m.multiply(new Quaternionf().rotationTo(0, 1, 0, (float) n.x, (float) n.y, (float) n.z));
                m.scale(1, (float) d.length(), 1);
                WIRE.render(m, vc, light(ctx, a.lerp(b, 0.5)), OverlayTexture.DEFAULT_UV);
                m.pop();
                m.push();
                m.translate(b.x - cam.x, b.y - cam.y, b.z - cam.z);
                m.multiply(new Quaternionf().rotationTo(0, 0, 1, (float) n.x, (float) n.y, (float) n.z));
                HOOK.render(m, vc, light(ctx, b.subtract(n.multiply(0.3))), OverlayTexture.DEFAULT_UV);
                m.pop();
            }
        }
        if (any) imm.draw(RenderLayer.getEntityCutout(TEX));
    }

    private static int light(WorldRenderContext ctx, Vec3d p) { return WorldRenderer.getLightmapCoordinates(ctx.world(), BlockPos.ofFloored(p)); }
}
