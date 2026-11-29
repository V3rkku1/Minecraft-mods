package dev.firearms;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.tag.convention.v1.ConventionalBlockTags;
import net.minecraft.block.BlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.item.*;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.recipe.Ingredient;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.RaycastContext;
import org.joml.Vector3f;

import java.util.*;

public class Firearms implements ModInitializer {
    public static final Identifier FIRE = id("fire"), RELOAD = id("reload");
    public static final SoundEvent PISTOL_SHOT = sound("pistol_shot"), RIFLE_SHOT = sound("rifle_shot"), DRY_FIRE = sound("dry_fire"),
            PISTOL_RELOAD = sound("pistol_reload"), RIFLE_RELOAD = sound("rifle_reload"), KNIFE_FLIP = sound("knife_flip"), KNIFE_INSPECT = sound("knife_inspect");

    // .50 semi-auto: 7 rounds, hits like a truck. AK: 30 rounds at 600 rpm.
    public static final GunItem HEAVY_PISTOL = new GunItem(new GunItem.Spec(7, 16, 5, false, 44, 20, 80, 0.025f, 0.002f, 4.5f, 0.9f, PISTOL_SHOT, PISTOL_RELOAD));
    public static final GunItem AK_RIFLE = new GunItem(new GunItem.Spec(30, 8, 2, true, 50, 30, 120, 0.035f, 0.004f, 1.1f, 0.75f, RIFLE_SHOT, RIFLE_RELOAD));
    public static final Item KNIFE = new SwordItem(new ToolMaterial() {
        public int getDurability() { return 800; }
        public float getMiningSpeedMultiplier() { return 1; }
        public float getAttackDamage() { return 3; }
        public int getMiningLevel() { return 0; }
        public int getEnchantability() { return 14; }
        public Ingredient getRepairIngredient() { return Ingredient.ofItems(Items.IRON_INGOT); }
    }, 4, -1.8f, new Item.Settings()); // 8 damage, quick stabs

    private static final Map<UUID, Long> lastShot = new HashMap<>();
    private static final DustParticleEffect BLOOD = new DustParticleEffect(new Vector3f(0.45f, 0.02f, 0.02f), 0.8f);

    static Identifier id(String path) { return new Identifier("firearms", path); }
    private static SoundEvent sound(String name) { return SoundEvent.of(id(name)); }

    @Override
    public void onInitialize() {
        Registry.register(Registries.ITEM, id("heavy_pistol"), HEAVY_PISTOL);
        Registry.register(Registries.ITEM, id("ak_rifle"), AK_RIFLE);
        Registry.register(Registries.ITEM, id("butterfly_knife"), KNIFE);
        for (SoundEvent s : new SoundEvent[]{PISTOL_SHOT, RIFLE_SHOT, DRY_FIRE, PISTOL_RELOAD, RIFLE_RELOAD, KNIFE_FLIP, KNIFE_INSPECT})
            Registry.register(Registries.SOUND_EVENT, s.getId(), s);
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.COMBAT).register(e -> { e.add(HEAVY_PISTOL); e.add(AK_RIFLE); e.add(KNIFE); });
        // Shared "My Mods" creative tab: whichever of these mods loads first creates it, the others add to it.
        RegistryKey<ItemGroup> tab = RegistryKey.of(RegistryKeys.ITEM_GROUP, new Identifier("mymods", "items"));
        if (!Registries.ITEM_GROUP.containsId(tab.getValue()))
            Registry.register(Registries.ITEM_GROUP, tab, FabricItemGroup.builder().displayName(Text.translatable("itemGroup.mymods.items")).icon(() -> new ItemStack(AK_RIFLE)).build());
        ItemGroupEvents.modifyEntriesEvent(tab).register(e -> { e.add(HEAVY_PISTOL); e.add(AK_RIFLE); e.add(KNIFE); });

