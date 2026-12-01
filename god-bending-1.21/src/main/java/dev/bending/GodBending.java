package dev.bending;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.FallingBlockEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.decoration.DisplayEntity.BlockDisplayEntity;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;

import java.util.*;

/**
 * God Bending add-on. Lives in the bending mod's package so it can use its helpers (Fx, Bending.every...);
 * both jars share one class loader. Each element gets a terrain-wrecking god move on its own key.
 */
public class GodBending implements ModInitializer {
    public static final String[] NAMES = {"Tsunami", "Tectonic Meteor", "Sun Fall", "Cataclysm"};
    static final int COOLDOWN = 1200; // 60 s
    static final CustomPayload.Id<Bending.Raw> CAST = Bending.packet("god_cast", true);
    public static final CustomPayload.Id<Bending.Raw> SYNC = Bending.packet("god_sync", false);
    static final Map<UUID, Long> ready = new HashMap<>();
    static final Map<UUID, Runnable> held = new HashMap<>(); // earth: the floating chunk, thrown by pressing again

    @Override
    public void onInitialize() {
        Bending.on(CAST, (s, p, buf) -> s.execute(() -> cast(p)));
        ServerLifecycleEvents.SERVER_STOPPING.register(s -> { ready.clear(); held.clear(); });
        ServerTickEvents.END_SERVER_TICK.register(s -> {
            if (s.getTicks() % 10 != 0) return;
            for (ServerPlayerEntity p : s.getPlayerManager().getPlayerList()) { // HUD: element (-1 = none) and ticks left
                var b = PacketByteBufs.create();
                b.writeByte(Bending.element(p));
                b.writeInt((int) Math.max(0, ready.getOrDefault(p.getUuid(), 0L) - p.getServerWorld().getTime()));
                Bending.send(p, SYNC, b);
            }
        });
    }

    static void cast(ServerPlayerEntity p) {
        Runnable t = held.remove(p.getUuid());
        if (t != null) { t.run(); return; }
        int el = Bending.element(p);
        if (el == Bending.NONE || !Bending.alive(p) || p.isSpectator()) return;
        long now = p.getServerWorld().getTime();
        if (now < ready.getOrDefault(p.getUuid(), 0L)) return;
        boolean ok = switch (el) {
            case Bending.WATER -> tsunami(p);
            case Bending.EARTH -> meteor(p);
            case Bending.FIRE -> sunFall(p);
            default -> cataclysm(p);
        };
        if (ok) ready.put(p.getUuid(), now + (p.isCreative() ? 20 : COOLDOWN));
    }

    // ---- helpers ----

    static BlockHitResult look(ServerPlayerEntity p, double range) {
        Vec3d eye = p.getEyePos();
        return p.getWorld().raycast(new RaycastContext(eye, eye.add(p.getRotationVector().multiply(range)), RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, p));
    }

    /** Blocks a god move may wreck: not air, fluids, containers, bedrock or obsidian-hard blocks, and only where the player may build. */
    static boolean breakable(ServerPlayerEntity p, BlockPos pos, float maxHardness) {
        ServerWorld w = p.getServerWorld();
        BlockState s = w.getBlockState(pos);
        float h = s.getHardness(w, pos);
        return !s.isAir() && s.getFluidState().isEmpty() && !s.hasBlockEntity() && h >= 0 && h <= maxHardness && w.canPlayerModifyAt(p, pos);
    }

    static void wreck(ServerWorld w, BlockPos pos, boolean particles) {
        if (particles) Fx.p(w, Fx.block(w.getBlockState(pos)), pos.toCenterPos(), 4, 0.3, 0.05);
        w.setBlockState(pos, Blocks.AIR.getDefaultState(), Block.NOTIFY_LISTENERS);
    }

    /** Big explosion that breaks blocks, with a flash and shake for everyone near. */
    static void boom(ServerPlayerEntity p, Vec3d at, float power, boolean fire) {
        ServerWorld w = p.getServerWorld();
        w.createExplosion(p, null, null, at.x, at.y, at.z, power, fire, World.ExplosionSourceType.TNT);
        Fx.shake(w, at, power * 6, 6, 8);
        Fx.p(w, ParticleTypes.EXPLOSION_EMITTER, at, 6, power * 0.3, 0);
        Fx.snd(w, at, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, 4, 0.5f);
    }

