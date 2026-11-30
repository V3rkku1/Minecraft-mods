package dev.bending;

import net.minecraft.block.BlockState;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.decoration.DisplayEntity.BlockDisplayEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.HashSet;
import java.util.Set;

final class Earth {
    static boolean use(ServerPlayerEntity p, int slot) {
        return switch (slot) {
            case 0 -> rockThrow(p);
            case 1 -> wall(p);
            case 2 -> pillar(p);
            case 3 -> quake(p);
            case 4 -> armor(p);
            default -> meteor(p);
        };
    }

    static BlockState material(ServerPlayerEntity p) { return Fx.earth(p.getServerWorld(), p.getBlockPos().down()); }

    static void crumble(ServerWorld w, BlockState s, Vec3d at, int n) {
        Fx.p(w, Fx.block(s), at, n, 0.4, 0.15);
        Fx.p(w, ParticleTypes.CLOUD, at, n / 8, 0.3, 0.02);
    }

    /** Tears a rock out of the ground, lifts it, then hurls it. Sneak: a barrage of five small stones. */
    static boolean rockThrow(ServerPlayerEntity p) {
        ServerWorld w = p.getServerWorld();
        BlockState s = material(p);
        boolean barrage = p.isSneaking();
        for (int i = 0; i < (barrage ? 5 : 1); i++) {
            int delay = i * 3;
            Bending.later(delay, () -> throwRock(p, s, barrage ? 0.45f : 0.9f, barrage ? 4 : 8, (barrage ? (w.random.nextFloat() - 0.5f) * 1.4f : 0)));
        }
        return true;
    }

    static void throwRock(ServerPlayerEntity p, BlockState s, float scale, float dmg, float sideways) {
        if (!Bending.alive(p)) return;
        ServerWorld w = p.getServerWorld();
        Vec3d side = Vec3d.fromPolar(0, p.getYaw() + 90);
        Vec3d from = p.getPos().add(Fx.flat(p.getRotationVector()).multiply(1.6)).add(side.multiply(sideways));
        BlockDisplayEntity rock = Fx.rock(w, from, s, scale);
        crumble(w, s, from, 20);
        Fx.snd(w, from, SoundEvents.BLOCK_ROOTED_DIRT_BREAK, 1, 0.6f);
        Bending.every(age -> {
            if (!Bending.alive(p) || rock.isRemoved()) { rock.discard(); return false; }
            Vec3d hover = p.getEyePos().add(Fx.flat(p.getRotationVector()).multiply(1.6)).add(side.multiply(sideways)).add(0, -0.3, 0);
            if (age < 7) {
                rock.setPosition(rock.getPos().lerp(hover, 0.45));
                Fx.turn(rock, age * 0.4f, scale, 1);
                Fx.p(w, Fx.block(s), rock.getPos(), 2, scale * 0.4, 0);
                return true;
            }
            Vec3d dir = p.getRotationVector();
            Fx.snd(w, rock.getPos(), SoundEvents.ENTITY_IRON_GOLEM_ATTACK, 1, 1.3f);
            int[] spin = {7};
            Fx.bolt(p, rock.getPos(), dir, 1.6, 30, 0.6 + scale * 0.4, at -> {
                rock.setPosition(at);
                Fx.turn(rock, spin[0]++ * 0.25f, scale, 1);
                Fx.p(w, Fx.block(s), at, 1, 0.1, 0);
            }, (at, e) -> {
                rock.discard();
                crumble(w, s, at, (int) (40 * scale));
                Fx.snd(w, at, SoundEvents.BLOCK_STONE_BREAK, 1.2f, 0.7f);
                if (e != null) { Fx.hurt(p, e, dmg); Fx.push(e, dir.multiply(0.9).add(0, 0.3, 0)); }
                return true;
            });
            Bending.later(32, rock::discard); // missed: crumbles in the air
            return false;
        });
    }

    /** A 5-wide, 3-high wall rises row by row in front of you and sinks back after 8 seconds. */
    static boolean wall(ServerPlayerEntity p) {
        ServerWorld w = p.getServerWorld();
        Vec3d dir = Fx.flat(p.getRotationVector()), side = dir.crossProduct(Fx.UP).normalize();
        Vec3d center = p.getPos().add(dir.multiply(3));
        BlockState s = material(p);
        Fx.snd(w, center, SoundEvents.ENTITY_IRON_GOLEM_ATTACK, 1, 0.5f);
        for (int row = 0; row < 3; row++) {
            int r = row;
            Bending.later(row * 3, () -> {
                for (int i = -2; i <= 2; i++) {
                    BlockPos g = Fx.surface(w, BlockPos.ofFloored(center.add(side.multiply(i))));
                    if (g == null) continue;
                    BlockPos at = g.up(1 + r);
                    if (Bending.place(p, at, s, 160 + i * 2 + r * 4)) crumble(w, s, Vec3d.ofCenter(at), 10);
                }
                Fx.snd(w, center, SoundEvents.BLOCK_STONE_PLACE, 1.2f, 0.6f + r * 0.1f);
            });
        }
        return true;
    }

