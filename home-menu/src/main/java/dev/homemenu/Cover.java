package dev.homemenu;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;

/** Album cover of the system media as a texture. ImageIO, because covers are usually JPEG and NativeImage only reads PNG. */
final class Cover {
    static final Identifier ID = new Identifier("homemenu", "cover");
    static byte[] loaded;
    static int w, h;
    static boolean ok;

    static boolean ready() {
        byte[] a = SystemMedia.art;
        if (a == loaded) return ok;
        loaded = a;
        ok = false;
        if (a == null) return false;
        try {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(a));
            if (img == null) return false;
            w = img.getWidth(); h = img.getHeight();
            NativeImage n = new NativeImage(w, h, false);
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                int argb = img.getRGB(x, y);
                n.setColor(x, y, (argb & 0xFF00FF00) | (argb & 0xFF) << 16 | (argb >> 16 & 0xFF)); // ARGB -> ABGR
            }
            MinecraftClient.getInstance().getTextureManager().registerTexture(ID, new NativeImageBackedTexture(n));
            ok = true;
        } catch (Exception e) {
            HomeMenu.LOG.debug("Bad cover image", e);
        }
        return ok;
    }

    static void draw(DrawContext c, int x, int y, int size) {
        c.drawTexture(ID, x, y, size, size, 0, 0, w, h, w, h);
    }
}
