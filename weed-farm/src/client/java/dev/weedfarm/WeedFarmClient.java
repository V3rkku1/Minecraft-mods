package dev.weedfarm;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import org.joml.Vector3f;

public class WeedFarmClient implements ClientModInitializer {
    // Vanilla "Super Secret Settings" shader: wavy, colour-shifting screen.
    static final Identifier WOBBLE = new Identifier("shaders/post/wobble.json");
    static boolean shaderOn;

    @Override
    public void onInitializeClient() {
        BlockRenderLayerMap.INSTANCE.putBlock(WeedFarm.CROP, RenderLayer.getCutout());

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            StatusEffectInstance high = mc.player == null ? null : mc.player.getStatusEffect(WeedFarm.HIGH);
            var pp = mc.gameRenderer.getPostProcessor();
            if (high != null) {
                // Reapply if something else (F5 camera change, spectating) replaced it.
                if (pp == null || !pp.getName().equals(WOBBLE.toString())) mc.gameRenderer.loadPostProcessor(WOBBLE);
                shaderOn = true;
                swirl(mc, high.getAmplifier());
            } else if (shaderOn) {
                shaderOn = false;
                if (pp != null && pp.getName().equals(WOBBLE.toString())) mc.gameRenderer.disablePostProcessor();
            }
        });

        // Pulsing rainbow wash over the screen, stronger per level, fading out over the last 5 seconds.
        HudRenderCallback.EVENT.register((ctx, delta) -> {
            MinecraftClient mc = MinecraftClient.getInstance();
            StatusEffectInstance high = mc.player == null ? null : mc.player.getStatusEffect(WeedFarm.HIGH);
            if (high == null) return;
            float t = (mc.player.age + delta) / 20f;
            float fade = Math.min(1, high.getDuration() / 100f);
            float alpha = (0.10f + 0.07f * high.getAmplifier()) * (0.6f + 0.4f * MathHelper.sin(t * 2.3f)) * fade;
            int w = ctx.getScaledWindowWidth(), h = ctx.getScaledWindowHeight();
            int top = MathHelper.hsvToRgb((t * 0.15f) % 1, 0.9f, 1), bottom = MathHelper.hsvToRgb((t * 0.15f + 0.5f) % 1, 0.9f, 1);
            int a = (int) (alpha * 255) << 24;
            ctx.fillGradient(0, 0, w, h, a | top, a | bottom);
        });
    }

    /** Rainbow dust spiralling around the player. */
    static void swirl(MinecraftClient mc, int level) {
        var p = mc.player;
        for (int i = 0; i <= level; i++) {
            float ang = p.age * 0.3f + i * 2.1f, hue = (p.age * 0.02f + i * 0.33f) % 1;
            int rgb = MathHelper.hsvToRgb(hue, 1, 1);
            var dust = new DustParticleEffect(new Vector3f((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f), 1.2f);
            double r = 1.2 + 0.4 * MathHelper.sin(p.age * 0.1f);
            mc.world.addParticle(dust, p.getX() + Math.cos(ang) * r, p.getY() + 0.5 + (p.age % 40) / 20.0, p.getZ() + Math.sin(ang) * r, 0, 0, 0);
        }
    }
}
