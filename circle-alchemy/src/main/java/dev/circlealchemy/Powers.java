package dev.circlealchemy;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.PointedDripstoneBlock;
import net.minecraft.block.enums.Thickness;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Clap alchemy (reshape blocks) and combat alchemy (spikes, arm blade, sparks). */
final class Powers {
    static final int CLAP = 0, SPIKES = 1, BLADE = 2, SPARKS = 3;
    static final int[] COOLDOWN = {30, 60, 10, 80}; // ticks
    static final float[] HUNGER = {2, 3, 0, 4}; // exhaustion per use; 4 = one hunger point
    static final Map<UUID, long[]> ready = new HashMap<>();

    record Timed(ServerWorld world, BlockPos pos, long at, Runnable run) {}
    static final List<Timed> timers = new ArrayList<>();

    static void tick(ServerWorld w) {
        long now = w.getTime();
        for (Timed t : new ArrayList<>(timers)) if (t.world() == w && now >= t.at()) { timers.remove(t); t.run().run(); }
    }

    static void later(ServerWorld w, int ticks, Runnable r) { timers.add(new Timed(w, null, w.getTime() + ticks, r)); }

    static void use(ServerPlayerEntity p, int power) {
        if (power < 0 || power > SPARKS) return;
        if (!CircleAlchemy.unlocked(p)) {
            Transmute.say(p, "Transmute " + CircleAlchemy.UNLOCK + " times with a circle to learn alchemy without one ("
                    + CircleAlchemy.count(p) + "/" + CircleAlchemy.UNLOCK + "), or carry a Crimson Stone.", Formatting.YELLOW);
            return;
        }
        long now = p.getServerWorld().getTime();
        long[] r = ready.computeIfAbsent(p.getUuid(), k -> new long[4]);
        if (now < r[power]) return;
        boolean ok = switch (power) {
            case CLAP -> clap(p);
            case SPIKES -> spikes(p);
            case BLADE -> blade(p);
            default -> sparks(p);
        };
        if (!ok) return;
        boolean stone = CircleAlchemy.useStone(p);
        r[power] = now + (stone ? COOLDOWN[power] / 2 : COOLDOWN[power]);
        if (!stone) p.addExhaustion(HUNGER[power]);
    }

    static boolean canChange(ServerPlayerEntity p, BlockPos pos) {
        ServerWorld w = p.getServerWorld();
        BlockState s = w.getBlockState(pos);
        return w.canPlayerModifyAt(p, pos) && !s.isAir() && s.getHardness(w, pos) >= 0 && !s.hasBlockEntity() && s.getFluidState().isEmpty();
    }

    static BlockHitResult look(ServerPlayerEntity p, double range) {
        HitResult h = p.raycast(range, 0, false);
        return h instanceof BlockHitResult b && h.getType() == HitResult.Type.BLOCK ? b : null;
    }

    static void sparksAt(ServerWorld w, BlockPos pos) {
        w.spawnParticles(ParticleTypes.ELECTRIC_SPARK, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 8, 0.4, 0.4, 0.4, 0.2);
        Arcs.burst(w, Vec3d.ofCenter(pos), 1, 1);
    }

    /** Sparks jumping between the hands, used when any power is cast. */
    static void hands(ServerPlayerEntity p) {
        Vec3d c = p.getPos().add(0, 1.2, 0).add(p.getRotationVector().multiply(0.5));
        Arcs.crackle(p.getServerWorld(), c, 0.8, 8);
    }

    /** Top solid block of the column at pos (searching 3 up and 4 down) that has room above it. */
    static BlockPos surface(World w, BlockPos pos) {
        for (int dy = 3; dy >= -4; dy--) {
            BlockPos q = pos.up(dy);
            if (w.getBlockState(q).isSolidBlock(w, q) && w.getBlockState(q.up()).isReplaceable()) return q;
        }
        return null;
    }