    /** Real falling blocks thrown out of an impact; they land as rubble. Only spawned into air. */
    static void rubble(ServerWorld w, Vec3d at, List<BlockState> states, int n) {
        for (int i = 0; i < n && !states.isEmpty(); i++) {
            BlockPos pos = BlockPos.ofFloored(at.add(w.random.nextGaussian() * 2, 2 + w.random.nextDouble() * 3, w.random.nextGaussian() * 2));
            if (!w.getBlockState(pos).isAir()) continue;
            FallingBlockEntity f = FallingBlockEntity.spawnFromBlock(w, pos, states.get(w.random.nextInt(states.size())));
            f.dropItem = false;
            double a = w.random.nextDouble() * Math.PI * 2, s = 0.5 + w.random.nextDouble() * 0.9;
            f.setVelocity(Math.cos(a) * s, 0.6 + w.random.nextDouble() * 0.8, Math.sin(a) * s);
            f.velocityModified = true;
        }
    }

    // ---- earth: rip a huge chunk of ground out, leaving a crater, and throw it back down like a meteorite ----

    static boolean meteor(ServerPlayerEntity p) {
        ServerWorld w = p.getServerWorld();
        BlockHitResult hit = look(p, 40);
        if (hit.getType() == HitResult.Type.MISS) { Bending.say(p, "Look at the ground."); return false; }
        BlockPos c = hit.getBlockPos();
        int r = Math.min(7, Math.round(5 * Fx.size(p)));
        if (Math.hypot(c.getX() + 0.5 - p.getX(), c.getZ() + 0.5 - p.getZ()) < r + 2) {
            Bending.say(p, "Too close: look at ground further away."); // the crater would swallow you
            return false;
        }
        Map<BlockPos, BlockState> taken = new HashMap<>();
        for (int dx = -r; dx <= r; dx++)
            for (int dy = -r; dy <= 1; dy++) // a bowl: the ground under where you look
                for (int dz = -r; dz <= r; dz++) {
                    BlockPos q = c.add(dx, dy, dz);
                    if (dx * dx + dy * dy + dz * dz <= r * r && breakable(p, q, 50)) taken.put(q, w.getBlockState(q));
                }
        if (taken.size() < 20) { Bending.say(p, "Not enough earth there."); return false; }
        // One display per 2x2x2 cell keeps it to ~100 entities.
        Map<Long, BlockPos> cells = new HashMap<>();
        Vec3d sum = Vec3d.ZERO;
        for (BlockPos q : taken.keySet()) { cells.putIfAbsent(BlockPos.asLong(q.getX() >> 1, q.getY() >> 1, q.getZ() >> 1), q); sum = sum.add(q.toCenterPos()); }
        Vec3d mid = sum.multiply(1.0 / taken.size());
        List<BlockDisplayEntity> rocks = new ArrayList<>();
        List<Vec3d> offs = new ArrayList<>();
        for (BlockPos q : cells.values()) {
            Vec3d o = new Vec3d((q.getX() >> 1) * 2 + 1, (q.getY() >> 1) * 2 + 1, (q.getZ() >> 1) * 2 + 1).subtract(mid);
            rocks.add(Fx.rock(w, mid.add(o), taken.get(q), 2.05f));
            offs.add(o);
        }
        List<BlockState> states = new ArrayList<>(taken.values());
        taken.keySet().forEach(q -> wreck(w, q, w.random.nextInt(6) == 0));
        Fx.shake(w, mid, 40, 4, 0);
        Fx.snd(w, mid, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), 3, 0.4f);
        Fx.snd(w, mid, SoundEvents.BLOCK_STONE_BREAK, 3, 0.4f);
        for (LivingEntity e : Fx.near(p, new Box(mid, mid).expand(r + 2))) Fx.push(e, new Vec3d(0, 1.2, 0));

