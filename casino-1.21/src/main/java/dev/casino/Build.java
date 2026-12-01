package dev.casino;

import net.minecraft.block.*;
import net.minecraft.block.entity.LootableContainerBlockEntity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.random.Random;
import net.minecraft.village.VillagerProfession;
import net.minecraft.world.StructureWorldAccess;

/**
 * Builds the Las Vegas casino in its own frame: x to the right, y up, z forward from the entrance (origin).
 * Used by the Casino Blueprint (all at once) and by world generation (one chunk at a time, limited to `clip`).
 */
final class Build {
    static final int HALF = 18, FRONT = 10, BACK = 51, HEIGHT = 15, TOWER_TOP = 46, FOUNDATION = 6;
    static final int W = 15, D = 36, H = 10; // main hall: half width, depth, wall height
    static final net.minecraft.registry.RegistryKey<net.minecraft.loot.LootTable> VAULT_LOOT = net.minecraft.registry.RegistryKey.of(net.minecraft.registry.RegistryKeys.LOOT_TABLE, Identifier.of(Casino.ID, "chests/vault"));

    final StructureWorldAccess w;
    final BlockPos origin;
    final Direction fwd, right;
    final BlockBox clip;

    Build(StructureWorldAccess w, BlockPos origin, Direction facing, BlockBox clip) {
        this.w = w;
        this.origin = origin;
        this.fwd = facing;
        this.right = facing.rotateYClockwise();
        this.clip = clip;
    }

    /** The whole casino's bounds in the world (for the world-gen piece). */
    static BlockBox bounds(BlockPos origin, Direction facing) {
        Direction r = facing.rotateYClockwise();
        return BlockBox.create(origin.offset(r, -HALF).offset(facing, -FRONT).down(FOUNDATION), origin.offset(r, HALF).offset(facing, BACK).up(TOWER_TOP));
    }

    BlockPos at(int x, int y, int z) { return origin.offset(right, x).offset(fwd, z).up(y); }

    boolean mine(BlockPos p) { return clip == null || clip.contains(p); }

    void set(int x, int y, int z, BlockState s) {
        BlockPos p = at(x, y, z);
        if (mine(p)) w.setBlockState(p, s, Block.NOTIFY_LISTENERS);
    }