        ServerPlayNetworking.registerGlobalReceiver(FIRE, (server, p, handler, buf, sender) -> {
            boolean ads = buf.readBoolean();
            server.execute(() -> fire(p, ads));
        });
        ServerPlayNetworking.registerGlobalReceiver(RELOAD, (server, p, handler, buf, sender) -> server.execute(() -> reload(p)));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> lastShot.remove(handler.player.getUuid()));
    }

    /** Hitscan shot. The client only says "I pulled the trigger"; fire rate, ammo and aim are all checked here. */
    static void fire(ServerPlayerEntity p, boolean ads) {
        ItemStack s = p.getMainHandStack();
        if (!(s.getItem() instanceof GunItem g) || !p.isAlive()) return;
        ServerWorld w = p.getServerWorld();
        long now = w.getTime();
        Long last = lastShot.get(p.getUuid());
        if (GunItem.reloadEnd(s) != 0 || GunItem.ammo(s) <= 0 || last != null && now - last < g.spec.delay() - 1) return; // -1: packet jitter
        lastShot.put(p.getUuid(), now);
        s.getOrCreateNbt().putInt("Ammo", GunItem.ammo(s) - 1);

        Vec3d eye = p.getEyePos(), dir = spread(p.getRotationVec(1f), ads ? g.spec.adsSpread() : g.spec.hipSpread(), p.getRandom());
        Vec3d end = eye.add(dir.multiply(g.spec.range()));
        // First solid block; glass along the way is remembered and only broken if the bullet actually gets there.
        List<BlockPos> glass = new ArrayList<>();
        BlockHitResult block = null;
        Vec3d from = eye;
        for (int i = 0; i < 24; i++) {
            BlockHitResult h = w.raycast(new RaycastContext(from, end, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, p));
            if (h.getType() == HitResult.Type.MISS) break;
            BlockState st = w.getBlockState(h.getBlockPos());
            if (!st.isIn(ConventionalBlockTags.GLASS_BLOCKS) && !st.isIn(ConventionalBlockTags.GLASS_PANES)) { block = h; break; }
            if (!glass.contains(h.getBlockPos())) glass.add(h.getBlockPos());
            from = h.getPos().add(dir.multiply(0.3)); // step through the pane
        }
        Vec3d stop = block != null ? block.getPos() : end;
        EntityHitResult hit = ProjectileUtil.raycast(p, eye, stop, new Box(eye, stop).expand(1), e -> e != p && !e.isSpectator() && e.canHit(), eye.squaredDistanceTo(stop));
        if (hit != null) stop = hit.getPos();
        double dist = eye.distanceTo(stop);
        for (BlockPos gp : glass)
            if (eye.distanceTo(Vec3d.ofCenter(gp)) < dist + 0.5 && p.canModifyBlocks() && w.canPlayerModifyAt(p, gp)) w.breakBlock(gp, false, p);

        if (hit != null) {
            Entity t = hit.getEntity();
            boolean head = t instanceof LivingEntity le && stop.y >= le.getEyeY() - 0.25;
            Vec3d v = t.getVelocity();
            t.timeUntilRegen = 0; // full-auto hits must not be swallowed by the hurt cooldown
            t.damage(w.getDamageSources().playerAttack(p), g.spec.damageAt(dist, head));
            t.setVelocity(v.add(dir.multiply(0.08))); // a bullet nudges, it doesn't fling like a punch
            t.velocityModified = true;
            w.spawnParticles(BLOOD, stop.x, stop.y, stop.z, 10, 0.1, 0.1, 0.1, 0.05);
        } else if (block != null) {
            BlockState st = w.getBlockState(block.getBlockPos());
            w.spawnParticles(new BlockStateParticleEffect(ParticleTypes.BLOCK, st), stop.x, stop.y, stop.z, 8, 0.05, 0.05, 0.05, 0.15);
            w.spawnParticles(ParticleTypes.SMOKE, stop.x, stop.y, stop.z, 2, 0.02, 0.02, 0.02, 0.01);
            w.playSound(null, stop.x, stop.y, stop.z, st.getSoundGroup().getHitSound(), SoundCategory.BLOCKS, 0.8f, 1.3f);
        }

        // Everyone else hears the shot and sees muzzle smoke; the shooter already got both locally.
        w.playSound(p, p.getX(), p.getY(), p.getZ(), g.spec.shot(), SoundCategory.PLAYERS, 4f, 0.95f + p.getRandom().nextFloat() * 0.1f);
        Vec3d look = p.getRotationVec(1f), m = eye.add(look.multiply(1.0)).add(look.crossProduct(new Vec3d(0, 1, 0)).normalize().multiply(0.25)).add(0, -0.2, 0);
        for (ServerPlayerEntity o : w.getPlayers()) {
            if (o == p) continue;
            w.spawnParticles(o, ParticleTypes.FLAME, true, m.x, m.y, m.z, 1, 0.02, 0.02, 0.02, 0.01);
            w.spawnParticles(o, ParticleTypes.SMOKE, true, m.x, m.y, m.z, 3, 0.03, 0.03, 0.03, 0.01);
        }
    }

    static void reload(ServerPlayerEntity p) {
        ItemStack s = p.getMainHandStack();
        if (!(s.getItem() instanceof GunItem g) || GunItem.reloadEnd(s) != 0 || GunItem.ammo(s) >= g.spec.mag()) return;
        s.getOrCreateNbt().putLong("Reload", p.getWorld().getTime() + g.spec.reloadTicks());
        p.getWorld().playSound(p, p.getX(), p.getY(), p.getZ(), g.spec.reload(), SoundCategory.PLAYERS, 1f, 1f);
    }

    static Vec3d spread(Vec3d dir, float amount, Random r) {
        return dir.add(r.nextGaussian() * amount, r.nextGaussian() * amount, r.nextGaussian() * amount).normalize();
    }
}
