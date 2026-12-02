package dev.bending;

import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityTypeBuilder;
import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.ai.goal.*;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.boss.BossBar;
import net.minecraft.entity.boss.ServerBossBar;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.decoration.DisplayEntity.BlockDisplayEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.fluid.FluidState;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.tag.BiomeTags;
import net.minecraft.registry.tag.DamageTypeTags;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Difficulty;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.BiomeKeys;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** The four element masters. Beat one to get its essence, the only way to craft a bending scroll. */
public class Boss extends HostileEntity {
    static final String[] IDS = {"water_queen", "earth_lord", "fire_lord", "air_monk"};
    static final BossBar.Color[] BAR = {BossBar.Color.BLUE, BossBar.Color.GREEN, BossBar.Color.RED, BossBar.Color.WHITE};
    @SuppressWarnings("unchecked")
    public static final EntityType<Boss>[] TYPES = new EntityType[4];
    static final int CHECK_TICKS = 1200, CHANCE = 20; // once a minute, 1 in 20: about 20 minutes in the right biome
    static final net.minecraft.particle.ParticleEffect[] TINT = Arrays.stream(Bending.COLORS).mapToObj(c -> Fx.dust(c, 2f)).toArray(net.minecraft.particle.ParticleEffect[]::new);
    static final double[][] REACH = {{0, 0, 7}, {0, 7, 0}, {0, 6, 0}, {0, 0, 0}}; // radius of each move's blast around the boss, 0 = none

    final int el = Arrays.asList(TYPES).indexOf(getType());
    final ServerBossBar bar = new ServerBossBar(getDisplayName(), BAR[el], BossBar.Style.NOTCHED_10);
    int cd = 40;
    boolean armored;

    Boss(EntityType<? extends HostileEntity> type, World w) {
        super(type, w);
        experiencePoints = 100;
    }

    static void register() {
        int[][] egg = {{0x2860C0, 0xEAF0FA}, {0x3C7837, 0xBEA05A}, {0x961919, 0xE6AA28}, {0xE68228, 0x3C8CE6}};
        for (int i = 0; i < 4; i++) {
            var b = FabricEntityTypeBuilder.<Boss>create(SpawnGroup.MONSTER, Boss::new).dimensions(EntityDimensions.fixed(0.7f, 2.2f)).trackRangeBlocks(64);
            if (i == Bending.FIRE) b.fireImmune();
            TYPES[i] = Registry.register(Registries.ENTITY_TYPE, new Identifier(Bending.ID, IDS[i]), b.build());
            FabricDefaultAttributeRegistry.register(TYPES[i], attributes());
            Registry.register(Registries.ITEM, new Identifier(Bending.ID, IDS[i] + "_spawn_egg"),
                    new net.minecraft.item.SpawnEggItem(TYPES[i], egg[i][0], egg[i][1], new net.minecraft.item.Item.Settings()));
        }
    }

