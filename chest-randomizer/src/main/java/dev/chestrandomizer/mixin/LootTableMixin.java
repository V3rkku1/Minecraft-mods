package dev.chestrandomizer.mixin;

import dev.chestrandomizer.ChestRandomizer;
import net.minecraft.inventory.Inventory;
import net.minecraft.loot.LootTable;
import net.minecraft.loot.context.LootContextParameterSet;
import net.minecraft.util.math.random.Random;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Every structure loot container (chests, barrels, chest minecarts, dispensers, shulkers...) fills itself through
// supplyInventory, once, when first opened or broken. Randomizing here touches only that freshly rolled loot.
@Mixin(LootTable.class)
public class LootTableMixin {
    @Inject(method = "supplyInventory", at = @At("TAIL"))
    private void chestrandomizer$randomize(Inventory inv, LootContextParameterSet params, long seed, CallbackInfo ci) {
        if (!ChestRandomizer.lootOn(params.getWorld())) return;
        Random random = seed == 0L ? params.getWorld().random : Random.create(seed + 1);
        for (int i = 0; i < inv.size(); i++) inv.setStack(i, ChestRandomizer.randomize(inv.getStack(i), random));
    }
}
