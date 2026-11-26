package dev.originextension;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.FoodComponent;
import net.minecraft.item.HoneyBottleItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;

public class OriginExtension implements ModInitializer {
    // HoneyBottleItem already does the drink animation and gives the bottle back.
    public static final Item BEER = Registry.register(Registries.ITEM, new Identifier("originextension", "beer"),
            new HoneyBottleItem(new Item.Settings().maxCount(16).recipeRemainder(Items.GLASS_BOTTLE)
                    .food(new FoodComponent.Builder().hunger(1).saturationModifier(0.1f).alwaysEdible()
                            .statusEffect(new StatusEffectInstance(StatusEffects.NAUSEA, 200), 1f).build())));

    @Override
    public void onInitialize() {
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.FOOD_AND_DRINK).register(e -> e.add(BEER));
    }
}
