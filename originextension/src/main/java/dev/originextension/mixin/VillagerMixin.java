package dev.originextension.mixin;

import dev.originextension.OriginExtension;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.village.TradeOffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(VillagerEntity.class)
public abstract class VillagerMixin {
    // Deaf lip reader: trades 10% cheaper (at least 1 emerald).
    @Inject(method = "prepareOffersFor", at = @At("TAIL"))
    private void oe$lipReader(PlayerEntity player, CallbackInfo ci) {
        if (!player.hasStatusEffect(OriginExtension.DEAF)) return;
        for (TradeOffer o : ((VillagerEntity) (Object) this).getOffers())
            o.increaseSpecialPrice(-Math.max(1, o.getOriginalFirstBuyItem().getCount() / 10));
    }
}
