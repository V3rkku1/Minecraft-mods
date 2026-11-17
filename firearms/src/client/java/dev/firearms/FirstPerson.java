package dev.firearms;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import org.joml.Matrix4f;

/** Replaces vanilla first-person rendering for these items: hip/ADS pose, recoil, reload animation, moving parts, muzzle flash. No arms (skipped). */
public final class FirstPerson {
    /**
     * hip = position at the hip (blocks, camera space), adsZ = distance in front of the eye when aiming,
     * scale = model scale, sightY = height of the sight line in model pixels, muzzle = model pixels.
     */
    private record View(String model, float hipX, float hipY, float hipZ, float adsZ, float scale, float sightY,
                        float mx, float my, float mz, float flash, float magDrop, float slideTravel, float climb, float push) {}

    private static final View PISTOL = new View("heavy_pistol", 0.22f, -0.2f, -0.4f, -0.27f, 0.2f, 13.85f, 8, 10.95f, -8.5f, 3, 32, 3.5f, 9, 0.07f);
    private static final View RIFLE = new View("ak_rifle", 0.2f, -0.17f, -0.32f, -0.2f, 0.4f, 14.4f, 8, 11.6f, -14.5f, 3.5f, 28, 5, 3, 0.035f);

    /** @return true if this item was drawn (or deliberately hidden) here. */
    public static boolean render(AbstractClientPlayerEntity player, float td, Hand hand, float swing, ItemStack stack, float equip, MatrixStack m, VertexConsumerProvider vcp, int light) {
        boolean gun = stack.getItem() instanceof GunItem, knife = stack.isOf(Firearms.KNIFE);
        if (!gun && !knife) return false;
        if (hand == Hand.OFF_HAND) return true; // these are one-handed in the main hand only
        float time = player.getWorld().getTime() + td;
        m.push();
        m.translate(0, -0.6f * equip, 0);
        if (gun) gun((GunItem) stack.getItem(), stack, time, td, m, vcp, light);
        else knife(stack, time, swing, m, vcp, light);
        m.pop();
        return true;
    }

