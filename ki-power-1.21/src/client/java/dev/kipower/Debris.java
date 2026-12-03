package dev.kipower;

import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** Blocks torn off by a transformation: leaves tumble away, trees topple over and smash. Drawn as real block models, client only. */
final class Debris {
    record Piece(boolean log, BlockPos pos, BlockState st, BlockPos pivot, Vec3d out, long start, float spin) {}

    static final List<Piece> PIECES = new ArrayList<>();
    static final int LEAF_LIFE = 30, LOG_LIFE = 36;

    static void register() {
        KiClient.on(KiPower.DEBRIS, (c, b) -> {
            double cx = b.readDouble(), cz = b.readDouble();
            int n = b.readInt();
            List<Piece> in = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                boolean log = b.readByte() == 1;
                BlockPos pos = BlockPos.fromLong(b.readLong());
                BlockState st = Block.getStateFromRawId(b.readInt());
                BlockPos pivot = BlockPos.fromLong(b.readLong());
                Vec3d out = new Vec3d(pivot.getX() + 0.5 - cx, 0, pivot.getZ() + 0.5 - cz).normalize();
                in.add(new Piece(log, pos, st, pivot, out, 0, (float) Math.random() * 2 - 1));
            }
            c.execute(() -> { for (Piece p : in) if (PIECES.size() < 1500) PIECES.add(new Piece(p.log, p.pos, p.st, p.pivot, p.out, KiClient.ticks, p.spin)); });
        });
        WorldRenderEvents.AFTER_ENTITIES.register(Debris::render);
    }

    /** Called each client tick: end pieces, with a smash of block particles where they land. */
    static void tick(MinecraftClient c) {
        if (c.world == null) { PIECES.clear(); return; }
        PIECES.removeIf(p -> {
            int age = (int) (KiClient.ticks - p.start);
            if (p.log && age == 16 && p.pos.equals(p.pivot)) // trunk hits the ground
                c.world.playSound(c.player, p.pivot, SoundEvents.BLOCK_WOOD_BREAK, SoundCategory.BLOCKS, 2, 0.6f);
            if (age < (p.log ? LOG_LIFE : LEAF_LIFE)) return false;
            if (p.log) {
                Vec3d at = place(p, LOG_LIFE).transform(new Vector3f(0.5f, 0.5f, 0.5f), new Vector3f());
                for (int k = 0; k < 6; k++) c.world.addParticle(new BlockStateParticleEffect(ParticleTypes.BLOCK, p.st), at.x, at.y, at.z, 0, 0.1, 0);
            }
            return true;
        });
    }

    // Transform for a piece at age t, relative to the block's own origin corner.
    record Pose(Vec3d origin, Quaternionf rot, float scale) {
        Vec3d transform(Vector3f local, Vector3f tmp) {
            rot.transform(tmp.set(local).mul(scale));
            return origin.add(tmp.x, tmp.y, tmp.z);
        }
    }

    static Pose place(Piece p, float t) {
        if (p.log) { // topple about the stump top, away from the blast: slow start, then crash down
            float ang = (float) Math.min(Math.PI / 2, 0.006 * t * t);
            Vector3f axis = new Vector3f((float) p.out.z, 0, (float) -p.out.x);
            Quaternionf q = new Quaternionf().rotationAxis(ang, axis);
            Vec3d piv = new Vec3d(p.pivot.getX() + 0.5, p.pivot.getY(), p.pivot.getZ() + 0.5);
            Vector3f rel = q.transform(new Vector3f((float) (p.pos.getX() - piv.x), (float) (p.pos.getY() - piv.y), (float) (p.pos.getZ() - piv.z)));
            return new Pose(piv.add(rel.x, rel.y, rel.z), q, 1);
        }
        // leaves: blown outward and up, tumbling and shrinking
        float k = t / LEAF_LIFE, s = 1 - k * k;
        Vec3d c = Vec3d.of(p.pos).add(0.5, 0.5, 0.5).add(p.out.multiply(0.45 * t)).add(0, 0.25 * t - 0.012 * t * t, 0);
        Quaternionf q = new Quaternionf().rotationXYZ(p.spin * t * 0.3f, p.spin * t * 0.2f, t * 0.15f);
        Vector3f half = q.transform(new Vector3f(-0.5f * s, -0.5f * s, -0.5f * s));
        return new Pose(c.add(half.x, half.y, half.z), q, s);
    }

    static void render(WorldRenderContext ctx) {
        if (PIECES.isEmpty() || ctx.consumers() == null) return;
        MinecraftClient c = MinecraftClient.getInstance();
        float td = ctx.tickCounter().getTickDelta(false);
        Vec3d cam = ctx.camera().getPos();
        MatrixStack ms = ctx.matrixStack();
        var brm = c.getBlockRenderManager();
        for (Piece p : PIECES) {
            Pose pose = place(p, KiClient.ticks - p.start + td);
            ms.push();
            ms.translate(pose.origin.x - cam.x, pose.origin.y - cam.y, pose.origin.z - cam.z);
            ms.multiply(pose.rot);
            ms.scale(pose.scale, pose.scale, pose.scale);
            brm.renderBlockAsEntity(p.st, ms, ctx.consumers(), WorldRenderer.getLightmapCoordinates(c.world, p.pos), OverlayTexture.DEFAULT_UV);
            ms.pop();
        }
    }
}