    /** A pillar of earth shoots up under you and launches you skyward. Sneak: raise it under what you look at instead. */
    static boolean pillar(ServerPlayerEntity p) {
        ServerWorld w = p.getServerWorld();
        BlockPos base;
        if (p.isSneaking()) {
            base = Fx.surface(w, BlockPos.ofFloored(Fx.aim(p, 24).pos()));
            if (base == null) { Bending.say(p, "Look at the ground."); return false; }
        } else {
            if (!p.isOnGround()) { Bending.say(p, "You need solid ground under your feet."); return false; }
            base = p.getBlockPos().down();
        }
        BlockState s = Fx.earth(w, base);
        Vec3d top = Vec3d.ofBottomCenter(base.up());
        for (LivingEntity e : w.getEntitiesByClass(LivingEntity.class, new Box(base.up()).expand(1, 1, 1), e -> e.isAlive() && !e.isSpectator())) {
            Fx.push(e, new Vec3d(0, 1.7, 0));
            if (e != p) Fx.hurt(p, e, 4);
            else Bending.noFall(p, 120);
        }
        Fx.snd(w, top, SoundEvents.ENTITY_IRON_GOLEM_ATTACK, 1.2f, 0.5f);
        Fx.snd(w, top, SoundEvents.BLOCK_ROOTED_DIRT_BREAK, 1.2f, 0.5f);
        crumble(w, s, top, 40);
        for (int h = 1; h <= 5; h++) {
            int y = h;
            Bending.later(h + 1, () -> { if (Bending.place(p, base.up(y), s, 80 - y * 4)) crumble(w, s, Vec3d.ofCenter(base.up(y)), 8); });
        }
        return true;
    }

