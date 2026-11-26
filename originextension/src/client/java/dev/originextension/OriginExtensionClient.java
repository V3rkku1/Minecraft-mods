package dev.originextension;

import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.tag.convention.v1.ConventionalBlockTags;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.*;
import net.minecraft.item.PickaxeItem;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

public class OriginExtensionClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        WorldRenderEvents.LAST.register(ctx -> {
            var mc = MinecraftClient.getInstance();
            var p = mc.player;
            if (p == null || mc.world == null) return;
            // Blind cane sense: sneak to see outlines of nearby solid blocks. Autistic pattern sense: pickaxe shows ores.
            boolean cane = p.isSneaking() && p.hasStatusEffect(OriginExtension.BLIND);
            boolean ores = p.getMainHandStack().getItem() instanceof PickaxeItem && p.hasStatusEffect(OriginExtension.AUTISTIC);
            if (!cane && !ores) return;
            int r = ores ? 6 : 3;
            Vec3d cam = ctx.camera().getPos();
            Matrix4f mat = ctx.matrixStack().peek().getPositionMatrix();
            BufferBuilder b = Tessellator.getInstance().getBuffer();
            b.begin(VertexFormat.DrawMode.DEBUG_LINES, VertexFormats.POSITION_COLOR);
            int n = 0;
            for (BlockPos pos : BlockPos.iterateOutwards(p.getBlockPos(), r, r, r)) {
                var state = mc.world.getBlockState(pos);
                if (state.isAir()) continue;
                if (ores && state.isIn(ConventionalBlockTags.ORES)) { box(b, mat, pos, cam, 1f, 0.8f, 0.2f); n++; }
                else if (cane && exposed(mc, pos)) { box(b, mat, pos, cam, 0.9f, 0.9f, 1f); n++; }
            }
            if (n == 0) { b.end(); return; }
            RenderSystem.setShader(GameRenderer::getPositionColorProgram);
            RenderSystem.disableDepthTest();
            BufferRenderer.drawWithGlobalProgram(b.end());
            RenderSystem.enableDepthTest();
        });
    }

    static boolean exposed(MinecraftClient mc, BlockPos pos) {
        for (Direction d : Direction.values()) if (mc.world.getBlockState(pos.offset(d)).isAir()) return true;
        return false;
    }

    static void box(BufferBuilder b, Matrix4f m, BlockPos pos, Vec3d cam, float r, float g, float bl) {
        float x = (float) (pos.getX() - cam.x), y = (float) (pos.getY() - cam.y), z = (float) (pos.getZ() - cam.z);
        float[][] c = new float[8][];
        for (int i = 0; i < 8; i++) c[i] = new float[]{x + (i & 1), y + (i >> 1 & 1), z + (i >> 2 & 1)};
        int[] edges = {0,1, 2,3, 4,5, 6,7, 0,2, 1,3, 4,6, 5,7, 0,4, 1,5, 2,6, 3,7};
        for (int i : edges) b.vertex(m, c[i][0], c[i][1], c[i][2]).color(r, g, bl, 1f).next();
    }
}
