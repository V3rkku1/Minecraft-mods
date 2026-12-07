package dev.homemenu;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.gl.PostEffectProcessor;
import net.minecraft.client.gl.SimpleFramebuffer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.util.Identifier;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * Frosted "liquid glass" panels. After a screen draws its background, capture() runs vanilla's blur shader
 * (shaders/post/blur.json) on a copy of the frame; glass() then draws that blurred copy inside a panel's
 * rounded rect, plus a tint, a top highlight and a light rim.
 */
public final class Glass {
    static PostEffectProcessor blur;
    static Framebuffer sharp, blurred;
    static boolean ready, failed;

    /** Call right after the background is drawn. blurAll = leave the whole background blurred too. */
    public static void capture(DrawContext c, boolean blurAll) {
        ready = false;
        if (failed) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        c.draw();
        Framebuffer main = mc.getFramebuffer();
        int w = main.textureWidth, h = main.textureHeight;
        try {
            if (blur == null) {
                blur = new PostEffectProcessor(mc.getTextureManager(), mc.getResourceManager(), main, new Identifier("shaders/post/blur.json"));
                sharp = new SimpleFramebuffer(w, h, false, MinecraftClient.IS_SYSTEM_MAC);
                blurred = new SimpleFramebuffer(w, h, false, MinecraftClient.IS_SYSTEM_MAC);
                blur.setupDimensions(w, h);
            }
            if (sharp.textureWidth != w || sharp.textureHeight != h) {
                sharp.resize(w, h, MinecraftClient.IS_SYSTEM_MAC);
                blurred.resize(w, h, MinecraftClient.IS_SYSTEM_MAC);
                blur.setupDimensions(w, h);
            }
        } catch (Exception e) {
            failed = true; // e.g. a shader pack replaced the shader: fall back to plain panels
            return;
        }
        if (!blurAll) copy(main, sharp, w, h);
        RenderSystem.disableBlend();
        RenderSystem.disableDepthTest();
        blur.render(mc.getTickDelta());
        blur.render(mc.getTickDelta()); // second pass: softer, closer to the reference
        copy(main, blurred, w, h);
        if (!blurAll) copy(sharp, main, w, h);
        main.beginWrite(false);
        RenderSystem.enableDepthTest();
        RenderSystem.enableBlend();
        ready = true;
    }

    static void copy(Framebuffer from, Framebuffer to, int w, int h) {
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, from.fbo);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, to.fbo);
        GlStateManager._glBlitFrameBuffer(0, 0, w, h, 0, 0, w, h, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0);
    }

    /** Glass panel with 3px rounded corners. Falls back to a dark panel if blur is unavailable. */
    public static void glass(DrawContext c, int x, int y, int w, int h) {
        if (!ready) { Ui.panel(c, x, y, w, h, 0xD0161A22, 0x40FFFFFF); return; }
        c.draw();
        int sw = c.getScaledWindowWidth(), sh = c.getScaledWindowHeight();
        Matrix4f m = c.getMatrices().peek().getPositionMatrix();
        RenderSystem.setShaderTexture(0, blurred.getColorAttachment());
        RenderSystem.setShader(GameRenderer::getPositionTexProgram);
        RenderSystem.disableBlend();
        BufferBuilder b = Tessellator.getInstance().getBuffer();
        b.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_TEXTURE);
        // Rounded rect as 5 strips (corner radius 3).
        int[][] rows = {{y, y + 1, 3}, {y + 1, y + 2, 2}, {y + 2, y + 3, 1}, {y + 3, y + h - 3, 0}, {y + h - 3, y + h - 2, 1}, {y + h - 2, y + h - 1, 2}, {y + h - 1, y + h, 3}};
        for (int[] r : rows) quad(b, m, x + r[2], r[0], x + w - r[2], r[1], sw, sh);
        BufferRenderer.drawWithGlobalProgram(b.end());
        RenderSystem.enableBlend();
        // Tint, top sheen, rim (light on top, darker at the bottom).
        for (int[] r : rows) c.fill(x + r[2], r[0], x + w - r[2], r[1], 0x48101420);
        c.fillGradient(x + 3, y + 1, x + w - 3, y + Math.min(h / 2, 24), 0x30FFFFFF, 0x00FFFFFF);
        c.fill(x + 3, y, x + w - 3, y + 1, 0x70FFFFFF);
        c.fill(x + 3, y + h - 1, x + w - 3, y + h, 0x25FFFFFF);
        c.fillGradient(x, y + 3, x + 1, y + h - 3, 0x50FFFFFF, 0x18FFFFFF);
        c.fillGradient(x + w - 1, y + 3, x + w, y + h - 3, 0x50FFFFFF, 0x18FFFFFF);
        c.fill(x + 1, y + 1, x + 3, y + 2, 0x40FFFFFF); c.fill(x + w - 3, y + 1, x + w - 1, y + 2, 0x40FFFFFF);
        c.fill(x + 1, y + 2, x + 2, y + 3, 0x40FFFFFF); c.fill(x + w - 2, y + 2, x + w - 1, y + 3, 0x40FFFFFF);
    }

    static void quad(BufferBuilder b, Matrix4f m, int x0, int y0, int x1, int y1, int sw, int sh) {
        float u0 = (float) x0 / sw, u1 = (float) x1 / sw, v0 = 1 - (float) y0 / sh, v1 = 1 - (float) y1 / sh; // GL textures are bottom-up
        b.vertex(m, x0, y1, 0).texture(u0, v1).next();
        b.vertex(m, x1, y1, 0).texture(u1, v1).next();
        b.vertex(m, x1, y0, 0).texture(u1, v0).next();
        b.vertex(m, x0, y0, 0).texture(u0, v0).next();
    }
}
