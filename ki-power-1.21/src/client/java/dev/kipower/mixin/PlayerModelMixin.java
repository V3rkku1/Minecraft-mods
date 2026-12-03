package dev.kipower.mixin;

import dev.kipower.KiClient;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.math.MathHelper;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import static dev.kipower.KiPower.*;

/** Arm poses: beam charge at the hip, both palms forward while firing, arms flared while charging ki, two fingers to the forehead after teleporting. */
@Mixin(PlayerEntityModel.class)
abstract class PlayerModelMixin<T extends LivingEntity> extends BipedEntityModel<T> {
    @Shadow @Final public ModelPart leftSleeve;
    @Shadow @Final public ModelPart rightSleeve;
    @Shadow @Final public ModelPart leftPants;
    @Shadow @Final public ModelPart rightPants;

    PlayerModelMixin(ModelPart root) { super(root); }

    @Inject(method = "setAngles(Lnet/minecraft/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void kipower$pose(T e, float limbAngle, float limbDistance, float age, float headYaw, float headPitch, CallbackInfo ci) {
        int f = KiClient.flags(e.getId());
        if ((f & (KAME_FIRE | KAME_CHARGE | TP_POSE | CHARGE | BOMB_CHARGE | DISC | FLYING | JUMP_CHARGE | LEAP)) == 0) return;
        float pitch = headPitch * MathHelper.RADIANS_PER_DEGREE;
        rightArm.roll = leftArm.roll = 0;
        if ((f & (KAME_FIRE | CANNON)) == (KAME_FIRE | CANNON)) { // cannon fired: right arm points two fingers down the line
            rightArm.pitch = -MathHelper.HALF_PI + pitch; rightArm.yaw = -0.1f;
            leftArm.pitch = 0.1f; leftArm.yaw = 0;
        } else if ((f & KAME_FIRE) != 0) {
            rightArm.pitch = leftArm.pitch = -MathHelper.HALF_PI + pitch;
            rightArm.yaw = -0.15f; leftArm.yaw = 0.15f;
        } else if ((f & (KAME_CHARGE | FLASH)) == (KAME_CHARGE | FLASH)) { // Final Flash: arms flung wide to the sides
            float shake = MathHelper.sin(age * 2.5f) * 0.04f;
            rightArm.pitch = leftArm.pitch = -1.45f + shake;
            rightArm.yaw = 1.2f; leftArm.yaw = -1.2f;
        } else if ((f & (KAME_CHARGE | CANNON)) == (KAME_CHARGE | CANNON)) { // fingers to the forehead
            rightArm.pitch = -2.5f + pitch * 0.5f; rightArm.yaw = -0.55f;
        } else if ((f & (KAME_CHARGE | GALICK)) == (KAME_CHARGE | GALICK)) { // both palms thrust forward, one over the other, shaking
            float shake = MathHelper.sin(age * 3f) * 0.04f;
            rightArm.pitch = -1.5f + shake; leftArm.pitch = -1.4f - shake;
            rightArm.yaw = 0.35f; leftArm.yaw = -0.35f;
        } else if ((f & KAME_CHARGE) != 0) {
            float shake = MathHelper.sin(age * 2.5f) * 0.03f;
            rightArm.pitch = -0.6f + shake; rightArm.yaw = -0.45f;
            leftArm.pitch = -0.95f - shake; leftArm.yaw = 1.0f;
        } else if ((f & BOMB_CHARGE) != 0) { // both arms raised to the sky
            rightArm.pitch = leftArm.pitch = -3.0f;
            rightArm.yaw = leftArm.yaw = 0;
            rightArm.roll = -0.25f; leftArm.roll = 0.25f;
        } else if ((f & DISC) != 0) { // one hand raised, holding the disc overhead
            rightArm.pitch = -3.1f; rightArm.yaw = 0; rightArm.roll = -0.1f;
            leftArm.pitch = 0.2f; leftArm.yaw = 0;
        } else if ((f & JUMP_CHARGE) != 0) { // coiled: arms swept down and back, knees bent
            rightArm.pitch = leftArm.pitch = 0.7f;
            rightArm.yaw = leftArm.yaw = 0;
            rightArm.roll = 0.35f; leftArm.roll = -0.35f;
            rightLeg.pitch = -0.45f; leftLeg.pitch = 0.35f;
            leftPants.copyTransform(leftLeg);
            rightPants.copyTransform(rightLeg);
        } else if ((f & LEAP) != 0) { // fist to the sky
            rightArm.pitch = -2.9f; rightArm.yaw = 0;
            leftArm.pitch = 0.5f; leftArm.roll = -0.3f;
            rightLeg.pitch = 0.1f; leftLeg.pitch = 0.6f;
            leftPants.copyTransform(leftLeg);
            rightPants.copyTransform(rightLeg);
        } else if ((f & TP_POSE) != 0) {
            rightArm.pitch = -2.5f + pitch * 0.5f; rightArm.yaw = -0.55f;
        } else if ((f & CHARGE) != 0) {
            rightArm.pitch = leftArm.pitch = 0.15f;
            rightArm.yaw = leftArm.yaw = 0;
            rightArm.roll = 0.55f; leftArm.roll = -0.55f;
        } else { // flying: arms swept back, legs together
            rightArm.pitch = leftArm.pitch = 0.7f;
            rightArm.yaw = leftArm.yaw = 0;
            rightArm.roll = 0.15f; leftArm.roll = -0.15f;
            rightLeg.pitch = leftLeg.pitch = 0.3f;
            rightLeg.yaw = leftLeg.yaw = 0;
            leftPants.copyTransform(leftLeg);
            rightPants.copyTransform(rightLeg);
        }
        leftSleeve.copyTransform(leftArm);
        rightSleeve.copyTransform(rightArm);
    }
}
