package dev.weedfarm;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.loot.v2.LootTableEvents;
import net.fabricmc.fabric.api.object.builder.v1.trade.TradeOfferHelper;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.CropBlock;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffectCategory;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.*;
import net.minecraft.loot.LootPool;
import net.minecraft.loot.condition.RandomChanceLootCondition;
import net.minecraft.loot.entry.ItemEntry;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.UseAction;
import net.minecraft.village.TradeOffer;
import net.minecraft.village.VillagerProfession;
import net.minecraft.world.World;

public class WeedFarm implements ModInitializer {
    static final String ID = "weedfarm";

    public static final Block CROP = Registry.register(Registries.BLOCK, new Identifier(ID, "weed_crop"),
            new CropBlock(AbstractBlock.Settings.copy(Blocks.WHEAT)) {
                @Override protected ItemConvertible getSeedsItem() { return SEEDS; }
            });
    static final Item SEEDS = item("weed_seeds", new AliasedBlockItem(CROP, new Item.Settings()));
    static final Item BUD = item("weed_bud", new Item(new Item.Settings()));
    static final Item JOINT = item("joint", new Joint());
    /** Being high: the client turns this into the trippy visuals (WeedFarmClient). Each joint stacks one level, up to III. */
    public static final StatusEffect HIGH = Registry.register(Registries.STATUS_EFFECT, new Identifier(ID, "high"),
            new StatusEffect(StatusEffectCategory.NEUTRAL, 0x5FBF3F) { });

    static Item item(String id, Item item) { return Registry.register(Registries.ITEM, new Identifier(ID, id), item); }

    @Override
    public void onInitialize() {
        // Shared "My Mods" creative tab: whichever of these mods loads first creates it, the others add to it.
        RegistryKey<ItemGroup> tab = RegistryKey.of(RegistryKeys.ITEM_GROUP, new Identifier("mymods", "items"));
        if (!Registries.ITEM_GROUP.containsId(tab.getValue()))
            Registry.register(Registries.ITEM_GROUP, tab, FabricItemGroup.builder().displayName(Text.translatable("itemGroup.mymods.items")).icon(() -> new ItemStack(BUD)).build());
        ItemGroupEvents.modifyEntriesEvent(tab).register(e -> { e.add(SEEDS); e.add(BUD); e.add(JOINT); });

        // Seeds: 1 in 20 from breaking grass, or buy from the wandering trader.
        LootTableEvents.MODIFY.register((res, loot, id, table, source) -> {
            if (source.isBuiltin() && (id.equals(Blocks.GRASS.getLootTableId()) || id.equals(Blocks.TALL_GRASS.getLootTableId())))
                table.pool(LootPool.builder().conditionally(RandomChanceLootCondition.builder(0.05f)).with(ItemEntry.builder(SEEDS)));
        });
        // Selling: farmers and wandering traders buy buds and joints for emeralds. Money mod's pawn shop also buys them.
        TradeOfferHelper.registerVillagerOffers(VillagerProfession.FARMER, 2, f -> {
            f.add((e, r) -> new TradeOffer(new ItemStack(BUD, 8), new ItemStack(Items.EMERALD), 16, 10, 0.05f));
            f.add((e, r) -> new TradeOffer(new ItemStack(JOINT, 3), new ItemStack(Items.EMERALD), 16, 10, 0.05f));
        });
        TradeOfferHelper.registerWanderingTraderOffers(1, f -> {
            f.add((e, r) -> new TradeOffer(new ItemStack(Items.EMERALD, 2), new ItemStack(SEEDS, 3), 8, 1, 0.05f));
            f.add((e, r) -> new TradeOffer(new ItemStack(BUD, 4), new ItemStack(Items.EMERALD), 12, 1, 0.05f));
        });
    }

    /** Hold right click to smoke. */
    static class Joint extends Item {
        Joint() { super(new Item.Settings().maxCount(16)); }

        @Override public UseAction getUseAction(ItemStack s) { return UseAction.TOOT_HORN; }
        @Override public int getMaxUseTime(ItemStack s) { return 40; }

        @Override
        public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
            user.setCurrentHand(hand);
            return TypedActionResult.consume(user.getStackInHand(hand));
        }

        @Override
        public ItemStack finishUsing(ItemStack stack, World world, LivingEntity user) {
            if (world instanceof ServerWorld sw) {
                StatusEffectInstance had = user.getStatusEffect(HIGH);
                int level = had == null ? 0 : Math.min(2, had.getAmplifier() + 1);
                user.addStatusEffect(new StatusEffectInstance(HIGH, 1200 + (had == null ? 0 : had.getDuration()), level));
                user.addStatusEffect(new StatusEffectInstance(StatusEffects.NAUSEA, 200));
                user.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 600));
                user.addStatusEffect(new StatusEffectInstance(StatusEffects.HUNGER, 600)); // munchies
                user.addStatusEffect(new StatusEffectInstance(StatusEffects.REGENERATION, 200));
                user.addStatusEffect(new StatusEffectInstance(StatusEffects.LUCK, 1200));
                sw.spawnParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, user.getX(), user.getEyeY(), user.getZ(), 6, 0.2, 0.1, 0.2, 0.01);
                world.playSound(null, user.getBlockPos(), SoundEvents.BLOCK_FIRE_EXTINGUISH, SoundCategory.PLAYERS, 0.4f, 1.6f);
            }
            if (!(user instanceof PlayerEntity p && p.getAbilities().creativeMode)) stack.decrement(1);
            return stack;
        }
    }
}
