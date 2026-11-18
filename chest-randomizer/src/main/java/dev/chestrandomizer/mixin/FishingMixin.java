package dev.chestrandomizer.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.chestrandomizer.ChestRandomizer;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.entity.projectile.FishingBobberEntity;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(FishingBobberEntity.class)
public class FishingMixin {
    @ModifyExpressionValue(method = "use", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/loot/LootTable;generateLoot(Lnet/minecraft/loot/context/LootContextParameterSet;)Lit/unimi/dsi/fastutil/objects/ObjectArrayList;"))
    private ObjectArrayList<ItemStack> chestrandomizer$randomize(ObjectArrayList<ItemStack> loot) {
        FishingBobberEntity self = (FishingBobberEntity) (Object) this;
        if (ChestRandomizer.lootOn(self.getWorld())) loot.replaceAll(s -> ChestRandomizer.randomize(s, self.getWorld().getRandom()));
        return loot;
    }
}
