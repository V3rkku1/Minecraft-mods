package dev.casino;

import net.minecraft.block.*;
import net.minecraft.item.Item;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Rarity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Builds a Las Vegas casino in front of you: neon facade with a glowing CASINO sign, red carpet, palm trees and
 * fountains outside; slot machines along both walls, roulette and blackjack tables, chandeliers and a bar inside.
 * Creative mode or operators only, and it asks for a second click because it replaces everything in its area.
 */
class Blueprint extends Item {
    static final int HALF = 18, BACK = 38, FRONT = 10, HEIGHT = 15;
    static final Map<UUID, Long> armed = new HashMap<>();

    Blueprint() { super(new Item.Settings().maxCount(1).rarity(Rarity.EPIC)); }

    @Override
    public ActionResult useOnBlock(ItemUsageContext ctx) {
        if (!(ctx.getPlayer() instanceof ServerPlayerEntity p) || !(ctx.getWorld() instanceof ServerWorld w)) return ActionResult.SUCCESS;
        if (!p.isCreative() && !p.hasPermissionLevel(2)) { Casino.say(p, "Only creative players or operators can build a casino."); return ActionResult.FAIL; }
        long now = w.getTime();
        Long at = armed.remove(p.getUuid());
        if (at == null || now - at > 200) {
            armed.put(p.getUuid(), now);
            p.sendMessage(Text.literal("Right click again within 10 seconds to build the casino here. It replaces everything in a "
                    + (HALF * 2 + 1) + " x " + (BACK + FRONT + 1) + " block area in front of you.").formatted(Formatting.GOLD), false);
            return ActionResult.SUCCESS;
        }
        new Builder(w, ctx.getBlockPos().up(), p.getHorizontalFacing()).build();
        w.playSound(null, p.getBlockPos(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundCategory.PLAYERS, 1, 1);
        p.sendMessage(Text.literal("Welcome to the Casino!").formatted(Formatting.GOLD, Formatting.BOLD), false);
        return ActionResult.SUCCESS;
    }

    /** Places blocks in the casino's own frame: x to the right, y up, z forward from the entrance. */
    static final class Builder {
        final ServerWorld w;
        final BlockPos origin;
        final Direction fwd, right;

        Builder(ServerWorld w, BlockPos origin, Direction facing) {
            this.w = w;
            this.origin = origin.offset(facing, FRONT);
            this.fwd = facing;
            this.right = facing.rotateYClockwise();
        }

        void set(int x, int y, int z, BlockState s) { w.setBlockState(origin.offset(right, x).offset(fwd, z).up(y), s, Block.NOTIFY_LISTENERS); }

        void fill(int x0, int y0, int z0, int x1, int y1, int z1, BlockState s) {
            for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) set(x, y, z, s);
        }

        static BlockState s(Block b) { return b.getDefaultState(); }

        static final BlockState[] NEON = {s(Blocks.PEARLESCENT_FROGLIGHT), s(Blocks.OCHRE_FROGLIGHT), s(Blocks.VERDANT_FROGLIGHT), s(Blocks.SEA_LANTERN)};
        // C A S I N O as 3x5 letters, top row first
        static final String[] FONT = {"111100100100111", "010101111101101", "111100111001111", "111010010010111", "101111111111101", "111101101101111"};

        void build() {
            final int W = 15, D = 36, H = 10;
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

            facade(W, H);
            plaza();
            inside(W, D);
        }

        void facade(int W, int H) {
            // raised sign board above the entrance with chasing-light border and CASINO letters
            fill(-13, H + 1, 0, 13, H + 5, 0, s(Blocks.BLACK_CONCRETE));
            for (int x = -13; x <= 13; x++) { set(x, H + 5, 0, NEON[Math.floorMod(x, 4)]); set(x, 4, -1, NEON[Math.floorMod(x + 1, 4)]); }
            for (int y = H + 1; y <= H + 5; y++) { set(-13, y, 0, NEON[y % 4]); set(13, y, 0, NEON[y % 4]); }
            fill(-12, 5, 0, 12, 9, 0, s(Blocks.BLACK_CONCRETE)); // plain backdrop so the letters read clearly
            for (int i = 0; i < FONT.length; i++) {
                String bits = FONT[i];
                int x0 = -11 + i * 4;
                for (int row = 0; row < 5; row++)
                    for (int col = 0; col < 3; col++)
                        if (bits.charAt(row * 3 + col) == '1') set(x0 + col, 9 - row, 0, s(Blocks.OCHRE_FROGLIGHT));
            }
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
            int h = 6;
            int lean = x > 0 ? -1 : 1; // trunks bend toward the casino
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

        void inside(int W, int D) {
            Direction toRight = right, toLeft = right.getOpposite(), toEntrance = fwd.getOpposite();
            BlockState stool = s(Blocks.RED_CARPET), seat = s(Blocks.DARK_OAK_FENCE);
            // rows of slot machines on both walls, each under its own neon light, with stools
            for (int z = 3; z <= D - 6; z += 2) {
                set(-W + 1, 0, z, Casino.SLOT_MACHINE.getDefaultState().with(HorizontalFacingBlock.FACING, toRight));
                set(W - 1, 0, z, Casino.SLOT_MACHINE.getDefaultState().with(HorizontalFacingBlock.FACING, toLeft));
                set(-W, 3, z, NEON[z % 4]);
                set(W, 3, z, NEON[(z + 1) % 4]);
                set(-W + 3, 0, z, seat); set(-W + 3, 1, z, stool);
                set(W - 3, 0, z, seat); set(W - 3, 1, z, stool);
            }
            // table pits: roulette in front, blackjack behind, gold-trimmed with stools around
            int[][] tables = {{-6, 10, Casino.ROULETTE}, {6, 10, Casino.ROULETTE}, {-6, 20, Casino.BLACKJACK}, {6, 20, Casino.BLACKJACK}};
            for (int[] t : tables) {
                Block b = t[2] == Casino.ROULETTE ? Casino.ROULETTE_TABLE : Casino.BLACKJACK_TABLE;
                for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++)
                    if (Math.abs(dx) == 3 || Math.abs(dz) == 3) set(t[0] + dx, -1, t[1] + dz, s(Blocks.GOLD_BLOCK));
                    else set(t[0] + dx, -1, t[1] + dz, s(Blocks.GREEN_WOOL));
                set(t[0], 0, t[1], b.getDefaultState().with(HorizontalFacingBlock.FACING, toEntrance));
                for (int[] o : new int[][]{{0, -2}, {-2, 0}, {2, 0}, {0, 2}}) { set(t[0] + o[0], 0, t[1] + o[1], seat); set(t[0] + o[0], 1, t[1] + o[1], stool); }
                chandelier(t[0], t[1]);
            }
            chandelier(0, 5);
            chandelier(0, 15);
            chandelier(0, 25);
            // bar along the back wall
            int bz = D - 4;
            for (int x = -9; x <= 9; x++) {
                set(x, 0, bz, s(Blocks.POLISHED_BLACKSTONE_BRICKS));
                set(x, 1, bz, s(Blocks.SMOOTH_QUARTZ_SLAB));
                if (x % 3 == 0) { set(x, 0, bz - 2, seat); set(x, 1, bz - 2, stool); }
                set(x, 0, D - 1, s(Blocks.BARREL));
                set(x, 1, D - 1, x % 2 == 0 ? s(Blocks.BOOKSHELF) : s(Blocks.BARREL));
                set(x, 3, D - 1, NEON[Math.floorMod(x, 4)]);
            }
            for (int x = -8; x <= 8; x += 4) set(x, 2, bz, s(Blocks.BREWING_STAND));
            // gold columns with lanterns on the floor
            for (int z = 8; z <= D - 8; z += 10)
                for (int x : new int[]{-10, 10}) {
                    fill(x, 0, z, x, 9, z, s(Blocks.GOLD_BLOCK));
                    set(x, 4, z - 1, Blocks.LANTERN.getDefaultState());
                }
            // welcome mat
            fill(-2, 0, 1, 2, 0, 2, s(Blocks.YELLOW_CARPET));
        }

        void chandelier(int x, int z) {
            set(x, 10, z, s(Blocks.GOLD_BLOCK));
            set(x, 9, z, s(Blocks.CHAIN));
            set(x, 8, z, s(Blocks.GOLD_BLOCK));
            for (int[] o : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                set(x + o[0], 8, z + o[1], s(Blocks.GOLD_BLOCK));
                set(x + o[0], 7, z + o[1], Blocks.LANTERN.getDefaultState().with(LanternBlock.HANGING, true));
            }
            set(x, 7, z, s(Blocks.END_ROD).with(net.minecraft.block.FacingBlock.FACING, Direction.DOWN));
        }
    }
}