    /** Stomp: a shockwave of jumping rocks rolls out 10 blocks, throwing everything on the ground into the air. */
    static boolean quake(ServerPlayerEntity p) {
        ServerWorld w = p.getServerWorld();
        Vec3d c = p.getPos();
        BlockState s = material(p);
        Set<LivingEntity> hit = new HashSet<>();
        Fx.snd(w, c, SoundEvents.ENTITY_GENERIC_EXPLODE, 1, 0.5f);
        Fx.snd(w, c, SoundEvents.BLOCK_ANVIL_LAND, 0.6f, 0.5f);
        Bending.every(age -> {
            if (age > 13) return false;
            double r = 1 + age * 0.75;
            int n = (int) (r * 3);
            for (int i = 0; i < n; i++) {
                double a = Math.PI * 2 * (i + age * 0.5) / n;
                Vec3d at = c.add(Math.cos(a) * r, 0, Math.sin(a) * r);
                BlockPos g = Fx.surface(w, BlockPos.ofFloored(at));
                if (g == null) continue;
                BlockState gs = Fx.earth(w, g);
                Vec3d top = new Vec3d(at.x, g.getY() + 1, at.z);
                Fx.p(w, Fx.block(gs), top, 6, 0.3, 0.2);
                if (i % 2 == 0) hop(w, top, gs);
            }
            for (LivingEntity e : Fx.near(p, new Box(c, c).expand(r + 0.6, 2, r + 0.6)))
                if (e.isOnGround() && e.getPos().subtract(c).horizontalLength() <= r + 0.6 && hit.add(e)) {
                    Fx.hurt(p, e, 6);
                    e.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 60, 1));
                    Fx.push(e, Fx.flat(e.getPos().subtract(c)).multiply(0.4).add(0, 0.9, 0));
                }
            if (age % 3 == 0) Fx.snd(w, c, SoundEvents.BLOCK_GRAVEL_BREAK, 1.2f, 0.5f);
            return true;
        });
        return true;
    }

    /** A chunk of ground that jumps up out of the surface and drops back. */
    static void hop(ServerWorld w, Vec3d at, BlockState s) {
        float scale = 0.5f + w.random.nextFloat() * 0.3f;
        BlockDisplayEntity d = Fx.rock(w, at.add(0, -0.3, 0), s, scale);
        Bending.every(age -> {
            if (age > 8) { d.discard(); return false; }
            d.setPosition(at.x, at.y - 0.3 + Math.sin(age / 8.0 * Math.PI) * 0.9, at.z);
            Fx.turn(d, age * 0.3f, scale, 1);
            return true;
        });
    }

    /** Rocks fly to you from all sides and lock into armor: Resistance II and 4 extra hearts for 30 seconds. */
    static boolean armor(ServerPlayerEntity p) {
        ServerWorld w = p.getServerWorld();
        BlockState s = material(p);
        BlockDisplayEntity[] rocks = new BlockDisplayEntity[10];
        Vec3d[] from = new Vec3d[rocks.length];
        for (int i = 0; i < rocks.length; i++) {
            double a = Math.PI * 2 * i / rocks.length;
            from[i] = p.getPos().add(Math.cos(a) * 4, 0.2, Math.sin(a) * 4);
            rocks[i] = Fx.rock(w, from[i], s, 0.45f);
            crumble(w, s, from[i], 8);
        }
        Fx.snd(w, p.getPos(), SoundEvents.BLOCK_ROOTED_DIRT_BREAK, 1, 0.5f);
        Bending.every(age -> {
            if (!Bending.alive(p) || age > 18) {
                for (BlockDisplayEntity r : rocks) r.discard();
                if (!Bending.alive(p)) return false;
                p.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 600, 1));
                p.addStatusEffect(new StatusEffectInstance(StatusEffects.ABSORPTION, 600, 1));
                crumble(w, s, p.getPos().add(0, 1, 0), 40);
                Fx.snd(w, p.getPos(), SoundEvents.ITEM_ARMOR_EQUIP_NETHERITE, 1.5f, 0.6f);
                Fx.snd(w, p.getPos(), SoundEvents.BLOCK_STONE_PLACE, 1.5f, 0.5f);
                return false;
            }
            double t = age / 18.0;
            for (int i = 0; i < rocks.length; i++) {
                double a = Math.PI * 2 * i / rocks.length + t * 4;
                double r = 4 * (1 - t) + 0.4;
                rocks[i].setPosition(p.getPos().add(Math.cos(a) * r, 0.2 + t * 1.2 + Math.sin(t * Math.PI) * 1.2 + (i % 3) * 0.3 * t, Math.sin(a) * r));
                Fx.turn(rocks[i], age * 0.5f + i, 0.45f, 1);
            }
            if (age % 4 == 0) Fx.snd(w, p.getPos(), SoundEvents.BLOCK_STONE_HIT, 1, 0.6f + (float) t);
            return true;
        });
        return true;
    }

    /** Raise a giant boulder from the ground, lift it above you, then launch it. It explodes on impact (no block damage). */
    static boolean meteor(ServerPlayerEntity p) {
        ServerWorld w = p.getServerWorld();
        BlockState s = material(p);
        Vec3d start = p.getPos().add(Fx.flat(p.getRotationVector()).multiply(3)).add(0, -1.5, 0);
        BlockDisplayEntity rock = Fx.rock(w, start, s, 3);
        Fx.snd(w, start, SoundEvents.ENTITY_GENERIC_EXPLODE, 1, 0.4f);
        Fx.snd(w, start, SoundEvents.BLOCK_ANVIL_LAND, 0.8f, 0.4f);
        Bending.every(age -> {
            if (!Bending.alive(p)) { rock.discard(); return false; }
            if (age < 25) {
                Vec3d hold = p.getPos().add(0, 4.5, 0).add(Fx.flat(p.getRotationVector()).multiply(1.5));
                rock.setPosition(rock.getPos().lerp(hold, 0.15));
                Fx.turn(rock, age * 0.15f, 3, 1);
                Fx.p(w, Fx.block(s), rock.getPos(), 8, 1.2, 0);
                if (age % 5 == 0) Fx.snd(w, rock.getPos(), SoundEvents.BLOCK_GRAVEL_BREAK, 1, 0.4f);
                return true;
            }
            Vec3d dir = p.getRotationVector();
            int[] spin = {25};
            Fx.snd(w, rock.getPos(), SoundEvents.ENTITY_IRON_GOLEM_ATTACK, 1.5f, 0.4f);
            Fx.bolt(p, rock.getPos(), dir, 1.4, 45, 2, at -> {
                rock.setPosition(at);
                Fx.turn(rock, spin[0]++ * 0.2f, 3, 1);
                Fx.p(w, Fx.block(s), at, 3, 1, 0);
                Fx.p(w, ParticleTypes.LARGE_SMOKE, at, 1, 0.8, 0);
            }, (at, e) -> {
                rock.discard();
                w.createExplosion(p, null, null, at.x, at.y, at.z, 4, false, World.ExplosionSourceType.NONE);
                crumble(w, s, at, 200);
                for (int i = 0; i < 8; i++) hop(w, at.add(w.random.nextGaussian() * 2, 0, w.random.nextGaussian() * 2), s);
                return true;
            });
            Bending.later(46, rock::discard);
            return false;
        });
        return true;
    }
}
