package dev.chestrandomizer.mixin;

import dev.chestrandomizer.ChestRandomizer;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import java.util.function.Consumer;

// Loot-table drops only; armor/held items a mob picked up still drop as themselves.
@Mixin(LivingEntity.class)
public class MobDropMixin {
    @ModifyArg(method = "dropLoot", index = 2, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/loot/LootTable;generateLoot(Lnet/minecraft/loot/context/LootContextParameterSet;JLjava/util/function/Consumer;)V"))
    private Consumer<ItemStack> chestrandomizer$randomize(Consumer<ItemStack> drop) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (!ChestRandomizer.lootOn(self.getWorld())) return drop;
        return s -> drop.accept(ChestRandomizer.randomize(s, self.getRandom()));
    }
}