    static DefaultAttributeContainer.Builder attributes() {
        return HostileEntity.createHostileAttributes().add(EntityAttributes.GENERIC_MAX_HEALTH, 300).add(EntityAttributes.GENERIC_ARMOR, 8)
                .add(EntityAttributes.GENERIC_ATTACK_DAMAGE, 9).add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.3)
                .add(EntityAttributes.GENERIC_FOLLOW_RANGE, 48).add(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE, 0.8);
    }

    @Override
    protected void initGoals() {
        goalSelector.add(1, new SwimGoal(this));
        goalSelector.add(2, new MeleeAttackGoal(this, 1.0, false));
        goalSelector.add(5, new WanderAroundFarGoal(this, 0.8));
        goalSelector.add(6, new LookAtEntityGoal(this, PlayerEntity.class, 16));
        goalSelector.add(7, new LookAroundGoal(this));
        targetSelector.add(1, new RevengeGoal(this));
        targetSelector.add(2, new ActiveTargetGoal<>(this, PlayerEntity.class, true));
    }

    // ---- boss bar, despawning, element traits ----

    @Override public void onStartedTrackingBy(ServerPlayerEntity p) { super.onStartedTrackingBy(p); bar.addPlayer(p); }

    @Override public void onStoppedTrackingBy(ServerPlayerEntity p) { super.onStoppedTrackingBy(p); bar.removePlayer(p); }

    /** Stays while anyone is within 128 blocks, so it can't vanish mid-hunt like a normal monster. */
    @Override
    public void checkDespawn() {
        if (getWorld().getDifficulty() == Difficulty.PEACEFUL || getWorld().getClosestPlayer(this, 128) == null) discard();
    }

    @Override public boolean canWalkOnFluid(FluidState f) { return el == Bending.WATER && f.isIn(FluidTags.WATER); }

    @Override public boolean canBreatheInWater() { return el == Bending.WATER; }

    @Override public boolean handleFallDamage(float d, float m, DamageSource s) { return el != Bending.AIR && el != Bending.EARTH && super.handleFallDamage(d, m, s); }

    @Override
    public boolean damage(DamageSource src, float amount) {
        if (el == Bending.AIR && !getWorld().isClient && src.isIn(DamageTypeTags.IS_PROJECTILE) && random.nextBoolean()) { // airbenders dodge arrows
            Fx.push(this, Fx.flat(getRotationVector()).rotateY(random.nextBoolean() ? 1.57f : -1.57f).multiply(1.2).add(0, 0.3, 0));
            Fx.p((ServerWorld) getWorld(), ParticleTypes.CLOUD, getPos().add(0, 1, 0), 15, 0.4, 0.05);
            return false;
        }
        return super.damage(src, amount);
    }

    @Override
    protected void dropLoot(DamageSource src, boolean byPlayer) {
        dropStack(new ItemStack(Scroll.ESSENCE[el]));
    }

    @Override
    public void onDeath(DamageSource src) {
        super.onDeath(src);
        if (getWorld() instanceof ServerWorld w && src.getAttacker() instanceof ServerPlayerEntity p)
            w.getServer().getPlayerManager().broadcast(Text.literal(p.getName().getString() + " defeated the " + getName().getString() + "!")
                    .styled(s -> s.withColor(Bending.COLORS[el]).withBold(true)), false);
    }

    // ---- fighting ----

    @Override
    protected void mobTick() {
        super.mobTick();
        bar.setPercent(getHealth() / getMaxHealth());
        if (el == Bending.WATER && isTouchingWaterOrRain() && age % 40 == 0) heal(2);
        ServerWorld w = (ServerWorld) getWorld();
        if (age % 2 == 0) Fx.p(w, TINT[el], getPos().add(0, 1.1, 0), 2, 0.4, 0); // colored aura: easy to spot in a fight
        LivingEntity t = getTarget();
        if (t == null || !t.isAlive() || !canSee(t) || squaredDistanceTo(t) > 32 * 32 || --cd > 0) return;
        boolean rage = getHealth() < getMaxHealth() / 2;
        int wind = rage ? 12 : 18, move = random.nextInt(3);
        cd = wind + (rage ? 35 : 60) + random.nextInt(30);
        if (el == Bending.WATER && move == 2 && rage && random.nextBoolean()) move = 3; // healing waters
        int m = move;
        charge(w, wind, m < 3 ? REACH[el][m] : 0, () -> {
            switch (el) {
                case Bending.WATER -> water(w, t, m, rage);
                case Bending.EARTH -> earth(w, t, m, rage);
                case Bending.FIRE -> fire(w, t, m, rage);
                default -> air(w, t, m, rage);
            }
            swingHand(net.minecraft.util.Hand.MAIN_HAND);
        });
    }

    /**
     * Wind-up before every attack, so players can react: the boss glows, colored light gathers in its hand,
     * and for blasts around it the danger zone lights up with a ring sweeping out to its edge (when it gets there, it hits).
     */
    void charge(ServerWorld w, int ticks, double r, Runnable attack) {
        addStatusEffect(new StatusEffectInstance(StatusEffects.GLOWING, ticks + 5, 0, false, false));
        Fx.snd(w, getPos(), SoundEvents.ENTITY_EVOKER_PREPARE_ATTACK, 1.5f, 0.8f + el * 0.2f);
        Bending.every(age -> {
            if (!isAlive()) return false;
            if (age >= ticks) { attack.run(); return false; }
            double k = 1 - age / (double) ticks;
            Vec3d h = hand();
            for (int i = 0; i < 4; i++) Fx.p(w, TINT[el], h.add(new Vec3d(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).normalize().multiply(1.6 * k)), 1, 0, 0);
            Fx.p(w, ParticleTypes.END_ROD, h, 1, 0.05, 0);
            if (r > 0 && age % 2 == 0) {
                Vec3d g = getPos().add(0, 0.15, 0);
                Fx.ring(w, TINT[el], g, r, (int) (r * 10));
                Fx.ring(w, TINT[el], g, r * (1 - k), (int) (r * 6) + 4);
            }
            return true;
        });
    }

    Vec3d hand() { return getEyePos().add(Fx.flat(getRotationVector()).multiply(0.7)).add(0, -0.4, 0); }

    static Vec3d to(Vec3d from, LivingEntity t) { return t.getBoundingBox().getCenter().subtract(from).normalize(); }

    /** Runs r after `ticks` if the boss is still alive. */
    void soon(int ticks, Runnable r) { Bending.later(ticks, () -> { if (isAlive()) r.run(); }); }

    /** Flying element ball at the target. */
    void ball(ServerWorld w, LivingEntity t, net.minecraft.block.BlockState look, float scale, double speed, float dmg, double knock) {
        Vec3d from = hand(), dir = to(from, t);
        Fx.carry(this, Fx.glow(w, from, look, scale), scale, from, dir, speed, 30, 0.9,
                at -> { Fx.p(w, look == Fx.FIRE ? ParticleTypes.FLAME : look == Fx.WATER ? ParticleTypes.SPLASH : ParticleTypes.CLOUD, at, 2, 0.1, 0.01); Fx.p(w, TINT[el], at, 1, 0.08, 0); },
                (at, e) -> {
                    Fx.p(w, look == Fx.FIRE ? ParticleTypes.LAVA : ParticleTypes.POOF, at, 10, 0.3, 0.05);
                    Fx.p(w, ParticleTypes.FLASH, at, 1, 0, 0);
                    Fx.p(w, TINT[el], at, 12, 0.4, 0);
                    if (e != null) { Fx.hurt(this, e, dmg); Fx.push(e, dir.multiply(knock).add(0, 0.3, 0)); if (look == Fx.FIRE) e.setOnFireFor(5); }
                    return true;
                });
    }

    /** Hits everything within r blocks except the boss, pushing it outward. */
    void burst(ServerWorld w, Vec3d c, double r, float dmg, double push, boolean groundOnly, boolean fire) {
        Fx.ring(w, TINT[el], c.add(0, 0.2, 0), r, (int) (r * 12));
        Fx.ring(w, ParticleTypes.FLASH, c.add(0, 0.2, 0), r * 0.5, 4);
        for (LivingEntity e : Fx.near(this, new Box(c, c).expand(r))) {
            if (e.getPos().distanceTo(c) > r || groundOnly && !e.isOnGround() || e instanceof Boss) continue;
            Fx.hurt(this, e, dmg);
            Fx.push(e, Fx.flat(e.getPos().subtract(c)).multiply(push).add(0, push * 0.5, 0));
            if (fire) e.setOnFireFor(6);
        }
    }

    /** Ring of element flares shooting out from the boss's feet. */
    void ring(ServerWorld w, net.minecraft.block.BlockState look, int n, double speed) {
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n;
            Fx.flare(w, getPos().add(0, 0.4, 0), look, 0.7f, new Vec3d(Math.cos(a) * speed, 0.05, Math.sin(a) * speed), 10);
        }
    }

    /** Marks the ground under the target for `warn` ticks, then calls hit with the marked spot. */
    void mark(ServerWorld w, LivingEntity t, int warn, net.minecraft.particle.ParticleEffect p, java.util.function.Consumer<Vec3d> hit) {
        Vec3d at = t.getPos(), g = at.add(0, 0.1, 0);
        Fx.snd(w, at, SoundEvents.BLOCK_NOTE_BLOCK_BELL.value(), 1.5f, 0.6f);
        Bending.every(age -> {
            if (!isAlive()) return false;
            if (age < warn) { // bright circle on the ground, filling toward its edge, and a beam of light to see it from afar
                Fx.ring(w, TINT[el], g, 1.7, 20);
                Fx.ring(w, TINT[el], g, 1.7 * age / warn, 10);
                Fx.ring(w, p, g, 1.4, 8);
                if (age % 3 == 0) Fx.line(w, TINT[el], g, g.add(0, 3, 0), 0.5);
                return true;
            }
            hit.accept(at);
            return false;
        });
    }

    void water(ServerWorld w, LivingEntity t, int move, boolean rage) {
        switch (move) {
            case 0 -> { for (int i = 0; i < (rage ? 5 : 3); i++) soon(i * 5, () -> { ball(w, t, Fx.WATER, 0.6f, 1.1, 7, 0.9); Fx.snd(w, getPos(), SoundEvents.ENTITY_PLAYER_SPLASH, 1, 1.2f); }); }
            case 1 -> mark(w, t, 22, ParticleTypes.SNOWFLAKE, at -> { // ice spikes
                for (int k = 0; k < 7; k++) Fx.flare(w, at.add(random.nextGaussian() * 0.7, 0, random.nextGaussian() * 0.7), Fx.ICE, 0.7f, new Vec3d(0, 0.45, 0), 14);
                Fx.snd(w, at, SoundEvents.BLOCK_GLASS_BREAK, 1.2f, 0.7f);
                for (LivingEntity e : Fx.near(this, new Box(at, at).expand(1.8, 2.5, 1.8))) {
                    Fx.hurt(this, e, 10);
                    e.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 60, 2));
                }
            });
            case 2 -> { // tidal ring
                ring(w, Fx.WATER, 24, 0.8);
                burst(w, getPos(), 7, 6, 1.4, false, false);
                Fx.snd(w, getPos(), SoundEvents.ENTITY_GENERIC_SPLASH, 1.5f, 0.6f);
            }
            default -> { // healing waters
                heal(25);
                Fx.p(w, ParticleTypes.HEART, getPos().add(0, 2, 0), 6, 0.5, 0);
                Fx.p(w, ParticleTypes.DOLPHIN, getPos().add(0, 1, 0), 40, 0.6, 0.1);
                Fx.snd(w, getPos(), SoundEvents.BLOCK_BEACON_POWER_SELECT, 1, 1.5f);
            }
        }
    }

    void earth(ServerWorld w, LivingEntity t, int move, boolean rage) {
        var s = Fx.earth(w, getBlockPos().down());
        if (rage && !armored) { // earth armor once at half health
            armored = true;
            addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 300, 1));
            Fx.p(w, Fx.block(s), getPos().add(0, 1, 0), 60, 0.5, 0.1);
            Fx.snd(w, getPos(), SoundEvents.BLOCK_STONE_PLACE, 1.5f, 0.5f);
        }
        switch (move) {
            case 0 -> { for (int i = 0; i < (rage ? 3 : 1); i++) soon(i * 12, () -> { // boulder rises, then flies
                Vec3d from = getPos().add(0, 3.2, 0);
                BlockDisplayEntity d = Fx.rock(w, from, s, 1.2f);
                Fx.p(w, Fx.block(s), getPos(), 20, 0.5, 0.1);
                Fx.snd(w, from, SoundEvents.BLOCK_STONE_BREAK, 1.5f, 0.6f);
                soon(10, () -> {
                    Vec3d dir = to(from, t);
                    Fx.carry(this, d, 1.2f, from, dir, 1.3, 30, 1.0, at -> Fx.p(w, Fx.block(s), at, 1, 0.2, 0), (at, e) -> {
                        Fx.p(w, Fx.block(s), at, 30, 0.5, 0.1);
                        Fx.snd(w, at, SoundEvents.ENTITY_GENERIC_EXPLODE, 0.8f, 1.4f);
                        if (e != null) { Fx.hurt(this, e, 10); Fx.push(e, dir.multiply(1.0).add(0, 0.4, 0)); }
                        return true;
                    });
                });
                Bending.later(12, () -> { if (!isAlive()) d.discard(); });
            }); }
            case 1 -> { // earthquake
                Fx.shake(w, getPos(), 20, 3, 0);
                Fx.snd(w, getPos(), SoundEvents.ENTITY_GENERIC_EXPLODE, 1.5f, 0.5f);
                for (int r = 1; r <= 7; r++) { int rr = r; soon(r * 2, () -> Fx.ring(w, Fx.block(s), getPos().add(0, 0.2, 0), rr, rr * 8)); }
                soon(6, () -> burst(w, getPos(), 7, 8, 0.9, true, false));
            }
            default -> mark(w, t, 20, Fx.block(s), at -> { // pillar launch
                for (int k = 0; k < 4; k++) Fx.flare(w, at.add((k % 2 - 0.5) * 0.6, 0, (k / 2 - 0.5) * 0.6), s, 0.9f, new Vec3d(0, 0.6, 0), 12);
                Fx.snd(w, at, SoundEvents.BLOCK_STONE_BREAK, 1.5f, 0.5f);
                for (LivingEntity e : Fx.near(this, new Box(at, at).expand(1.5, 2, 1.5))) { Fx.hurt(this, e, 6); Fx.push(e, new Vec3d(0, 1.4, 0)); }
            });
        }
    }

    void fire(ServerWorld w, LivingEntity t, int move, boolean rage) {
        switch (move) {
            case 0 -> { for (int i = 0; i < (rage ? 5 : 3); i++) soon(i * 6, () -> { ball(w, t, Fx.FIRE, 0.6f, 1.4, 7, 0.6); Fx.snd(w, getPos(), SoundEvents.ENTITY_BLAZE_SHOOT, 1, 1); }); }
            case 1 -> { // blazing ring
                ring(w, Fx.FIRE, 28, 0.8);
                burst(w, getPos(), 6, 8, 1.0, false, true);
                Fx.light(w, getPos().add(0, 1, 0), 10);
                Fx.snd(w, getPos(), SoundEvents.ITEM_FIRECHARGE_USE, 1.5f, 0.7f);
            }
            default -> {
                if (rage) { // lightning: locks on where the target stands, then strikes there; step aside to dodge
                    Vec3d at = t.getBoundingBox().getCenter();
                    Fx.snd(w, at, SoundEvents.BLOCK_BEACON_ACTIVATE, 1.5f, 2f);
                    Bending.every(age -> {
                        if (!isAlive()) return false;
                        Vec3d from = hand();
                        if (age < 12) { if (age % 2 == 0) { Fx.line(w, ParticleTypes.ELECTRIC_SPARK, from, at, 0.6); Fx.ring(w, TINT[el], at.add(0, -0.9, 0), 1.3, 14); } return true; }
                        Fx.jagged(w, ParticleTypes.ELECTRIC_SPARK, from, at);
                        Fx.jagged(w, ParticleTypes.END_ROD, from, at);
                        Fx.p(w, ParticleTypes.FLASH, at, 1, 0, 0);
                        for (LivingEntity e : Fx.near(this, new Box(at, at).expand(1.3))) Fx.hurt(this, e, 12);
                        Fx.shake(w, at, 12, 2, 4);
                        Fx.snd(w, at, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, 1, 1.4f);
                        return false;
                    });
                } else Bending.every(age -> { // flamethrower, 1.5 seconds
                    LivingEntity tt = getTarget();
                    if (age > 30 || !isAlive() || tt == null) return false;
                    Vec3d from = hand(), dir = to(from, tt);
                    if (age % 2 == 0) Fx.flare(w, from.add(dir), Fx.FIRE, 0.8f, dir.multiply(1.2).add(random.nextGaussian() * 0.08, random.nextGaussian() * 0.08, random.nextGaussian() * 0.08), 8);
                    if (age % 4 == 0) {
                        Set<LivingEntity> hit = new HashSet<>();
                        for (int d = 1; d <= 7; d++) {
                            Vec3d p = from.add(dir.multiply(d));
                            for (LivingEntity e : Fx.near(this, new Box(p, p).expand(0.9))) if (hit.add(e)) { Fx.hurt(this, e, 1.5f); e.setOnFireFor(3); }
                        }
                        Fx.snd(w, from, SoundEvents.ENTITY_BLAZE_BURN, 0.8f, 1);
                    }
                    return true;
                });
            }
        }
    }

    void air(ServerWorld w, LivingEntity t, int move, boolean rage) {
        switch (move) {
            case 0 -> { for (int i = 0; i < (rage ? 3 : 2); i++) soon(i * 8, () -> { ball(w, t, Fx.AIR, 0.8f, 1.6, 5, 2.2); Fx.snd(w, getPos(), SoundEvents.ENTITY_ENDER_DRAGON_FLAP, 1, 1.5f); }); }
            case 1 -> { // leap into the sky, glide, blast down
                double a = random.nextDouble() * Math.PI * 2;
                Fx.push(this, new Vec3d(Math.cos(a) * 0.8, 1.2, Math.sin(a) * 0.8));
                addStatusEffect(new StatusEffectInstance(StatusEffects.SLOW_FALLING, 60, 0, false, false));
                ring(w, Fx.AIR, 16, 0.6);
                Fx.snd(w, getPos(), SoundEvents.ENTITY_PHANTOM_FLAP, 1.5f, 1);
                soon(18, () -> { if (getTarget() != null) ball(w, getTarget(), Fx.AIR, 1f, 1.6, 7, 2.2); });
            }
            default -> { // tornado lifts the target, then drops it
                Fx.hurt(this, t, 3);
                Fx.snd(w, t.getPos(), SoundEvents.ITEM_ELYTRA_FLYING, 1, 1.5f);
                Bending.every(age -> {
                    if (age >= (rage ? 40 : 30) || !isAlive() || !t.isAlive()) return false;
                    Vec3d c = t.getPos();
                    for (int k = 0; k < 3; k++) {
                        double a = age * 0.6 + k * 2.1, r = 0.6 + k * 0.4;
                        Fx.flare(w, c.add(Math.cos(a) * r, k * 0.8, Math.sin(a) * r), Fx.AIR, 0.6f, new Vec3d(-Math.sin(a) * 0.3, 0.1, Math.cos(a) * 0.3), 5);
                    }
                    Fx.p(w, ParticleTypes.CLOUD, c, 3, 0.5, 0.02);
                    if (age < 25) { t.setVelocity(t.getVelocity().x * 0.5, 0.35, t.getVelocity().z * 0.5); t.velocityModified = true; }
                    return true;
                });
            }
        }
    }

    // ---- natural spawning near players ----

    static void spawnCheck(ServerPlayerEntity p) {
        ServerWorld w = p.getServerWorld();
        if (w.getRegistryKey() != World.OVERWORLD || p.isSpectator() || w.getDifficulty() == Difficulty.PEACEFUL || w.random.nextInt(CHANCE) != 0) return;
        int el = element(w.getBiome(p.getBlockPos()));
        if (el < 0 || !w.getEntitiesByClass(Boss.class, p.getBoundingBox().expand(256), e -> true).isEmpty()) return;
        double a = w.random.nextDouble() * Math.PI * 2;
        int x = p.getBlockX() + (int) (Math.cos(a) * 28), z = p.getBlockZ() + (int) (Math.sin(a) * 28);
        if (!w.isChunkLoaded(x >> 4, z >> 4)) return;
        int y = w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z);
        if (el != Bending.WATER && !w.getFluidState(new BlockPos(x, y - 1, z)).isEmpty()) return; // not in a lake
        Boss b = TYPES[el].create(w);
        if (b == null) return;
        b.refreshPositionAndAngles(x + 0.5, y, z + 0.5, w.random.nextFloat() * 360, 0);
        w.spawnEntity(b);
        String[] msg = {"The water stirs. The Water Queen has come to test you.", "The ground trembles. The Earth Lord has come to test you.",
                "The air burns. The Fire Lord has come to test you.", "The wind howls. The Air Monk has come to test you."};
        p.sendMessage(Text.literal(msg[el]).styled(s -> s.withColor(Bending.COLORS[el]).withItalic(true)), false);
        Fx.snd(w, p.getPos(), SoundEvents.EVENT_RAID_HORN.value(), 0.6f, 1.2f);
    }

    /** Which master lives in this biome, or -1. */
    static int element(RegistryEntry<Biome> b) {
        if (b.isIn(BiomeTags.IS_MOUNTAIN) || b.matchesKey(BiomeKeys.WINDSWEPT_HILLS)) return Bending.AIR;
        if (b.isIn(BiomeTags.IS_OCEAN) || b.isIn(BiomeTags.IS_BEACH) || b.isIn(BiomeTags.IS_RIVER)) return Bending.WATER;
        if (b.matchesKey(BiomeKeys.DESERT) || b.isIn(BiomeTags.IS_BADLANDS) || b.isIn(BiomeTags.IS_SAVANNA)) return Bending.FIRE;
        if (b.isIn(BiomeTags.IS_FOREST) || b.isIn(BiomeTags.IS_TAIGA) || b.isIn(BiomeTags.IS_JUNGLE)) return Bending.EARTH;
        return -1;
    }
}
