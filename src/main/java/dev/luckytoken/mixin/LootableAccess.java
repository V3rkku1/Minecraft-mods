package dev.luckytoken.mixin;

import net.minecraft.block.entity.LootableContainerBlockEntity;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LootableContainerBlockEntity.class)
public interface LootableAccess {
    /** Non-null until the chest is first opened and its loot is rolled. */
    @Accessor("lootTableId") Identifier luckytoken$lootTable();
}
