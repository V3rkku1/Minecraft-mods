package dev.originextension;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.block.Block;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffectCategory;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.passive.AllayEntity;
import net.minecraft.entity.passive.CatEntity;
import net.minecraft.entity.passive.TameableEntity;
import net.minecraft.entity.passive.WolfEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.*;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.scoreboard.ScoreboardCriterion;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.TypedActionResult;
import net.minecraft.world.World;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class OriginExtension implements ModInitializer {
    public static final String MOD = "originextension";
    static final String DOG_TAG = MOD + "_guide_dog";

    // HoneyBottleItem already does the drink animation and gives the bottle back.
    public static final Item BEER = item("beer", new HoneyBottleItem(new Item.Settings().maxCount(16).recipeRemainder(Items.GLASS_BOTTLE)
            .food(new FoodComponent.Builder().hunger(1).saturationModifier(0.1f).alwaysEdible()
                    .statusEffect(new StatusEffectInstance(StatusEffects.NAUSEA, 200), 1f).build())));
    public static final Item SPOON_SNACK = item("spoon_snack", new Item(new Item.Settings()
            .food(new FoodComponent.Builder().hunger(2).saturationModifier(0.3f).alwaysEdible().snack().build())));
    public static final Item HEADPHONES = item("headphones", new Headphones());
    public static final Item CANE = item("cane", new Cane());
    // Prosthetic arm tiers: kept in hotbar slot 1 (the prosthetic slot). Index = tier amplifier.
    public static final Item[] ARMS = {
            item("iron_prosthetic_arm", new Item(new Item.Settings().maxCount(1))),
            item("diamond_prosthetic_arm", new Item(new Item.Settings().maxCount(1))),
            item("netherite_prosthetic_arm", new Item(new Item.Settings().maxCount(1).fireproof()))};

    // Hidden marker effects: Origins powers apply them, Java features check them.
    // Avoids a compile dependency on the Origins API.
    public static final StatusEffect BLIND = marker("blind"), DEAF = marker("deaf"), WHEELCHAIR = marker("wheelchair"),
            PROSTHETIC = marker("prosthetic_arm"), AUTISTIC = marker("autistic"), CHRONIC = marker("chronic_illness"),
            NONVERBAL = marker("nonverbal"), GUIDE_DOG = marker("guide_dog"), ARM_TIER = marker("arm_tier");
    static final String BORN_TAG = MOD + "_born_";
    static final long PACK_LEADER_TICKS = 24000L * 10;

    static final Map<UUID, Long> dogDiedAt = new HashMap<>();
    static final Map<UUID, Block> focusBlock = new HashMap<>();
    static final Map<UUID, Integer> focusStreak = new HashMap<>();

    static Item item(String id, Item item) { return Registry.register(Registries.ITEM, new Identifier(MOD, id), item); }

    static StatusEffect marker(String id) {
        return Registry.register(Registries.STATUS_EFFECT, new Identifier(MOD, id), new StatusEffect(StatusEffectCategory.NEUTRAL, 0x888888) {});
    }

    @Override
    public void onInitialize() {
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.FOOD_AND_DRINK).register(e -> { e.add(BEER); e.add(SPOON_SNACK); });
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.TOOLS).register(e -> { e.add(HEADPHONES); e.add(CANE); for (Item a : ARMS) e.add(a); });

        // Counter for the "Adapted" advancement; origin abilities add to it with /scoreboard.
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            var sb = server.getScoreboard();
            if (sb.getNullableObjective("oe_adapted") == null)
                sb.addObjective("oe_adapted", ScoreboardCriterion.DUMMY, Text.literal("Abilities used"), ScoreboardCriterion.RenderType.INTEGER);
        });

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTicks() % 20 != 0) return;
            for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
                if (p.hasStatusEffect(PROSTHETIC)) {
                    if (!p.getOffHandStack().isEmpty()) {
                        p.dropItem(p.getOffHandStack().copy(), false, true);
                        p.setStackInHand(Hand.OFF_HAND, ItemStack.EMPTY);
                    }
                    ItemStack slot = p.getInventory().getStack(0);
                    for (int t = ARMS.length - 1; t >= 0; t--)
                        if (slot.isOf(ARMS[t])) { p.addStatusEffect(new StatusEffectInstance(ARM_TIER, 40, t, false, false, false)); break; }
                }
                if (p.hasStatusEffect(AUTISTIC) && !p.getEquippedStack(EquipmentSlot.HEAD).isOf(HEADPHONES)
                        && p.getWorld().getEntitiesByClass(MobEntity.class, p.getBoundingBox().expand(8), e -> true).size() > 8) {
                    p.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 60, 0, false, false));
                    p.addStatusEffect(new StatusEffectInstance(StatusEffects.NAUSEA, 120, 0, false, false));
                }
                if (p.hasStatusEffect(NONVERBAL))
                    for (AllayEntity a : p.getWorld().getEntitiesByClass(AllayEntity.class, p.getBoundingBox().expand(16), a -> a.getBrain().getOptionalMemory(MemoryModuleType.LIKED_PLAYER).isEmpty()))
                        a.getBrain().remember(MemoryModuleType.LIKED_PLAYER, p.getUuid());
                if (p.hasStatusEffect(GUIDE_DOG)) guideDog(p, server.getTicks());
            }
        });

        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof WolfEntity w && w.getCommandTags().contains(DOG_TAG) && w.getOwnerUuid() != null)
                dogDiedAt.put(w.getOwnerUuid(), w.getWorld().getTime());
        });

        PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, be) -> {
            if (!player.hasStatusEffect(AUTISTIC)) return;
            UUID id = player.getUuid();
            int streak = focusBlock.get(id) == state.getBlock() ? focusStreak.getOrDefault(id, 0) + 1 : 1;
            focusBlock.put(id, state.getBlock());
            focusStreak.put(id, streak);
            player.addStatusEffect(new StatusEffectInstance(StatusEffects.HASTE, 100, Math.min(streak / 5, 2), false, false, true));
        });

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            focusBlock.remove(handler.player.getUuid());
            focusStreak.remove(handler.player.getUuid());
        });

        UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
            if (world.isClient || hand != Hand.MAIN_HAND || !player.hasStatusEffect(NONVERBAL)) return ActionResult.PASS;
            if ((entity instanceof WolfEntity || entity instanceof CatEntity) && entity instanceof TameableEntity t && !t.isTamed()) {
                t.setOwner(player);
                world.sendEntityStatus(t, (byte) 7); // heart particles
                return ActionResult.SUCCESS;
            }
            return ActionResult.PASS;
        });
    }

    static void guideDog(ServerPlayerEntity p, int ticks) {
        ServerWorld w = p.getServerWorld();
        // shortcut: only finds the dog within 128 blocks, so a dog left far away gets a replacement.
        var dogs = w.getEntitiesByClass(WolfEntity.class, p.getBoundingBox().expand(128),
                d -> d.isAlive() && p.getUuid().equals(d.getOwnerUuid()) && d.getCommandTags().contains(DOG_TAG));
        if (dogs.isEmpty()) {
            p.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 40, 0, false, false));
            Long died = dogDiedAt.get(p.getUuid());
            // p.age < 200: wait for the old dog's chunk to load after login before spawning a new one.
            if (p.age < 200 || (died != null && w.getTime() - died < 2400)) return;
            WolfEntity d = EntityType.WOLF.create(w);
            if (d == null) return;
            d.refreshPositionAndAngles(p.getX(), p.getY(), p.getZ(), p.getYaw(), 0);
            d.setOwner(p); // resets max health to 20, so set stats after
            d.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH).setBaseValue(40);
            d.getAttributeInstance(EntityAttributes.GENERIC_ATTACK_DAMAGE).setBaseValue(6);
            d.setHealth(40);
            d.setCustomName(Text.literal("Guide Dog"));
            d.addCommandTag(DOG_TAG);
            d.addCommandTag(BORN_TAG + w.getTime());
            w.spawnEntity(d);
            dogDiedAt.remove(p.getUuid());
            return;
        }
        WolfEntity d = dogs.get(0);
        long born = d.getCommandTags().stream().filter(t -> t.startsWith(BORN_TAG) && t.substring(BORN_TAG.length()).matches("\\d+"))
                .mapToLong(t -> Long.parseLong(t.substring(BORN_TAG.length()))).findFirst().orElse(-1);
        if (born < 0) d.addCommandTag(BORN_TAG + w.getTime());
        else if (w.getTime() - born >= PACK_LEADER_TICKS) grant(p, "pack_leader");
        boolean danger = !w.getEntitiesByClass(HostileEntity.class, d.getBoundingBox().expand(16), e -> true).isEmpty();
        d.setGlowing(danger);
        if (danger && ticks % 60 == 0) w.playSound(null, d.getBlockPos(), SoundEvents.ENTITY_WOLF_GROWL, SoundCategory.NEUTRAL, 1, 1);
    }

    static void grant(ServerPlayerEntity p, String id) {
        var adv = p.server.getAdvancementLoader().get(new Identifier(MOD, id));
        if (adv != null && !p.getAdvancementTracker().getProgress(adv).isDone()) p.getAdvancementTracker().grantCriterion(adv, "done");
    }

    static class Headphones extends Item implements Equipment {
        Headphones() { super(new Item.Settings().maxCount(1)); }
        @Override public EquipmentSlot getSlotType() { return EquipmentSlot.HEAD; }
        @Override public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) { return equipAndSwap(this, world, user, hand); }
    }

    static class Cane extends Item {
        Cane() { super(new Item.Settings().maxCount(1)); }
        @Override public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
            if (!world.isClient) {
                for (var e : world.getEntitiesByClass(net.minecraft.entity.LivingEntity.class, user.getBoundingBox().expand(16), e -> e != user))
                    e.addStatusEffect(new StatusEffectInstance(StatusEffects.GLOWING, 100, 0, false, false));
                world.playSound(null, user.getBlockPos(), SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), SoundCategory.PLAYERS, 1, 1.8f);
            }
            user.getItemCooldownManager().set(this, 40);
            return TypedActionResult.success(user.getStackInHand(hand), world.isClient);
        }
    }
}