    /** Look down: pillar lifts you. Sneak: dig a 3x3x3 pit. Otherwise: raise a 3x3 wall from the ground (leaving a trench). */
    static boolean clap(ServerPlayerEntity p) {
        ServerWorld w = p.getServerWorld();
        w.playSound(null, p.getBlockPos(), SoundEvents.ENTITY_PLAYER_ATTACK_KNOCKBACK, SoundCategory.PLAYERS, 1, 1.6f);
        hands(p);
        if (p.getPitch() > 70 && p.isOnGround()) return pillar(p, w);
        BlockHitResult hit = look(p, 8);
        if (hit == null) { Transmute.say(p, "Clap while looking at the ground.", Formatting.YELLOW); return false; }
        BlockPos at = hit.getBlockPos();
        if (p.isSneaking()) {
            for (BlockPos q : BlockPos.iterate(at.add(-1, -1, -1), at.add(1, 1, 1)))
                if (canChange(p, q)) { w.breakBlock(q.toImmutable(), true, p); sparksAt(w, q); }
            w.playSound(null, at, SoundEvents.BLOCK_ROOTED_DIRT_BREAK, SoundCategory.PLAYERS, 1.5f, 0.6f);
            Arcs.crackle(w, Vec3d.ofCenter(at), 2, 10);
            return true;
        }
        Direction side = p.getHorizontalFacing().rotateYClockwise();
        // Hit the side of a hill: start in front of it. Each column then finds its own ground, so the wall is
        // always exactly 3 high above the terrain instead of starting at whatever height the look hit.
        BlockPos start = hit.getSide() == Direction.UP ? at : at.offset(hit.getSide());
        boolean any = false;
        for (int o = -1; o <= 1; o++) {
            BlockPos base = surface(w, start.offset(side, o));
            if (base == null) continue;
            // Shift this column up by 3: the ground becomes the wall, a trench is left where it came from.
            for (int h = 3; h >= 1; h--) {
                BlockPos to = base.up(h), from = base.down(h - 1);
                if (!w.getBlockState(to).isReplaceable() || !canChange(p, from) || !w.canPlayerModifyAt(p, to)) continue;
                w.setBlockState(to, w.getBlockState(from));
                w.setBlockState(from, Blocks.AIR.getDefaultState());
                sparksAt(w, to);
                any = true;
            }
        }
        if (any) {
            w.playSound(null, at, SoundEvents.BLOCK_STONE_PLACE, SoundCategory.PLAYERS, 1.5f, 0.6f);
            Arcs.crackle(w, Vec3d.ofCenter(start.up(2)), 2, 12);
        }
        return any;
    }

    static boolean pillar(ServerPlayerEntity p, ServerWorld w) {
        BlockPos feet = p.getBlockPos();
        BlockState ground = w.getBlockState(feet.down());
        if (!canChange(p, feet.down())) return false;
        int h = 0;
        while (h < 5 && w.getBlockState(feet.up(h + 2)).isAir() && w.canPlayerModifyAt(p, feet.up(h))) h++;
        if (h == 0) return false;
        p.requestTeleport(p.getX(), feet.getY() + h, p.getZ());
        for (int i = 0; i < h; i++) { w.setBlockState(feet.up(i), ground); sparksAt(w, feet.up(i)); }
        w.playSound(null, feet, SoundEvents.BLOCK_STONE_PLACE, SoundCategory.PLAYERS, 1.5f, 0.5f);
        Arcs.crackle(w, Vec3d.ofCenter(feet.up(h / 2)), 1.5, 10);
        return true;
    }

    /** A line of stone spikes erupts along the ground toward where you look, hurting and throwing mobs up. */
    static boolean spikes(ServerPlayerEntity p) {
        ServerWorld w = p.getServerWorld();
        Vec3d dir = Vec3d.fromPolar(0, p.getYaw());
        BlockPos last = null;
        for (int i = 2; i <= 14; i++) {
            Vec3d at = p.getPos().add(dir.multiply(i));
            BlockPos pos = ground(w, BlockPos.ofFloored(at));
            if (pos == null || pos.equals(last)) continue;
            last = pos;
            BlockPos spike = pos;
            later(w, i, () -> erupt(p, w, spike));
        }
        w.playSound(null, p.getBlockPos(), SoundEvents.BLOCK_POINTED_DRIPSTONE_PLACE, SoundCategory.PLAYERS, 1.5f, 0.6f);
        hands(p);
        return true;
    }

