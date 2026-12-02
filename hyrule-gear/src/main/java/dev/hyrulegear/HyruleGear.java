package dev.hyrulegear;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.item.*;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.Rarity;

public class HyruleGear implements ModInitializer {
    public static final Item MASTER_SWORD = new MasterSwordItem(new Item.Settings().fireproof().rarity(Rarity.EPIC));
    // No durability: vanilla only damages Items.SHIELD when blocking, so this shield never breaks.
    public static final Item HYLIAN_SHIELD = new ShieldItem(new Item.Settings().maxCount(1).rarity(Rarity.RARE));
    public static final Item OCARINA = new OcarinaItem(new Item.Settings().maxCount(1).rarity(Rarity.RARE));

    @Override
    public void onInitialize() {
        Registry.register(Registries.ITEM, new Identifier("hyrulegear", "master_sword"), MASTER_SWORD);
        Registry.register(Registries.ITEM, new Identifier("hyrulegear", "hylian_shield"), HYLIAN_SHIELD);
        Registry.register(Registries.ITEM, new Identifier("hyrulegear", "ocarina"), OCARINA);
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.COMBAT).register(e -> { e.add(MASTER_SWORD); e.add(HYLIAN_SHIELD); });
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.TOOLS).register(e -> e.add(OCARINA));
        // Shared "My Mods" creative tab: whichever of these mods loads first creates it, the others add to it.
        RegistryKey<ItemGroup> tab = RegistryKey.of(RegistryKeys.ITEM_GROUP, new Identifier("mymods", "items"));
        if (!Registries.ITEM_GROUP.containsId(tab.getValue()))
            Registry.register(Registries.ITEM_GROUP, tab, FabricItemGroup.builder().displayName(Text.translatable("itemGroup.mymods.items")).icon(() -> new ItemStack(MASTER_SWORD)).build());
        ItemGroupEvents.modifyEntriesEvent(tab).register(e -> { e.add(MASTER_SWORD); e.add(HYLIAN_SHIELD); e.add(OCARINA); });
    }
}