    private static void gun(GunItem g, ItemStack s, float time, float td, MatrixStack m, VertexConsumerProvider vcp, int light) {
        View v = g == Firearms.HEAVY_PISTOL ? PISTOL : RIFLE;
        float a = Anim.smooth(FirearmsClient.ads(td)), k = MathHelper.lerp(td, FirearmsClient.prevKick, FirearmsClient.kick);
        long end = GunItem.reloadEnd(s);
        float p = end > time ? 1 - (end - time) / g.spec.reloadTicks() : -1, tilt = Anim.tilt(p);

        // Hip -> sights: the sight line ends up exactly on the screen centre.
        m.translate(MathHelper.lerp(a, v.hipX, 0), MathHelper.lerp(a, v.hipY, -v.scale * (v.sightY - 8) / 16), MathHelper.lerp(a, v.hipZ, v.adsZ) + v.push * k);
        m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(4 * (1 - a))); // canted in toward the crosshair at the hip
        m.multiply(RotationAxis.POSITIVE_X.rotationDegrees(v.climb * k)); // muzzle climb
        m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(FirearmsClient.kickRoll * k)); // and a little twist
        m.translate(0, -0.08f * tilt, 0.03f * tilt);
        m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(30 * tilt)); // roll the mag well toward you
        m.multiply(RotationAxis.POSITIVE_X.rotationDegrees(10 * tilt));
        m.scale(v.scale, v.scale, v.scale);

        part(v.model + "_body", s, m, vcp, light, 0, 0);
        part(v.model + "_mag", s, m, vcp, light, Anim.mag(p, v.magDrop), 0);
        boolean lockedBack = g == Firearms.HEAVY_PISTOL && FirearmsClient.ammo(s) <= 0 && p < 0;
        float back = Math.max(lockedBack ? 1 : MathHelper.lerp(td, FirearmsClient.prevSlide, FirearmsClient.slide), Anim.rack(p));
        part(v.model + (g == Firearms.HEAVY_PISTOL ? "_slide" : "_bolt"), s, m, vcp, light, 0, back * v.slideTravel);
        if (time - FirearmsClient.shotTick < 0.6f) flash(m, vcp, v); // a blink, not a strobe
    }

    private static void knife(ItemStack s, float time, float swing, MatrixStack m, VertexConsumerProvider vcp, int light) {
        float equip = Math.min(1, (time - FirearmsClient.knifeEquip) / 16), inspect = (time - FirearmsClient.knifeInspect) / 48;
        float handles = Anim.handles(equip, inspect), thrust = MathHelper.sin(swing * MathHelper.PI);
        float roll = equip < 1 ? 360 * Anim.smooth(equip) : inspect >= 0 && inspect < 1 ? 360 * Anim.smooth(inspect) : 0;
        m.translate(0.28f - 0.08f * thrust, -0.3f + 0.05f * thrust, -0.5f - 0.3f * thrust);
        m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(8));
        m.multiply(RotationAxis.POSITIVE_X.rotationDegrees(12 - 15 * thrust)); // blade a little up, dips on the stab
        m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(roll)); // wrist twirl
        m.scale(0.2f, 0.2f, 0.2f);
        part("butterfly_knife_blade", s, m, vcp, light, 0, 0);
        for (int side : new int[]{1, -1}) { // both handles swing around the pivot pin, in opposite directions
            m.push();
            m.translate(0, 0.8f / 16, -7.3f / 16);
            m.multiply(RotationAxis.POSITIVE_X.rotationDegrees(side * handles));
            m.translate(0, -0.8f / 16, 7.3f / 16);
            part(side > 0 ? "butterfly_knife_handle_a" : "butterfly_knife_handle_b", s, m, vcp, light, 0, 0);
            m.pop();
        }
    }

    /** Draws one part model; y/z offsets in model pixels. */
    private static void part(String name, ItemStack s, MatrixStack m, VertexConsumerProvider vcp, int light, float y, float z) {
        MinecraftClient mc = MinecraftClient.getInstance();
        m.push();
        m.translate(0, y / 16, z / 16);
        mc.getItemRenderer().renderItem(s, ModelTransformationMode.NONE, false, m, vcp, light, OverlayTexture.DEFAULT_UV,
                mc.getBakedModelManager().getModel(new Identifier("firearms", "item/" + name)));
        m.pop();
    }

    /** Small three-pronged flame at the muzzle, rolled randomly every shot. */
    private static void flash(MatrixStack m, VertexConsumerProvider vcp, View v) {
        VertexConsumer vc = vcp.getBuffer(RenderLayer.getLightning());
        m.push();
        m.translate((v.mx - 8) / 16, (v.my - 8) / 16, (v.mz - 8) / 16);
        m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(FirearmsClient.flashRoll));
        Matrix4f mat = m.peek().getPositionMatrix();
        float s = v.flash / 16, l = s * 2;
        for (int i = 0; i < 3; i++) {
            float ang = i * MathHelper.PI / 3, cx = MathHelper.cos(ang) * s, cy = MathHelper.sin(ang) * s;
            quad(vc, mat, -cx, -cy, 0, cx, cy, 0, cx * 0.2f, cy * 0.2f, -l, -cx * 0.2f, -cy * 0.2f, -l, 1f, 0.7f, 0.3f, 0.45f);
        }
        m.pop();
    }

    private static void quad(VertexConsumer vc, Matrix4f m, float x0, float y0, float z0, float x1, float y1, float z1,
                             float x2, float y2, float z2, float x3, float y3, float z3, float r, float g, float b, float a) {
        float[][] p = {{x0, y0, z0}, {x1, y1, z1}, {x2, y2, z2}, {x3, y3, z3}};
        for (int i : new int[]{0, 1, 2, 3, 3, 2, 1, 0}) vc.vertex(m, p[i][0], p[i][1], p[i][2]).color(r, g, b, a).next(); // both sides
    }
}
