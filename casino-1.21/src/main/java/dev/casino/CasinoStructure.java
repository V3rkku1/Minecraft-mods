package dev.casino;

import com.mojang.serialization.MapCodec;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.structure.StructureContext;
import net.minecraft.structure.StructurePiece;
import net.minecraft.structure.StructurePieceType;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.Heightmap;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.gen.StructureAccessor;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import net.minecraft.world.gen.structure.Structure;
import net.minecraft.world.gen.structure.StructureType;

import java.util.Optional;

/**
 * The casino as a world structure (data/casino/worldgen): spawns on fairly flat ground in deserts, plains, savannas
 * and badlands; terrain is blended around it. Find one with /locate structure casino:casino.
 */
public class CasinoStructure extends Structure {
    public static final MapCodec<CasinoStructure> CODEC = createCodec(CasinoStructure::new);
    public static final StructureType<CasinoStructure> TYPE = Registry.register(Registries.STRUCTURE_TYPE, Identifier.of(Casino.ID, "casino"), () -> CODEC);
    public static final StructurePieceType PIECE = Registry.register(Registries.STRUCTURE_PIECE, Identifier.of(Casino.ID, "casino"), Piece::new);
    static final int MAX_SLOPE = 16;

    CasinoStructure(Config config) { super(config); }

    @Override
    protected Optional<StructurePosition> getStructurePosition(Context ctx) {
        ChunkPos cp = ctx.chunkPos();
        int x = cp.getCenterX(), z = cp.getCenterZ(), min = Integer.MAX_VALUE, max = Integer.MIN_VALUE;
        // sample the footprint: skip steep or watery spots rather than carving a mountain
        for (int dx = -20; dx <= 20; dx += 10)
            for (int dz = -12; dz <= 52; dz += 16) {
                int h = ctx.chunkGenerator().getHeightOnGround(x + dx, z + dz, Heightmap.Type.OCEAN_FLOOR_WG, ctx.world(), ctx.noiseConfig());
                min = Math.min(min, h);
                max = Math.max(max, h);
            }
        int sea = ctx.chunkGenerator().getSeaLevel();
        if (max - min > MAX_SLOPE || min < sea) return Optional.empty();
        Direction facing = Direction.Type.HORIZONTAL.random(ctx.random());
        BlockPos origin = new BlockPos(x, (min + max) / 2, z); // heights are the first air block: the floor replaces the ground below
        return Optional.of(new StructurePosition(origin, pieces -> pieces.addPiece(new Piece(origin, facing))));
    }

    @Override public StructureType<?> getType() { return TYPE; }

    static class Piece extends StructurePiece {
        final BlockPos origin;
        final Direction facing;

        Piece(BlockPos origin, Direction facing) {
            super(PIECE, 0, Build.bounds(origin, facing));
            this.origin = origin;
            this.facing = facing;
        }

        Piece(StructureContext ctx, NbtCompound nbt) {
            super(PIECE, nbt);
            origin = new BlockPos(nbt.getInt("OX"), nbt.getInt("OY"), nbt.getInt("OZ"));
            facing = Direction.fromHorizontal(nbt.getInt("Facing"));
        }

        @Override
        protected void writeNbt(StructureContext ctx, NbtCompound nbt) {
            nbt.putInt("OX", origin.getX());
            nbt.putInt("OY", origin.getY());
            nbt.putInt("OZ", origin.getZ());
            nbt.putInt("Facing", facing.getHorizontal());
        }

        @Override
        public void generate(StructureWorldAccess world, StructureAccessor accessor, ChunkGenerator gen, Random random, BlockBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
            new Build(world, origin, facing, chunkBox).build();
        }
    }
}
