package dev.bending;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.HashSet;
import java.util.Set;

final class Water {
    static final ParticleEffect WATER = Fx.dust(0x2E8BFF, 1.4f), LIGHT = Fx.dust(0x8FD3FF, 1f), FOAM = Fx.dust(0xF0FAFF, 1.2f),
            ICE = Fx.dust(0xBFF4FF, 1.2f), BLOOD = Fx.dust(0x8A0012, 1.1f);

    static boolean use(ServerPlayerEntity p, int slot) {
        return switch (slot) {
            case 0 -> whip(p);
            case 1 -> spikes(p);
            case 2 -> spout(p);
            case 3 -> heal(p);
            case 4 -> wave(p);
            default -> bloodbend(p);
        };
    }

    /** Standing in water or rain makes water attacks stronger. */
    static float power(ServerPlayerEntity p) { return p.isTouchingWaterOrRain() ? 1.5f : 1; }

    static void splash(ServerWorld w, Vec3d at, int n) {
        Fx.p(w, ParticleTypes.SPLASH, at, n, 0.3, 0.1);
        Fx.p(w, WATER, at, n / 3, 0.3, 0);
        Fx.p(w, ParticleTypes.FALLING_WATER, at, n / 4, 0.3, 0);
    }

    /** A whip of water lashes from left to right in front of you. */
    static boolean whip(ServerPlayerEntity p) {
        ServerWorld w = p.getServerWorld();
        Set<LivingEntity> hit = new HashSet<>();
        Fx.snd(w, p.getPos(), SoundEvents.ENTITY_PLAYER_SPLASH, 1, 1.4f);
        Bending.every(age -> {
            if (age > 8 || !Bending.alive(p)) return false;
            Vec3d look = p.getRotationVector(), from = Fx.hand(p);
            Vec3d dir = look.rotateY((float) Math.toRadians(55 - age * 13.75));
            Vec3d tip = null;
            for (int i = 1; i <= 24; i++) {
                double s = i / 24.0;
                // Curve back toward the look line near the tip, with a wave running along the whip.
                Vec3d at = from.add(dir.multiply(s * 11)).add(look.multiply(s * s * 2)).add(0, Math.sin(s * 9 + age) * 0.25, 0);
                Fx.p(w, i % 3 == 0 ? LIGHT : WATER, at, 1, 0.05, 0);
                if (i % 4 == 0) Fx.p(w, ParticleTypes.SPLASH, at, 2, 0.1, 0);
                for (LivingEntity e : Fx.near(p, new Box(at, at).expand(0.9)))
                    if (hit.add(e)) {
                        Fx.hurt(p, e, 5 * power(p));
                        e.extinguish();
                        Fx.push(e, look.add(dir.crossProduct(Fx.UP).multiply(-0.5)).multiply(0.9).add(0, 0.35, 0));
                        Fx.snd(w, at, SoundEvents.ENTITY_PLAYER_ATTACK_STRONG, 1, 1.2f);
                        splash(w, at, 20);
                    }
                tip = at;
            }
            Fx.p(w, ParticleTypes.FALLING_WATER, tip, 3, 0.2, 0);
            return true;
        });
        return true;
    }

