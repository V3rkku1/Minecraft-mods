package dev.chestrandomizer.mixin;

import dev.chestrandomizer.ChestRandomizer;
import net.minecraft.block.entity.BrushableBlockEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Suspicious sand/gravel (trail ruins, desert temples, ocean ruins...) roll their single item here.
@Mixin(BrushableBlockEntity.class)
public class BrushableMixin {
    @Shadow private ItemStack item;

    @Inject(method = "generateItem", at = @At(value = "INVOKE", target = "Lnet/minecraft/block/entity/BrushableBlockEntity;markDirty()V"))
    private void chestrandomizer$randomize(PlayerEntity player, CallbackInfo ci) {
        if (ChestRandomizer.lootOn(player.getWorld())) item = ChestRandomizer.randomize(item, player.getRandom());
    }
}
