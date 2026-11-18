package dev.firearms;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.util.math.Vec3d;
import org.joml.Quaternionf;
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

/** Replaces vanilla first-person rendering for these items: hip/ADS pose, recoil, reload animation, moving parts, muzzle flash, your arms. */
public final class FirstPerson {
    /**
     * hip = position at the hip (blocks, camera space), adsZ = distance in front of the eye when aiming,
     * scale = model scale, sightY = height of the sight line in model pixels, muzzle = model pixels.
     */
    private record View(String model, float hipX, float hipY, float hipZ, float adsZ, float scale, float sightY,
                        float mx, float my, float mz, float flash, float magDrop, float slideTravel, float climb, float push,
                        Vec3d grip, Vec3d support, Vec3d supportDir, Vec3d magBottom, Vec3d rackPoint) {}

    // Hand targets are in model pixels; directions point from the shoulder toward the hand (gun frame: -z forward, +y up).
    private static final Vec3d RIGHT_ARM = new Vec3d(-0.3, 0.45, -1);

    private static final View PISTOL = new View("heavy_pistol", 0.22f, -0.2f, -0.4f, -0.27f, 0.2f, 13.85f, 8, 10.95f, -8.5f, 3, 32, 3.5f, 9, 0.07f,
            new Vec3d(8, 3.5, 10.2), new Vec3d(7.4, 2.6, 9.4), new Vec3d(0.35, 0.5, -1), new Vec3d(8, -3.6, 10.2), new Vec3d(8, 11.5, 13.6));
    private static final View RIFLE = new View("ak_rifle", 0.2f, -0.17f, -0.32f, -0.2f, 0.4f, 14.4f, 8, 11.6f, -14.5f, 3.5f, 28, 5, 3, 0.035f,
            new Vec3d(8, 6.6, 14.8), new Vec3d(8, 10.0, 0.5), new Vec3d(0.55, 0.4, -1), new Vec3d(8, 1.0, 5.8), new Vec3d(9.8, 12.4, 6.6));

    /** @return true if this item was drawn (or deliberately hidden) here. */
    public static boolean render(AbstractClientPlayerEntity player, float td, Hand hand, float swing, ItemStack stack, float equip, MatrixStack m, VertexConsumerProvider vcp, int light) {
        boolean gun = stack.getItem() instanceof GunItem, knife = stack.isOf(Firearms.KNIFE);
        if (!gun && !knife) return false;
        if (hand == Hand.OFF_HAND) return true; // these are one-handed in the main hand only
        float time = player.getWorld().getTime() + td;
        m.push();
        m.translate(0, -0.6f * equip, 0);
        if (gun) gun(player, (GunItem) stack.getItem(), stack, time, td, m, vcp, light);
        else knife(player, stack, time, swing, m, vcp, light);
        m.pop();
        return true;
    }