    /** First air block above solid ground within 2 blocks up or down of pos. */
    static BlockPos ground(World w, BlockPos pos) {
        for (int dy = 2; dy >= -2; dy--) {
            BlockPos q = pos.up(dy);
            if (w.getBlockState(q).isAir() && w.getBlockState(q.down()).isSolidBlock(w, q.down())) return q;
        }
        return null;
    }

    static void erupt(ServerPlayerEntity p, ServerWorld w, BlockPos pos) {
        if (!w.getBlockState(pos).isAir() || !w.getBlockState(pos.up()).isAir() || !w.canPlayerModifyAt(p, pos)) return;
        BlockState base = Blocks.POINTED_DRIPSTONE.getDefaultState().with(PointedDripstoneBlock.VERTICAL_DIRECTION, Direction.UP);
        w.setBlockState(pos, base.with(PointedDripstoneBlock.THICKNESS, Thickness.FRUSTUM));
        w.setBlockState(pos.up(), base.with(PointedDripstoneBlock.THICKNESS, Thickness.TIP));
        sparksAt(w, pos);
        Arcs.bolt(w, Vec3d.ofBottomCenter(pos), Vec3d.ofBottomCenter(pos).add(0, 2.2, 0));
        w.playSound(null, pos, SoundEvents.BLOCK_POINTED_DRIPSTONE_BREAK, SoundCategory.PLAYERS, 1, 0.7f);
        for (LivingEntity e : w.getEntitiesByClass(LivingEntity.class, new Box(pos).expand(0.6, 1, 0.6), e -> e != p && e.isAlive())) {
            e.damage(w.getDamageSources().playerAttack(p), 7);
            e.addVelocity(0, 0.7, 0);
            e.velocityModified = true;
        }
        later(w, 60, () -> { // spikes crumble back after 3 s
            for (BlockPos q : new BlockPos[]{pos.up(), pos})
                if (w.getBlockState(q).isOf(Blocks.POINTED_DRIPSTONE)) w.setBlockState(q, Blocks.AIR.getDefaultState());
        });
    }

    /** Turn your empty main hand into a blade, or back. */
    static boolean blade(ServerPlayerEntity p) {
        ItemStack hand = p.getMainHandStack();
        if (hand.isOf(CircleAlchemy.ARM_BLADE)) p.setStackInHand(Hand.MAIN_HAND, ItemStack.EMPTY);
        else if (hand.isEmpty()) p.setStackInHand(Hand.MAIN_HAND, new ItemStack(CircleAlchemy.ARM_BLADE));
        else { Transmute.say(p, "Empty your hand to transmute it into a blade.", Formatting.YELLOW); return false; }
        p.getServerWorld().playSound(null, p.getBlockPos(), SoundEvents.BLOCK_ANVIL_USE, SoundCategory.PLAYERS, 0.6f, 1.8f);
        hands(p);
        return true;
    }

    /** A spark runs to the block you look at (up to 32 blocks) and blows it up. */
    static boolean sparks(ServerPlayerEntity p) {
        ServerWorld w = p.getServerWorld();
        BlockHitResult hit = look(p, 32);
        if (hit == null) { Transmute.say(p, "Nothing in range for the spark.", Formatting.YELLOW); return false; }
        Vec3d from = p.getEyePos(), to = hit.getPos();
        hands(p);
        Arcs.bolt(w, from.add(p.getRotationVector().multiply(0.6)), to);
        Arcs.bolt(w, from.add(p.getRotationVector().multiply(0.6)), to); // two bolts look more like lightning
        // MOB explosions follow the mobGriefing game rule, like creepers.
        w.createExplosion(p, to.x, to.y, to.z, 2.5f, World.ExplosionSourceType.MOB);
        return true;
    }
}
