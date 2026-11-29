package dev.grapplegear;

import net.fabricmc.api.ModInitializer;
import net.minecraft.text.Text;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.RegistryKey;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.*;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.recipe.Ingredient;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.TypedActionResult;
import net.minecraft.world.World;
import net.minecraft.util.math.Vec3d;

import java.util.*;

public class GrappleGear implements ModInitializer {
    /** C2S: my attached hooks. S2C: (player uuid) + their hooks, so everyone sees the wires. */
    public static final Identifier HOOKS = new Identifier("grapplegear", "hooks");
    private static final UUID DUAL_SWORDS = UUID.fromString("5b0d7c0e-3f4c-4b8e-9a77-2f6f1d2c9e11"), MOMENTUM = UUID.fromString("0e7b3c51-8a2d-4f6e-b1c9-6d4a2f8e5b17");
    private static final Map<UUID, Vec3d> lastPos = new HashMap<>();
    public static final SoundEvent FIRE = sound("fire"), CLANK = sound("clank"), REEL = sound("reel"), GAS = sound("gas"), WIND = sound("wind");
    private static final Map<UUID, Vec3d[]> hooked = new HashMap<>();

    private static final ArmorMaterial RIG = new ArmorMaterial() {
        public int getDurability(ArmorItem.Type t) { return 240; }
        public int getProtection(ArmorItem.Type t) { return 6; } // as good as an iron chestplate, so wearing it costs nothing
        public int getEnchantability() { return 9; }
        public SoundEvent getEquipSound() { return SoundEvents.ITEM_ARMOR_EQUIP_IRON; }
        public Ingredient getRepairIngredient() { return Ingredient.ofItems(Items.IRON_INGOT); }
        public String getName() { return "grapplegear_rig"; } // texture: assets/minecraft/textures/models/armor/grapplegear_rig_layer_1.png
        public float getToughness() { return 0; }
        public float getKnockbackResistance() { return 0; }
    };
    public static final Item GEAR = new ArmorItem(RIG, ArmorItem.Type.CHESTPLATE, new Item.Settings());
    /** Set by the client: fills the client-side gas tank. */
    public static Runnable refillGas = () -> {};
    public static final Item GAS_CANISTER = new Item(new Item.Settings().maxCount(16)) {
        @Override
        public TypedActionResult<ItemStack> use(World world, PlayerEntity p, Hand hand) {
            ItemStack s = p.getStackInHand(hand);
            if (!wearing(p)) return TypedActionResult.pass(s);
            if (world.isClient) refillGas.run();
            else world.playSound(null, p.getBlockPos(), GAS, SoundCategory.PLAYERS, 1f, 1.5f);
            if (!p.getAbilities().creativeMode) s.decrement(1);
            p.getItemCooldownManager().set(this, 10);
            return TypedActionResult.success(s, world.isClient);
        }
    };
    private static final ToolMaterial BLADE_STEEL = new ToolMaterial() {
        public int getDurability() { return 180; } // thin blades wear out fast; carry spares
        public float getMiningSpeedMultiplier() { return 1; }
        public float getAttackDamage() { return 2; }
        public int getMiningLevel() { return 0; }
        public int getEnchantability() { return 14; }
        public Ingredient getRepairIngredient() { return Ingredient.ofItems(Items.IRON_INGOT); }
    };
    public static final Item BLADE = new SwordItem(BLADE_STEEL, 3, -2.0f, new Item.Settings()); // iron-sword damage, faster swing

    @Override
    public void onInitialize() {
        Registry.register(Registries.ITEM, new Identifier("grapplegear", "grapple_gear"), GEAR);
        for (SoundEvent s : new SoundEvent[]{FIRE, CLANK, REEL, GAS, WIND}) Registry.register(Registries.SOUND_EVENT, s.getId(), s);
        Registry.register(Registries.ITEM, new Identifier("grapplegear", "gas_canister"), GAS_CANISTER);
        Registry.register(Registries.ITEM, new Identifier("grapplegear", "blade"), BLADE);
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.COMBAT).register(e -> { e.add(GEAR); e.add(GAS_CANISTER); e.add(BLADE); });
        // Shared "My Mods" creative tab: whichever of these mods loads first creates it, the others add to it.
        RegistryKey<ItemGroup> tab = RegistryKey.of(RegistryKeys.ITEM_GROUP, new Identifier("mymods", "items"));
        if (!Registries.ITEM_GROUP.containsId(tab.getValue()))
            Registry.register(Registries.ITEM_GROUP, tab, FabricItemGroup.builder().displayName(Text.translatable("itemGroup.mymods.items")).icon(() -> new ItemStack(GEAR)).build());
        ItemGroupEvents.modifyEntriesEvent(tab).register(e -> { e.add(GEAR); e.add(GAS_CANISTER); e.add(BLADE); });