    void fill(int x0, int y0, int z0, int x1, int y1, int z1, BlockState s) {
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) set(x, y, z, s);
    }

    /** Same answer for a position in every chunk (world-gen builds chunk by chunk, so no shared Random). */
    int hash(int x, int y, int z) { return (int) (MathHelper.hashCode(origin.getX() * 31 + x, y, origin.getZ() * 31 + z) & 0x7FFFFFFF); }

    static BlockState s(Block b) { return b.getDefaultState(); }

    static final BlockState[] NEON = {s(Blocks.PEARLESCENT_FROGLIGHT), s(Blocks.OCHRE_FROGLIGHT), s(Blocks.VERDANT_FROGLIGHT), s(Blocks.SEA_LANTERN)};
    // C A S I N O as 3x5 letters, top row first
    static final String[] FONT = {"111100100100111", "010101111101101", "111100111001111", "111010010010111", "101111111111101", "111101101101111"};

    void build() {
        fill(-HALF, -FOUNDATION, -FRONT, HALF, -2, BACK, s(Blocks.STONE_BRICKS));
        fill(-HALF, 0, -FRONT, HALF, HEIGHT, BACK, s(Blocks.AIR));
        // ground: quartz plaza outside, Vegas carpet inside
        fill(-HALF, -1, -FRONT, HALF, -1, BACK, s(Blocks.SMOOTH_QUARTZ));
        for (int x = -W + 1; x < W; x++)
            for (int z = 1; z < D; z++)
                set(x, -1, z, s(Math.floorMod(x + z, 6) == 0 || Math.floorMod(x - z, 6) == 0 ? Blocks.YELLOW_WOOL : (x + z) % 2 == 0 ? Blocks.RED_WOOL : Blocks.RED_TERRACOTTA));
        // walls with gold pillars and a gold cornice
        for (int y = 0; y <= H; y++) {
            for (int z = 0; z <= D; z++) {
                BlockState wall = s(z % 6 == 0 ? Blocks.GOLD_BLOCK : Blocks.BLACK_CONCRETE);
                set(-W, y, z, wall);
                set(W, y, z, wall);
            }
            for (int x = -W; x <= W; x++) {
                set(x, y, 0, s(x % 6 == 0 ? Blocks.GOLD_BLOCK : Blocks.BLACK_CONCRETE));
                set(x, y, D, s(Blocks.BLACK_CONCRETE));
            }
        }
        fill(-W, H + 1, 0, W, H + 1, D, s(Blocks.BLACK_CONCRETE)); // roof
        for (int x = -W + 2; x < W; x += 4) for (int z = 3; z < D; z += 4) set(x, H + 1, z, s(Blocks.GLOWSTONE)); // ceiling lights
        for (int z = 0; z <= D; z++) { set(-W, H, z, s(Blocks.GOLD_BLOCK)); set(W, H, z, s(Blocks.GOLD_BLOCK)); }
        for (int x = -W; x <= W; x++) set(x, H, 0, s(Blocks.GOLD_BLOCK));
        // neon strips along the outside walls
        for (int z = 1; z < D; z++) { set(-W, 8, z, NEON[z % 4]); set(W, 8, z, NEON[z % 4]); set(-W, 2, z, NEON[(z + 2) % 4]); set(W, 2, z, NEON[(z + 2) % 4]); }

        facade();
        plaza();
        inside();
        tower();
        pool();
        garden();
    }

    void facade() {
        // raised sign board above the entrance with chasing-light border and CASINO letters
        fill(-13, H + 1, 0, 13, H + 5, 0, s(Blocks.BLACK_CONCRETE));
        for (int x = -13; x <= 13; x++) { set(x, H + 5, 0, NEON[Math.floorMod(x, 4)]); set(x, 4, -1, NEON[Math.floorMod(x + 1, 4)]); }
        for (int y = H + 1; y <= H + 5; y++) { set(-13, y, 0, NEON[y % 4]); set(13, y, 0, NEON[y % 4]); }
        fill(-12, 5, 0, 12, 9, 0, s(Blocks.BLACK_CONCRETE)); // plain backdrop so the letters read clearly
        for (int i = 0; i < FONT.length; i++)
            for (int row = 0; row < 5; row++)
                for (int col = 0; col < 3; col++)
                    if (FONT[i].charAt(row * 3 + col) == '1') set(-11 + i * 4 + col, 9 - row, 0, s(Blocks.OCHRE_FROGLIGHT));
        for (int x = -11; x <= 11; x += 2) set(x, H + 3, 0, s(Blocks.SHROOMLIGHT)); // marquee bulbs above the name
        // entrance: 5 wide, gold frame, glowing canopy
        fill(-2, 0, 0, 2, 3, 0, s(Blocks.AIR));
        for (int y = 0; y <= 4; y++) { set(-3, y, 0, s(Blocks.GOLD_BLOCK)); set(3, y, 0, s(Blocks.GOLD_BLOCK)); }
        fill(-3, 4, 0, 3, 4, 0, s(Blocks.GOLD_BLOCK));
        fill(-5, 4, -4, 5, 4, -1, s(Blocks.SMOOTH_QUARTZ_SLAB));
        for (int x = -5; x <= 5; x += 2) set(x, 4, -4, s(Blocks.SEA_LANTERN));
        for (int y = 0; y < 4; y++) { set(-5, y, -4, s(Blocks.GOLD_BLOCK)); set(5, y, -4, s(Blocks.GOLD_BLOCK)); }
    }

    void plaza() {
        for (int z = -FRONT; z <= 0; z++) for (int x = -2; x <= 2; x++) set(x, 0, z, s(Blocks.RED_CARPET));
        for (int z = -FRONT; z <= -1; z++) { set(-3, -1, z, s(Blocks.GOLD_BLOCK)); set(3, -1, z, s(Blocks.GOLD_BLOCK)); }
        for (int z = -9; z <= -5; z += 4) for (int x : new int[]{-4, 4}) { // lamp posts
            fill(x, 0, z, x, 2, z, s(Blocks.POLISHED_BLACKSTONE_WALL));
            set(x, 3, z, s(Blocks.PEARLESCENT_FROGLIGHT));
        }
        for (int x : new int[]{-17, 17}) { palm(x, -8); palm(x, -2); } // beside the building, not in front of the sign
        for (int x : new int[]{-12, 12}) fountain(x, -6);
    }

    void palm(int x, int z) {
        int h = 6, lean = x > 0 ? -1 : 1; // trunks bend toward the casino
        for (int y = 0; y < h; y++) set(x + (y > 3 ? lean : 0), y, z, s(Blocks.JUNGLE_LOG));
        int tx = x + lean;
        BlockState leaf = Blocks.JUNGLE_LEAVES.getDefaultState().with(LeavesBlock.PERSISTENT, true);
        set(tx, h, z, leaf);
        for (int d = 1; d <= 3; d++) {
            int y = h - (d == 3 ? 1 : 0);
            set(tx + d, y, z, leaf); set(tx - d, y, z, leaf); set(tx, y, z + d, leaf); set(tx, y, z - d, leaf);
        }
    }

    void fountain(int cx, int cz) {
        for (int dx = -2; dx <= 2; dx++)
            for (int dz = -2; dz <= 2; dz++) {
                boolean rim = Math.abs(dx) == 2 || Math.abs(dz) == 2;
                set(cx + dx, 0, cz + dz, rim ? s(Blocks.QUARTZ_BRICKS) : s(Blocks.WATER));
                if (!rim) set(cx + dx, -1, cz + dz, s(Blocks.SEA_LANTERN)); // glowing pool
            }
        set(cx, 0, cz, s(Blocks.QUARTZ_PILLAR));
        set(cx, 1, cz, s(Blocks.GOLD_BLOCK));
        set(cx, 2, cz, s(Blocks.OCHRE_FROGLIGHT));
    }

    void inside() {
        Direction toRight = right, toLeft = right.getOpposite(), toEntrance = fwd.getOpposite();
        BlockState stool = s(Blocks.RED_CARPET), seat = s(Blocks.DARK_OAK_FENCE);
        // rows of slot machines on both walls, each under its own neon light, with stools
        for (int z = 3; z <= D - 8; z += 2) {
            set(-W + 1, 0, z, Casino.SLOT_MACHINE.getDefaultState().with(HorizontalFacingBlock.FACING, toRight));
            set(W - 1, 0, z, Casino.SLOT_MACHINE.getDefaultState().with(HorizontalFacingBlock.FACING, toLeft));
            set(-W, 3, z, NEON[z % 4]);
            set(W, 3, z, NEON[(z + 1) % 4]);
            set(-W + 3, 0, z, seat); set(-W + 3, 1, z, stool);
            set(W - 3, 0, z, seat); set(W - 3, 1, z, stool);
        }
        // high-limit slot island, back to back, under a neon canopy
        for (int x = -6; x <= 6; x += 2) {
            set(x, 0, 25, Casino.SLOT_MACHINE.getDefaultState().with(HorizontalFacingBlock.FACING, toEntrance));
            set(x, 0, 26, Casino.SLOT_MACHINE.getDefaultState().with(HorizontalFacingBlock.FACING, fwd));
        }
        for (int x = -7; x <= 7; x++) { set(x, 3, 25, NEON[Math.floorMod(x, 4)]); set(x, 3, 26, NEON[Math.floorMod(x + 2, 4)]); }
        fill(-7, 0, 25, -7, 2, 26, s(Blocks.GOLD_BLOCK));
        fill(7, 0, 25, 7, 2, 26, s(Blocks.GOLD_BLOCK));
        // table pits: roulette in front, blackjack behind, gold-trimmed, stools on three sides and a dealer on the fourth
        int[][] tables = {{-6, 9, Casino.ROULETTE}, {6, 9, Casino.ROULETTE}, {-6, 18, Casino.BLACKJACK}, {6, 18, Casino.BLACKJACK}};
        for (int[] t : tables) {
            Block b = t[2] == Casino.ROULETTE ? Casino.ROULETTE_TABLE : Casino.BLACKJACK_TABLE;
            for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++)
                set(t[0] + dx, -1, t[1] + dz, s(Math.abs(dx) == 3 || Math.abs(dz) == 3 ? Blocks.GOLD_BLOCK : Blocks.GREEN_WOOL));
            set(t[0], 0, t[1], b.getDefaultState().with(HorizontalFacingBlock.FACING, toEntrance));
            for (int[] o : new int[][]{{0, -2}, {-2, 0}, {2, 0}}) { set(t[0] + o[0], 0, t[1] + o[1], seat); set(t[0] + o[0], 1, t[1] + o[1], stool); }
            staff(t[0], t[1] + 1, toEntrance, t[2] == Casino.ROULETTE ? "Croupier" : "Dealer");
            chandelier(t[0], t[1]);
        }
        chandelier(0, 4);
        chandelier(0, 13);
        chandelier(0, 21);
        // bar along the back wall, with a bartender
        int bz = D - 4;
        for (int x = -8; x <= 8; x++) {
            set(x, 0, bz, s(Blocks.POLISHED_BLACKSTONE_BRICKS));
            set(x, 1, bz, s(Blocks.SMOOTH_QUARTZ_SLAB));
            if (x % 3 == 0) { set(x, 0, bz - 2, seat); set(x, 1, bz - 2, stool); }
            set(x, 0, D - 1, s(Blocks.BARREL));
            set(x, 1, D - 1, x % 2 == 0 ? s(Blocks.BOOKSHELF) : s(Blocks.BARREL));
            set(x, 3, D - 1, NEON[Math.floorMod(x, 4)]);
        }
        for (int x = -8; x <= 8; x += 4) set(x, 2, bz, s(Blocks.BREWING_STAND));
        staff(0, D - 2, toEntrance, "Bartender");
        cashier(toEntrance);
        vault(toEntrance);
        // gold columns with lanterns
        for (int z = 6; z <= D - 8; z += 10)
            for (int x : new int[]{-10, 10}) {
                fill(x, 0, z, x, 9, z, s(Blocks.GOLD_BLOCK));
                set(x, 4, z - 1, Blocks.LANTERN.getDefaultState());
            }
        fill(-2, 0, 1, 2, 0, 2, s(Blocks.YELLOW_CARPET)); // welcome mat
    }

    /** Cashier's cage in the back left corner: iron bars, a counter window, and a cashier behind it. */
    void cashier(Direction toEntrance) {
        BlockState bars = s(Blocks.IRON_BARS);
        for (int y = 0; y <= 3; y++) {
            for (int x = -W + 1; x <= -10; x++) set(x, y, D - 5, bars);
            for (int z = D - 5; z < D; z++) set(-10, y, z, bars);
        }
        for (int x = -13; x <= -11; x++) { set(x, 0, D - 5, s(Blocks.POLISHED_BLACKSTONE_BRICKS)); set(x, 1, D - 5, s(Blocks.AIR)); } // counter window
        set(-12, 1, D - 5, s(Blocks.SMOOTH_QUARTZ_SLAB));
        fill(-W + 1, -1, D - 4, -11, -1, D - 1, s(Blocks.DARK_OAK_PLANKS));
        set(-13, 0, D - 1, s(Blocks.LECTERN));
        staff(-12, D - 3, toEntrance, "Cashier");
    }

    /** VIP vault in the back right corner: gold everywhere and two chests of loot. */
    void vault(Direction toEntrance) {
        for (int y = 0; y <= 3; y++) {
            for (int x = 10; x <= W - 1; x++) set(x, y, D - 5, s(Blocks.IRON_BLOCK));
            for (int z = D - 5; z < D; z++) set(10, y, z, s(Blocks.IRON_BLOCK));
        }
        fill(10, 0, D - 3, 10, 1, D - 3, s(Blocks.AIR)); // doorway
        fill(11, -1, D - 4, W - 1, -1, D - 1, s(Blocks.GOLD_BLOCK));
        fill(11, 4, D - 4, W - 1, 4, D - 1, s(Blocks.GOLD_BLOCK));
        set(12, 4, D - 3, s(Blocks.GLOWSTONE)); set(W - 1, 4, D - 2, s(Blocks.GLOWSTONE));
        set(W - 1, 0, D - 1, s(Blocks.GOLD_BLOCK)); set(W - 1, 1, D - 1, s(Blocks.GOLD_BLOCK)); set(W - 1, 0, D - 4, s(Blocks.EMERALD_BLOCK));
        for (int z : new int[]{D - 2, D - 3}) {
            set(W - 1, 0, z, Blocks.CHEST.getDefaultState().with(ChestBlock.FACING, right.getOpposite()));
            BlockPos p = at(W - 1, 0, z);
            if (mine(p) && w.getBlockEntity(p) instanceof LootableContainerBlockEntity be) be.setLootTable(VAULT_LOOT, hash(W - 1, 0, z));
        }
        for (int y = 0; y <= 1; y++) { set(9, y, D - 4, s(Blocks.GOLD_BLOCK)); set(9, y, D - 2, s(Blocks.GOLD_BLOCK)); } // door frame
    }

    /** A villager who works here: stays put and can't be hurt. */
    void staff(int x, int z, Direction facing, String job) {
        BlockPos p = at(x, 0, z);
        if (!mine(p)) return;
        VillagerEntity v = EntityType.VILLAGER.create(w.toServerWorld());
        if (v == null) return;
        v.setVillagerData(v.getVillagerData().withProfession(job.equals("Bartender") ? VillagerProfession.BUTCHER : VillagerProfession.CLERIC));
        v.refreshPositionAndAngles(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, facing.asRotation(), 0);
        v.setHeadYaw(facing.asRotation());
        v.setBodyYaw(facing.asRotation());
        v.setAiDisabled(true);
        v.setInvulnerable(true);
        v.setPersistent();
        v.setCustomName(Text.literal(job).formatted(Formatting.GOLD));
        w.spawnEntityAndPassengers(v);
    }

    /** Hotel tower behind the casino: glass and gold, windows lit at random, a glowing crown and spire. */
    void tower() {
        int x0 = -7, x1 = 7, z0 = 39, z1 = 49, top = 40;
        for (int y = 0; y <= top; y++)
            for (int x = x0; x <= x1; x++)
                for (int z = z0; z <= z1; z++) {
                    boolean edgeX = x == x0 || x == x1, edgeZ = z == z0 || z == z1;
                    if (!edgeX && !edgeZ) continue;
                    BlockState s;
                    if (edgeX && edgeZ) s = s(Blocks.GOLD_BLOCK);
                    else if (y % 4 == 0) s = s(Blocks.SMOOTH_QUARTZ);
                    else if ((edgeX ? z : x) % 3 == 0) s = s(Blocks.BLACK_CONCRETE); // mullions
                    else s = hash(x, y / 4, z) % 5 < 2 ? s(Blocks.GLOWSTONE) : s(Blocks.BLACK_STAINED_GLASS);
                    set(x, y, z, s);
                }
        fill(x0 + 1, 0, z0 + 1, x1 - 1, 0, z1 - 1, s(Blocks.SMOOTH_QUARTZ)); // ground floor
        fill(-1, 0, z0, 1, 2, z0, s(Blocks.AIR)); // lobby door facing the casino
        // crown: stepped gold with a neon band and a spire
        for (int i = 0; i < 3; i++) {
            int y = top + 1 + i;
            for (int x = x0 + i; x <= x1 - i; x++) { set(x, y, z0 + i, s(Blocks.GOLD_BLOCK)); set(x, y, z1 - i, s(Blocks.GOLD_BLOCK)); }
            for (int z = z0 + i; z <= z1 - i; z++) { set(x0 + i, y, z, s(Blocks.GOLD_BLOCK)); set(x1 - i, y, z, s(Blocks.GOLD_BLOCK)); }
        }
        for (int x = x0; x <= x1; x++) { set(x, top, z0, NEON[Math.floorMod(x, 4)]); set(x, top, z1, NEON[Math.floorMod(x, 4)]); }
        fill(x0 + 3, top + 3, z0 + 3, x1 - 3, top + 3, z1 - 3, s(Blocks.SEA_LANTERN));
        set(0, top + 4, (z0 + z1) / 2, s(Blocks.GOLD_BLOCK));
        set(0, top + 5, (z0 + z1) / 2, s(Blocks.END_ROD));
    }

    /** Pool deck to the left of the tower: glowing pool, loungers and umbrellas. */
    void pool() {
        for (int x = -16; x <= -10; x++)
            for (int z = 39; z <= 49; z++) {
                boolean rim = x == -16 || x == -10 || z == 39 || z == 49;
                set(x, -1, z, rim ? s(Blocks.QUARTZ_BRICKS) : s(Blocks.SEA_LANTERN));
                set(x, 0, z, rim ? s(Blocks.SMOOTH_QUARTZ_SLAB) : s(Blocks.WATER));
            }
        for (int z = 40; z <= 48; z += 3) { set(-17, 0, z, s(Blocks.WHITE_CARPET)); set(-17, 0, z + 1, s(Blocks.WHITE_CARPET)); }
        for (int z : new int[]{41, 47}) {
            fill(-9, 0, z, -9, 1, z, s(Blocks.OAK_FENCE));
            fill(-10, 2, z - 1, -8, 2, z + 1, s(Blocks.RED_WOOL));
        }
    }

    /** Palm garden with path lights to the right of the tower. */
    void garden() {
        fill(9, -1, 38, HALF, -1, BACK, s(Blocks.GRASS_BLOCK));
        for (int z = 39; z <= 49; z++) set(12, -1, z, s(Blocks.SMOOTH_QUARTZ));
        for (int z = 40; z <= 48; z += 4) { set(11, 0, z, s(Blocks.PEARLESCENT_FROGLIGHT)); set(13, 0, z, s(Blocks.PEARLESCENT_FROGLIGHT)); }
        palm(16, 41);
        palm(16, 47);
        palm(14, 44);
    }

    void chandelier(int x, int z) {
        set(x, 10, z, s(Blocks.GOLD_BLOCK));
        set(x, 9, z, s(Blocks.CHAIN));
        set(x, 8, z, s(Blocks.GOLD_BLOCK));
        for (int[] o : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            set(x + o[0], 8, z + o[1], s(Blocks.GOLD_BLOCK));
            set(x + o[0], 7, z + o[1], Blocks.LANTERN.getDefaultState().with(LanternBlock.HANGING, true));
        }
        set(x, 7, z, s(Blocks.END_ROD).with(FacingBlock.FACING, Direction.DOWN));
    }
}
