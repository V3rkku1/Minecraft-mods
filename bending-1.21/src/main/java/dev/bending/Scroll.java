package dev.bending;

import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroup;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.Rarity;
import net.minecraft.util.TypedActionResult;
import net.minecraft.world.World;

import java.util.List;

/** Bending scrolls (right click to learn an element) and the boss essences they are crafted from. */
public class Scroll extends Item {
    static final String[] KEYS = {"water", "earth", "fire", "air", "avatar"};
    static final Item[] ESSENCE = new Item[4];
    static final Item[] SCROLL = new Item[5];

    final int el;

    Scroll(int el) {
        super(new Settings().maxCount(1).rarity(Rarity.EPIC).fireproof());
        this.el = el;
    }

    static void register() {
        for (int i = 0; i < 4; i++) {
            int e = i;
            ESSENCE[i] = Registry.register(Registries.ITEM, Identifier.of(Bending.ID, KEYS[i] + "_essence"), new Item(new Settings().rarity(Rarity.EPIC).fireproof()) {
                @Override public boolean hasGlint(ItemStack s) { return true; }
                @Override public void appendTooltip(ItemStack s, Item.TooltipContext c, List<Text> tip, TooltipType t) {
                    tip.add(Text.literal("Dropped by the " + Boss.TYPES[e].getName().getString() + ". Craft it into a scroll.").formatted(Formatting.GRAY));
                }
            });
        }
        for (int i = 0; i < 5; i++) SCROLL[i] = Registry.register(Registries.ITEM, Identifier.of(Bending.ID, KEYS[i] + "_scroll"), new Scroll(i));

        // Shared "My Mods" creative tab: whichever of these mods loads first creates it, the others add to it.
        RegistryKey<ItemGroup> tab = RegistryKey.of(RegistryKeys.ITEM_GROUP, Identifier.of("mymods", "items"));
        if (!Registries.ITEM_GROUP.containsId(tab.getValue()))
            Registry.register(Registries.ITEM_GROUP, tab, FabricItemGroup.builder().displayName(Text.translatable("itemGroup.mymods.items")).icon(() -> new ItemStack(SCROLL[4])).build());
        ItemGroupEvents.modifyEntriesEvent(tab).register(g -> {
            for (Item it : ESSENCE) g.add(it);
            for (Item it : SCROLL) g.add(it);
            for (String id : Boss.IDS) g.add(Registries.ITEM.get(Identifier.of(Bending.ID, id + "_spawn_egg")));
        });
    }

    @Override public boolean hasGlint(ItemStack s) { return true; }

    @Override
    public void appendTooltip(ItemStack s, Item.TooltipContext c, List<Text> tip, TooltipType t) {
        tip.add(Text.literal(el == Bending.AVATAR ? "Right click to become the Avatar and bend all four elements." :
                "Right click to learn " + Bending.ELEMENTS[el] + "bending.").formatted(Formatting.GRAY));
        tip.add(Text.literal("Replaces the element you know now.").formatted(Formatting.DARK_GRAY));
    }

    @Override
    public TypedActionResult<ItemStack> use(World w, PlayerEntity user, Hand hand) {
        ItemStack s = user.getStackInHand(hand);
        if (!(user instanceof ServerPlayerEntity p)) return TypedActionResult.success(s);
        if (Bending.chosen(p) == el) { Bending.say(p, "You already know this."); return TypedActionResult.fail(s); }
        Bending.learn(p, el);
        if (!p.isCreative()) s.decrement(1);
        return TypedActionResult.success(s);
    }
}