        ServerPlayNetworking.registerGlobalReceiver(HOOKS, (server, player, handler, buf, sender) -> {
            Vec3d[] hooks = readHooks(buf);
            server.execute(() -> setHooks(player, hooks));
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> { hooked.remove(handler.player.getUuid()); lastPos.remove(handler.player.getUuid()); });
        ServerTickEvents.END_SERVER_TICK.register(server -> server.getPlayerManager().getPlayerList().forEach(GrappleGear::tickPlayer));

        // Off-hand sword swings and wears down alongside the main one.
        AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
            ItemStack off = player.getOffHandStack();
            if (off.getItem() instanceof SwordItem) {
                if (world.isClient) player.swingHand(Hand.OFF_HAND);
                else off.damage(1, player, p -> p.sendEquipmentBreakStatus(EquipmentSlot.OFFHAND));
            }
            return ActionResult.PASS;
        });
    }

    private static SoundEvent sound(String name) { return SoundEvent.of(new Identifier("grapplegear", name)); }

    public static boolean wearing(PlayerEntity p) { return p.getEquippedStack(EquipmentSlot.CHEST).isOf(GEAR); }

    /** Trust boundary: the client only says where its hooks are; reject what the gear couldn't reach. */
    private static void setHooks(ServerPlayerEntity player, Vec3d[] hooks) {
        Vec3d[] old = hooked.getOrDefault(player.getUuid(), new Vec3d[2]);
        for (int i = 0; i < 2; i++) {
            Vec3d h = hooks[i];
            if (h != null && (!wearing(player) || !Double.isFinite(h.lengthSquared()) || h.distanceTo(player.getEyePos()) > Rope.RANGE + 8)) hooks[i] = null;
            if (hooks[i] != null && !hooks[i].equals(old[i]))
                player.getServerWorld().playSound(null, h.x, h.y, h.z, CLANK, SoundCategory.PLAYERS, 1f, 1f);
        }
        hooked.put(player.getUuid(), hooks);
        for (ServerPlayerEntity other : player.getServerWorld().getPlayers()) {
            if (other == player) continue;
            PacketByteBuf buf = PacketByteBufs.create();
            buf.writeUuid(player.getUuid());
            writeHooks(buf, hooks);
            ServerPlayNetworking.send(other, HOOKS, buf);
        }
    }

    private static void tickPlayer(ServerPlayerEntity p) {
        Vec3d[] h = hooked.get(p.getUuid());
        if (h != null && (h[0] != null || h[1] != null)) p.fallDistance = 0; // fall damage counts only from where you let go

        // A sword in the off hand adds half its damage to every hit; a blade in the main hand hits harder the faster you move.
        Vec3d last = lastPos.put(p.getUuid(), p.getPos());
        double speed = last == null || last.squaredDistanceTo(p.getPos()) > 100 ? 0 : last.distanceTo(p.getPos()); // teleports don't count
        bonus(p, DUAL_SWORDS, "Dual swords", p.getOffHandStack().getItem() instanceof SwordItem s ? s.getAttackDamage() * 0.5 : 0);
        bonus(p, MOMENTUM, "Blade momentum", p.getMainHandStack().isOf(BLADE) ? Rope.momentum(speed) : 0);
    }

    private static void bonus(ServerPlayerEntity p, UUID id, String name, double want) {
        EntityAttributeInstance dmg = p.getAttributeInstance(EntityAttributes.GENERIC_ATTACK_DAMAGE);
        EntityAttributeModifier cur = dmg.getModifier(id);
        if (cur != null && cur.getValue() == want) return;
        if (cur != null) dmg.removeModifier(id);
        if (want > 0) dmg.addTemporaryModifier(new EntityAttributeModifier(id, name, want, EntityAttributeModifier.Operation.ADDITION));
    }

    public static void writeHooks(PacketByteBuf buf, Vec3d[] hooks) {
        for (Vec3d h : hooks) {
            buf.writeBoolean(h != null);
            if (h != null) { buf.writeDouble(h.x); buf.writeDouble(h.y); buf.writeDouble(h.z); }
        }
    }

    public static Vec3d[] readHooks(PacketByteBuf buf) {
        Vec3d[] hooks = new Vec3d[2];
        for (int i = 0; i < 2; i++) if (buf.readBoolean()) hooks[i] = new Vec3d(buf.readDouble(), buf.readDouble(), buf.readDouble());
        return hooks;
    }
}
