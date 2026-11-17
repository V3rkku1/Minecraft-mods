package dev.energywave;

import net.fabricmc.api.ModInitializer;
import net.minecraft.text.Text;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.RegistryKey;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemGroup;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;
import net.minecraft.util.Rarity;

public class EnergyWave implements ModInitializer {
    public static final Item WAVE_ORB = new WaveOrbItem(new Item.Settings().maxCount(1).rarity(Rarity.EPIC));
    public static final SoundEvent CHARGE = sound("charge"), FIRE = sound("fire"), BEAM = sound("beam"), BLAST = sound("blast");

    @Override
    public void onInitialize() {
        Registry.register(Registries.ITEM, new Identifier("energywave", "wave_orb"), WAVE_ORB);
        for (SoundEvent s : new SoundEvent[]{CHARGE, FIRE, BEAM, BLAST}) Registry.register(Registries.SOUND_EVENT, s.getId(), s);
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.COMBAT).register(e -> e.add(WAVE_ORB));
        // Shared "My Mods" creative tab: whichever of these mods loads first creates it, the others add to it.
        RegistryKey<ItemGroup> tab = RegistryKey.of(RegistryKeys.ITEM_GROUP, new Identifier("mymods", "items"));
        if (!Registries.ITEM_GROUP.containsId(tab.getValue()))
            Registry.register(Registries.ITEM_GROUP, tab, FabricItemGroup.builder().displayName(Text.translatable("itemGroup.mymods.items")).icon(() -> new ItemStack(WAVE_ORB)).build());
        ItemGroupEvents.modifyEntriesEvent(tab).register(e -> { e.add(WAVE_ORB); });

    }

    private static SoundEvent sound(String name) { return SoundEvent.of(new Identifier("energywave", name)); }
}