        Vec3d[] at = {mid};
        int[] phase = {0}; // 0 = rising/holding, 1 = thrown, 2 = done
        Vec3d[] dir = {Vec3d.ZERO};
        Runnable throwIt = () -> {
            if (phase[0] != 0) return;
            BlockHitResult aim = look(p, 120);
            Vec3d target = aim.getType() == HitResult.Type.MISS ? p.getEyePos().add(p.getRotationVector().multiply(120)) : aim.getPos();
            dir[0] = target.subtract(at[0]).normalize();
            phase[0] = 1;
            Fx.snd(w, at[0], SoundEvents.ENTITY_WITHER_SHOOT, 3, 0.4f);
        };
        held.put(p.getUuid(), throwIt);
        Bending.say(p, "Press the God Move key again to throw it.");
        Bending.every(age -> {
            if (phase[0] == 0) {
                if (age > 200 || !Bending.alive(p)) { held.remove(p.getUuid()); throwIt.run(); } // auto-throw after 10 s
                else {
                    Vec3d hover = p.getEyePos().add(0, r + 5, 0).add(Fx.flat(p.getRotationVector()).multiply(2));
                    at[0] = at[0].lerp(hover, age < 40 ? 0.06 : 0.25);
                    if (age % 3 == 0) Fx.p(w, Fx.block(states.get(0)), at[0].add(0, -r, 0), 4, r * 0.4, 0.05);
                }
            } else if (phase[0] == 1) {
                Vec3d next = at[0].add(dir[0].multiply(1.8));
                BlockHitResult b = w.raycast(new RaycastContext(at[0], next.add(dir[0].multiply(r * 0.7)), RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.ANY, p));
                boolean hitMob = !Fx.near(p, new Box(next, next).expand(r * 0.7)).isEmpty();
                if (b.getType() != HitResult.Type.MISS || hitMob || age > 400) {
                    Vec3d impact = b.getType() != HitResult.Type.MISS ? b.getPos() : next;
                    phase[0] = 2;
                    rocks.forEach(BlockDisplayEntity::discard);
                    boom(p, impact, 6 + r, false);
                    rubble(w, impact, states, 40);
                    return false;
                }
                at[0] = next;
                Fx.p(w, ParticleTypes.LARGE_SMOKE, at[0], 6, r * 0.4, 0.02);
            }
            for (int i = 0; i < rocks.size(); i++) rocks.get(i).setPosition(at[0].add(offs.get(i)));
            return true;
        });
        return true;
    }

    // ---- fire: a small sun grows over you and falls where you look, setting the land on fire ----

    static boolean sunFall(ServerPlayerEntity p) {
        ServerWorld w = p.getServerWorld();
        BlockDisplayEntity sun = Fx.glow(w, p.getEyePos().add(0, 5, 0), Fx.FIRE, 0.5f);
        Fx.snd(w, p.getPos(), SoundEvents.ENTITY_BLAZE_SHOOT, 3, 0.4f);
        Vec3d[] at = {sun.getPos()}, dir = {null};
        Bending.every(age -> {
            if (dir[0] == null) { // grow for 1.5 s above your head
                at[0] = p.getEyePos().add(0, 5, 0);
                Fx.turn(sun, age * 0.1f, 0.5f + age * 0.15f, 1);
                for (int k = 0; k < 3; k++) Fx.flare(w, at[0], Fx.FIRE, 1.2f, new Vec3d(w.random.nextGaussian(), w.random.nextGaussian(), w.random.nextGaussian()).multiply(0.25), 8);
                Fx.light(w, at[0], 3);
                if (age >= 30) {
                    BlockHitResult aim = look(p, 120);
                    Vec3d target = aim.getType() == HitResult.Type.MISS ? p.getEyePos().add(p.getRotationVector().multiply(120)) : aim.getPos();
                    dir[0] = target.subtract(at[0]).normalize();
                    Fx.snd(w, at[0], SoundEvents.ITEM_FIRECHARGE_USE, 3, 0.4f);
                }
            } else {
                Vec3d next = at[0].add(dir[0].multiply(1.5));
                BlockHitResult b = w.raycast(new RaycastContext(at[0], next.add(dir[0].multiply(2)), RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.ANY, p));
                if (b.getType() != HitResult.Type.MISS || !Fx.near(p, new Box(next, next).expand(2.5)).isEmpty() || age > 200 || sun.isRemoved()) {
                    Vec3d impact = b.getType() != HitResult.Type.MISS ? b.getPos() : next;
                    sun.discard();
                    boom(p, impact, 10, true);
                    for (int i = 0; i < 80; i++) { // the land around burns
                        int x = (int) Math.floor(impact.x + w.random.nextGaussian() * 7), z = (int) Math.floor(impact.z + w.random.nextGaussian() * 7);
                        BlockPos q = new BlockPos(x, w.getTopY(Heightmap.Type.MOTION_BLOCKING, x, z), z);
                        if (w.getBlockState(q).isAir() && Blocks.FIRE.getDefaultState().canPlaceAt(w, q) && w.canPlayerModifyAt(p, q)) w.setBlockState(q, Blocks.FIRE.getDefaultState());
                    }
                    for (LivingEntity e : Fx.near(p, new Box(impact, impact).expand(14))) e.setOnFireFor(10);
                    return false;
                }
                at[0] = next;
                for (int k = 0; k < 2; k++) Fx.flare(w, at[0], Fx.FIRE, 2f, dir[0].multiply(-0.3).add(w.random.nextGaussian() * 0.1, w.random.nextGaussian() * 0.1, w.random.nextGaussian() * 0.1), 10);
                Fx.light(w, at[0], 3);
            }
            sun.setPosition(at[0]);
            return true;
        });
        return true;
    }

    // ---- water: a giant wave rolls forward and flattens everything above the ground ----

    static boolean tsunami(ServerPlayerEntity p) {
        ServerWorld w = p.getServerWorld();
        Vec3d dir = Fx.flat(p.getRotationVector()), side = new Vec3d(-dir.z, 0, dir.x);
        int half = 7, height = 7, cols = 8, rows = 4;
        BlockDisplayEntity[] wall = new BlockDisplayEntity[cols * rows];
        for (int i = 0; i < wall.length; i++) wall[i] = Fx.glow(w, p.getPos(), Fx.WATER, 2.4f);
        Vec3d origin = p.getPos().add(dir.multiply(2));
        double[] base = {p.getY()};
        Set<LivingEntity> hit = new HashSet<>();
        Fx.snd(w, p.getPos(), SoundEvents.ENTITY_GENERIC_SPLASH, 4, 0.4f);
        Bending.every(age -> {
            Vec3d front = origin.add(dir.multiply(age * 0.7));
            if (age > 70) { for (var d : wall) d.discard(); Fx.p(w, ParticleTypes.SPLASH, front.add(0, 2, 0), 200, half, 0.3); return false; }
            int gx = (int) Math.floor(front.x), gz = (int) Math.floor(front.z);
            double ground = w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, gx, gz);
            base[0] += Math.max(-1, Math.min(1, ground - base[0])); // follows the land, at most a block per tick
            for (int l = -half; l <= half; l++)
                for (int h = 0; h < height; h++) {
                    BlockPos q = BlockPos.ofFloored(front.add(side.multiply(l)).add(0, h, 0)).withY((int) base[0] + h);
                    if (breakable(p, q, 3)) wreck(w, q, w.random.nextInt(4) == 0);
                }
            Box body = new Box(front.add(side.multiply(half)).withAxis(net.minecraft.util.math.Direction.Axis.Y, base[0]),
                    front.add(side.multiply(-half)).add(dir.multiply(-3)).withAxis(net.minecraft.util.math.Direction.Axis.Y, base[0] + height));
            for (LivingEntity e : Fx.near(p, body)) {
                if (hit.add(e)) Fx.hurt(p, e, 8);
                e.extinguish();
                Fx.push(e, dir.multiply(1.1).add(0, 0.25, 0));
            }
            for (int i = 0; i < cols; i++)
                for (int j = 0; j < rows; j++)
                    wall[i * rows + j].setPosition(front.add(side.multiply((i - (cols - 1) / 2.0) * 2)).withAxis(net.minecraft.util.math.Direction.Axis.Y, base[0] + 1 + j * 1.8));
            if (age % 2 == 0) Fx.p(w, ParticleTypes.SPLASH, front.add(0, base[0] - front.y + height, 0), 30, half * 0.6, 0.2);
            if (age % 10 == 0) Fx.snd(w, front, SoundEvents.ENTITY_GENERIC_SPLASH, 3, 0.5f);
            return true;
        });
        return true;
    }

    // ---- air: a huge tornado that follows where you look, tearing up the ground and flinging it ----

    static boolean cataclysm(ServerPlayerEntity p) {
        ServerWorld w = p.getServerWorld();
        BlockHitResult hit0 = look(p, 40);
        Vec3d[] pos = {hit0.getType() == HitResult.Type.MISS ? p.getPos().add(Fx.flat(p.getRotationVector()).multiply(15)) : hit0.getPos()};
        record Debris(BlockDisplayEntity d, double[] state) {} // state: angle, height, radius
        List<Debris> debris = new ArrayList<>();
        Fx.snd(w, pos[0], SoundEvents.ENTITY_WITHER_SPAWN, 2, 1.6f);
        Bending.every(age -> {
            if (age > 240 || !Bending.alive(p)) { debris.forEach(d -> d.d().discard()); return false; }
            BlockHitResult aim = look(p, 60);
            Vec3d want = aim.getType() == HitResult.Type.MISS ? pos[0] : aim.getPos();
            Vec3d move = Fx.flat(want.subtract(pos[0])).multiply(Math.min(0.3, Fx.flat(want.subtract(pos[0])).length()));
            if (want.squaredDistanceTo(pos[0]) > 1) pos[0] = pos[0].add(move);
            int gx = (int) Math.floor(pos[0].x), gz = (int) Math.floor(pos[0].z);
            pos[0] = new Vec3d(pos[0].x, w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, gx, gz), pos[0].z);
            // funnel of wind
            for (int k = 0; k < 4; k++) {
                double h = w.random.nextDouble() * 20, a = age * 0.5 + h * 0.6 + k * 1.6, r = 1 + h * 0.4;
                Fx.flare(w, pos[0].add(Math.cos(a) * r, h, Math.sin(a) * r), Fx.AIR, 1.5f + (float) h * 0.1f, new Vec3d(-Math.sin(a) * 0.6, 0.15, Math.cos(a) * 0.6), 6);
            }
            Fx.p(w, ParticleTypes.CLOUD, pos[0].add(0, 1, 0), 8, 2, 0.05);
            // tear up the ground
            if (age % 2 == 0)
                for (int k = 0; k < 6; k++) {
                    int x = gx + w.random.nextInt(9) - 4, z = gz + w.random.nextInt(9) - 4;
                    BlockPos q = new BlockPos(x, w.getTopY(Heightmap.Type.WORLD_SURFACE, x, z) - 1, z);
                    if (!breakable(p, q, 2.5f)) continue;
                    BlockState s = w.getBlockState(q);
                    wreck(w, q, true);
                    if (debris.size() < 70) debris.add(new Debris(Fx.rock(w, q.toCenterPos(), s, 0.9f), new double[]{w.random.nextDouble() * 6.28, 0.5, 2}));
                }
            for (Iterator<Debris> it = debris.iterator(); it.hasNext(); ) {
                Debris d = it.next();
                double[] s = d.state();
                s[0] += 0.35; s[1] += 0.3; s[2] = 2 + s[1] * 0.4;
                if (s[1] > 18) { Fx.p(w, Fx.block(d.d().getBlockState()), d.d().getPos(), 6, 0.3, 0.1); d.d().discard(); it.remove(); continue; }
                d.d().setPosition(pos[0].add(Math.cos(s[0]) * s[2], s[1], Math.sin(s[0]) * s[2]));
                Fx.turn(d.d(), (float) s[0], 0.9f, 1);
            }
            // suck in and whirl everything near
            for (LivingEntity e : Fx.near(p, new Box(pos[0], pos[0]).expand(10, 20, 10))) {
                Vec3d to = Fx.flat(pos[0].subtract(e.getPos()));
                Vec3d swirl = new Vec3d(-to.z, 0, to.x);
                Fx.push(e, to.multiply(0.35).add(swirl.multiply(0.6)).add(0, e.getY() - pos[0].y < 16 ? 0.35 : -0.1, 0));
                if (age % 10 == 0) Fx.hurt(p, e, 2);
            }
            if (age % 30 == 0) Fx.snd(w, pos[0], SoundEvents.ITEM_ELYTRA_FLYING, 3, 0.6f);
            return true;
        });
        return true;
    }
}