    /** A line of ice spikes bursts out of the ground toward where you look, freezing what it hits. */
    static boolean spikes(ServerPlayerEntity p) {
        ServerWorld w = p.getServerWorld();
        Vec3d dir = Fx.flat(p.getRotationVector()), start = p.getPos();
        Set<LivingEntity> hit = new HashSet<>();
        Fx.snd(w, start, SoundEvents.ENTITY_PLAYER_HURT_FREEZE, 1, 0.6f);
        Bending.every(age -> {
            if (age >= 16) return false;
            BlockPos col = BlockPos.ofFloored(start.add(dir.multiply(2 + age)));
            BlockPos g = Fx.surface(w, col);
            if (g == null) return true;
            int height = 1 + (age % 3 == 1 ? 2 : age % 2);
            Vec3d top = Vec3d.ofBottomCenter(g.up());
            for (LivingEntity e : Fx.near(p, new Box(g.up()).expand(0.8, 1.5, 0.8)))
                if (hit.add(e)) {
                    Fx.hurt(p, e, 6 * power(p));
                    e.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 80, 2));
                    e.setFrozenTicks(160);
                    Fx.push(e, new Vec3d(0, 0.85, 0).add(dir.multiply(0.3)));
                }
            // Launch first, then the spike grows a tick later so nobody gets stuck inside.
            Bending.later(1, () -> {
                for (int h = 1; h <= height; h++)
                    Bending.place(p, g.up(h), (h == height ? Blocks.ICE : Blocks.PACKED_ICE).getDefaultState(), 50 + w.random.nextInt(20));
            });
            Fx.p(w, Fx.block(Blocks.ICE.getDefaultState()), top.add(0, 0.5, 0), 15, 0.3, 0.2);
            Fx.p(w, ParticleTypes.SNOWFLAKE, top.add(0, 1, 0), 8, 0.3, 0.05);
            Fx.p(w, ICE, top.add(0, 1, 0), 4, 0.3, 0);
            Fx.snd(w, top, SoundEvents.BLOCK_GLASS_BREAK, 0.6f, 1.4f + w.random.nextFloat() * 0.4f);
            return true;
        });
        return true;
    }

    /** Ride a spinning column of water 5 blocks above the ground (or a lake) for 5 seconds. Steer by looking; sneak to stop. */
    static boolean spout(ServerPlayerEntity p) {
        ServerWorld w = p.getServerWorld();
        Fx.snd(w, p.getPos(), SoundEvents.ENTITY_GENERIC_SPLASH, 1, 0.7f);
        Bending.every(age -> {
            if (age > 100 || !Bending.alive(p) || (age > 5 && p.isSneaking())) { Bending.noFall(p, 80); return false; }
            Vec3d pos = p.getPos();
            double ground = Fx.ground(w, p, pos.add(0, 0.5, 0), 12);
            double vy = Math.max(-0.4, Math.min(0.55, (ground + 5 - pos.y) * 0.25));
            Fx.push(p, Fx.flat(p.getRotationVector()).multiply(0.35).add(0, vy, 0));
            for (double y = ground; y < pos.y; y += 0.3)
                for (int k = 0; k < 4; k++) {
                    double a = age * 0.5 + y * 1.3 + k * Math.PI / 2, r = 0.3 + (pos.y - y) * 0.04;
                    Fx.p(w, k % 2 == 0 ? WATER : LIGHT, new Vec3d(pos.x + Math.cos(a) * r, y, pos.z + Math.sin(a) * r), 1, 0.03, 0);
                }
            Fx.p(w, ParticleTypes.SPLASH, new Vec3d(pos.x, ground + 0.1, pos.z), 6, 0.6, 0.1);
            Fx.p(w, ParticleTypes.FALLING_WATER, pos, 2, 0.3, 0);
            if (age % 10 == 0) Fx.snd(w, pos, SoundEvents.BLOCK_WATER_AMBIENT, 0.8f, 1);
            return true;
        });
        return true;
    }

    /** Glowing water swirls around you, healing you and nearby players and washing away poison. */
    static boolean heal(ServerPlayerEntity p) {
        ServerWorld w = p.getServerWorld();
        Fx.snd(w, p.getPos(), SoundEvents.BLOCK_BEACON_ACTIVATE, 1, 1.8f);
        for (var bad : new net.minecraft.entity.effect.StatusEffect[]{StatusEffects.POISON, StatusEffects.WITHER, StatusEffects.NAUSEA, StatusEffects.BLINDNESS, StatusEffects.HUNGER})
            p.removeStatusEffect(bad);
        p.extinguish();
        Bending.every(age -> {
            if (age > 40 || !Bending.alive(p)) return false;
            Vec3d c = p.getPos();
            for (int k = 0; k < 3; k++) {
                double a = age * 0.35 + k * Math.PI * 2 / 3, h = 0.2 + (age % 20) / 20.0 * 1.8;
                Fx.p(w, WATER, c.add(Math.cos(a) * 0.9, h, Math.sin(a) * 0.9), 1, 0.02, 0);
                Fx.p(w, LIGHT, c.add(Math.cos(a + 0.4) * 0.9, h, Math.sin(a + 0.4) * 0.9), 1, 0.02, 0);
            }
            Fx.p(w, ParticleTypes.GLOW, c.add(0, 1, 0), 1, 0.5, 0);
            if (age % 5 == 0) {
                p.heal(1.5f * power(p));
                for (ServerPlayerEntity o : w.getPlayers(o -> o != p && o.squaredDistanceTo(p) < 36)) {
                    o.heal(1);
                    Fx.line(w, LIGHT, p.getPos().add(0, 1, 0), o.getPos().add(0, 1, 0), 0.4);
                    Fx.p(w, ParticleTypes.HEART, o.getPos().add(0, 2, 0), 1, 0.2, 0);
                }
                Fx.p(w, ParticleTypes.HEART, c.add(0, 2.1, 0), 1, 0.2, 0);
            }
            if (age % 10 == 0) Fx.snd(w, c, SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, 1, 1.2f);
            return true;
        });
        return true;
    }

    /** A wall of water 9 wide rolls forward 20 blocks, sweeping everything with it and putting out fires. */
    static boolean wave(ServerPlayerEntity p) {
        ServerWorld w = p.getServerWorld();
        Vec3d dir = Fx.flat(p.getRotationVector()), side = dir.crossProduct(Fx.UP).normalize(), start = p.getPos().add(dir.multiply(2));
        Set<LivingEntity> hit = new HashSet<>();
        Fx.snd(w, start, SoundEvents.ENTITY_GENERIC_SPLASH, 1.5f, 0.5f);
        Bending.every(age -> {
            if (age > 24 || !Bending.alive(p)) return false;
            Vec3d front = start.add(dir.multiply(age * 0.9));
            double height = Math.min(3.5, 1 + age * 0.4);
            for (int s = -4; s <= 4; s++) {
                Vec3d base = front.add(side.multiply(s));
                double gy = Fx.ground(w, p, base.add(0, 3, 0), 8);
                for (double y = 0; y < height; y += 0.45) Fx.p(w, (s + (int) (y * 2)) % 3 == 0 ? LIGHT : WATER, new Vec3d(base.x, gy + y, base.z), 1, 0.12, 0);
                Vec3d crest = new Vec3d(base.x, gy + height, base.z).add(dir.multiply(0.4));
                Fx.p(w, FOAM, crest, 1, 0.15, 0);
                Fx.v(w, ParticleTypes.SPLASH, crest, dir.multiply(0.3).add(0, 0.2, 0));
                BlockPos bp = BlockPos.ofFloored(base.x, gy + 0.5, base.z);
                BlockState bs = w.getBlockState(bp);
                if (bs.isOf(Blocks.FIRE) || bs.isOf(Blocks.SOUL_FIRE)) { w.removeBlock(bp, false); Fx.snd(w, Vec3d.ofCenter(bp), SoundEvents.BLOCK_FIRE_EXTINGUISH, 0.6f, 1); }
            }
            for (LivingEntity e : Fx.near(p, new Box(front, front).expand(4.5, height + 1, 1.5).stretch(dir.multiply(-1)))) {
                e.extinguish();
                Fx.push(e, dir.multiply(1.1).add(0, 0.35, 0));
                if (hit.add(e)) Fx.hurt(p, e, 4 * power(p));
            }
            if (age % 4 == 0) Fx.snd(w, front, SoundEvents.ENTITY_PLAYER_SPLASH_HIGH_SPEED, 1, 0.6f);
            return true;
        });
        return true;
    }

    /** Seize the creature you look at by the water in its body and hold it in the air; it is flung where you look when released. Sneak to throw early. */
    static boolean bloodbend(ServerPlayerEntity p) {
        Fx.Aim aim = Fx.aim(p, 25);
        LivingEntity t = aim.entity();
        if (t == null) { Bending.say(p, "Look at a creature to bloodbend it."); return false; }
        ServerWorld w = p.getServerWorld();
        Fx.snd(w, t.getPos(), SoundEvents.ENTITY_WARDEN_HEARTBEAT, 2, 1);
        t.addStatusEffect(new StatusEffectInstance(StatusEffects.WEAKNESS, 80, 4));
        Bending.every(age -> {
            boolean end = age > 70 || (age > 5 && p.isSneaking());
            if (!Bending.alive(p) || !t.isAlive()) return false;
            Vec3d look = p.getRotationVector();
            if (end) {
                Fx.push(t, look.multiply(2.2).add(0, 0.3, 0));
                Fx.hurt(p, t, 5);
                Fx.snd(w, t.getPos(), SoundEvents.ENTITY_PLAYER_ATTACK_KNOCKBACK, 1, 0.6f);
                return false;
            }
            Vec3d hold = p.getEyePos().add(look.multiply(4.5)).add(0, -t.getHeight() / 2, 0);
            Vec3d jitter = new Vec3d(w.random.nextGaussian(), w.random.nextGaussian(), w.random.nextGaussian()).multiply(0.03);
            Fx.push(t, hold.subtract(t.getPos()).multiply(0.35).add(jitter));
            Fx.p(w, BLOOD, t.getBoundingBox().getCenter(), 4, t.getWidth() * 0.6, 0);
            Fx.line(w, BLOOD, Fx.hand(p), t.getBoundingBox().getCenter(), 0.7);
            if (age % 20 == 0) Fx.snd(w, t.getPos(), SoundEvents.ENTITY_WARDEN_HEARTBEAT, 1.5f, 1.2f);
            return true;
        });
        return true;
    }
}