    private static void gun(AbstractClientPlayerEntity player, GunItem g, ItemStack s, float time, float td, MatrixStack m, VertexConsumerProvider vcp, int light) {
        View v = g == Firearms.HEAVY_PISTOL ? PISTOL : RIFLE;
        float a = Anim.smooth(FirearmsClient.ads(td)), k = MathHelper.lerp(td, FirearmsClient.prevKick, FirearmsClient.kick);
        long end = GunItem.reloadEnd(s);
        float p = end > time ? 1 - (end - time) / g.spec.reloadTicks() : -1, tilt = Anim.tilt(p);

        // Hip -> sights: the sight line ends up exactly on the screen centre.
        m.translate(MathHelper.lerp(a, v.hipX, 0), MathHelper.lerp(a, v.hipY, -v.scale * (v.sightY - 8) / 16), MathHelper.lerp(a, v.hipZ, v.adsZ) + v.push * k);
        m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(4 * (1 - a))); // canted in toward the crosshair at the hip
        m.multiply(RotationAxis.POSITIVE_X.rotationDegrees(v.climb * k)); // muzzle climb
        m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(FirearmsClient.kickRoll * k)); // and a little twist
        float sprint = Anim.smooth(MathHelper.lerp(td, FirearmsClient.prevSprint, FirearmsClient.sprint)); // gun lowered while sprinting
        m.translate(-0.04f * sprint, -0.06f * sprint, 0.02f * sprint);
        m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(30 * sprint));
        m.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-18 * sprint));
        m.translate(0, -0.08f * tilt, 0.03f * tilt);
        m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(30 * tilt)); // roll the mag well toward you
        m.multiply(RotationAxis.POSITIVE_X.rotationDegrees(10 * tilt));
        boolean lockedBack = g == Firearms.HEAVY_PISTOL && FirearmsClient.ammo(s) <= 0 && p < 0;
        float back = Math.max(lockedBack ? 1 : MathHelper.lerp(td, FirearmsClient.prevSlide, FirearmsClient.slide), Anim.rack(p));
        float mag = Anim.mag(p, v.magDrop);

        // Right hand on the grip; the left supports the gun, follows the magazine out and the new one in, then racks.
        arm(player, true, px(v, v.grip), RIGHT_ARM, m, vcp, light);
        float onMag = Anim.smooth((p - 0.08f) / 0.07f) * (1 - Anim.smooth((p - 0.7f) / 0.06f));
        float onRack = Anim.smooth((p - 0.72f) / 0.04f) * (1 - Anim.smooth((p - 0.88f) / 0.06f));
        Vec3d left = v.support.lerp(v.magBottom.add(0, mag, 0), onMag).lerp(v.rackPoint.add(0, 0, back * v.slideTravel), onRack);
        arm(player, false, px(v, left), v.supportDir, m, vcp, light);

        m.scale(v.scale, v.scale, v.scale);
        part(v.model + "_body", s, m, vcp, light, 0, 0);
        part(v.model + "_mag", s, m, vcp, light, mag, 0);
        part(v.model + (g == Firearms.HEAVY_PISTOL ? "_slide" : "_bolt"), s, m, vcp, light, 0, back * v.slideTravel);
        if (time - FirearmsClient.shotTick < 0.6f) flash(m, vcp, v); // a blink, not a strobe
    }

    private static void knife(AbstractClientPlayerEntity player, ItemStack s, float time, float swing, MatrixStack m, VertexConsumerProvider vcp, int light) {
        float equip = Math.min(1, (time - FirearmsClient.knifeEquip) / 16), inspect = (time - FirearmsClient.knifeInspect) / 48;
        float handles = Anim.handles(equip, inspect), thrust = MathHelper.sin(swing * MathHelper.PI);
        float roll = equip < 1 ? 360 * Anim.smooth(equip) : inspect >= 0 && inspect < 1 ? 360 * Anim.smooth(inspect) : 0;
        m.translate(0.28f - 0.08f * thrust, -0.3f + 0.05f * thrust, -0.5f - 0.3f * thrust);
        m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(8));
        m.multiply(RotationAxis.POSITIVE_X.rotationDegrees(12 - 15 * thrust)); // blade a little up, dips on the stab
        arm(player, true, new Vec3d(0, 0.01, -0.01), RIGHT_ARM, m, vcp, light); // grip sits on the twirl axis, so the hand stays put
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

    /** Model pixels to the gun's frame before scaling. */
    private static Vec3d px(View v, Vec3d p) { return p.subtract(8, 8, 8).multiply(v.scale / 16); }

    /**
     * Your own skin's arm, placed so the hand is at `hand` and the arm runs back along `dir` toward the shoulder.
     * Drawn from the model parts directly: vanilla's arm render would apply the third-person aiming pose.
     */
    private static void arm(AbstractClientPlayerEntity p, boolean right, Vec3d hand, Vec3d dir, MatrixStack m, VertexConsumerProvider vcp, int light) {
        PlayerEntityModel<AbstractClientPlayerEntity> model = ((PlayerEntityRenderer) MinecraftClient.getInstance().getEntityRenderDispatcher().getRenderer(p)).getModel();
        ModelPart arm = right ? model.rightArm : model.leftArm, sleeve = right ? model.rightSleeve : model.leftSleeve;
        float side = right ? -1 : 1, handX = side * (5 + ("slim".equals(p.getModel()) ? 0.5f : 1)); // arm pivot is 5 px out, arm 3-4 px wide
        Vec3d d = dir.normalize();
        m.push();
        m.translate(hand.x, hand.y, hand.z);
        m.multiply(new Quaternionf().rotationTo(0, 1, 0, (float) d.x, (float) d.y, (float) d.z)); // model arms hang along +y, hand at the end
        m.translate(-handX / 16, -10.5f / 16, 0);
        for (ModelPart part : new ModelPart[]{arm, sleeve}) part.pitch = part.yaw = part.roll = 0;
        arm.render(m, vcp.getBuffer(RenderLayer.getEntitySolid(p.getSkinTexture())), light, OverlayTexture.DEFAULT_UV);
        sleeve.render(m, vcp.getBuffer(RenderLayer.getEntityTranslucent(p.getSkinTexture())), light, OverlayTexture.DEFAULT_UV);
        m.pop();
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
