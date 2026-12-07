package dev.homemenu;

import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.DiffuseLighting;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.DefaultSkinHelper;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtHelper;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.Registries;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.sound.MusicSound;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.random.Random;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.List;

/**
 * The 3D lobby behind the main menu: a vanilla village house (read from the game's own structure files) on a patch
 * of ground, with the player standing in front of its door. The camera slowly sways and follows the mouse.
 * Skipped: scenes captured from your own worlds (PolyPlus does that; it needs a world recorder).
 */
public final class Lobby {
    record Scene(String name, String house, Block ground, Block[] plants, RegistryEntry<SoundEvent> music) {}
    record Placed(BlockPos pos, BlockState state) {}

    public static final List<Scene> SCENES = List.of(
        new Scene("Plains", "plains/houses/plains_small_house_1", Blocks.GRASS_BLOCK, new Block[]{Blocks.GRASS, Blocks.DANDELION, Blocks.POPPY}, SoundEvents.MUSIC_OVERWORLD_MEADOW),
        new Scene("Taiga", "taiga/houses/taiga_small_house_1", Blocks.PODZOL, new Block[]{Blocks.FERN, Blocks.GRASS}, SoundEvents.MUSIC_OVERWORLD_OLD_GROWTH_TAIGA),
        new Scene("Desert", "desert/houses/desert_small_house_1", Blocks.SAND, new Block[]{Blocks.DEAD_BUSH}, SoundEvents.MUSIC_OVERWORLD_DESERT),
        new Scene("Snowy", "snowy/houses/snowy_small_house_1", Blocks.SNOW_BLOCK, new Block[0], SoundEvents.MUSIC_OVERWORLD_SNOWY_SLOPES),
        new Scene("Savanna", "savanna/houses/savanna_small_house_1", Blocks.GRASS_BLOCK, new Block[]{Blocks.GRASS}, SoundEvents.MUSIC_OVERWORLD_MEADOW));
    public static int scene = (int) (System.currentTimeMillis() / 1000 % 5); // a different one most launches
    static int built = -1;
    static List<Placed> blocks = List.of();
    static float facing; // degrees that turn the door side toward the camera
    static PlayerEntityModel<?> model;

    public static MusicSound music() { return new MusicSound(SCENES.get(scene).music(), 20, 600, true); }

    public static void next() { scene = (scene + 1) % SCENES.size(); }

    /** Builds scene block positions with the player's feet at (0, 0, 0). */
    static void build() {
        built = scene;
        Scene s = SCENES.get(scene);
        var out = new ArrayList<Placed>();
        var lookup = Registries.BLOCK.getReadOnlyWrapper();
        try (var in = Lobby.class.getClassLoader().getResourceAsStream("data/minecraft/structures/village/" + s.house() + ".nbt")) {
            NbtCompound nbt = NbtIo.readCompressed(in);
            NbtList size = nbt.getList("size", NbtElement.INT_TYPE), palette = nbt.getList("palette", NbtElement.COMPOUND_TYPE);
            int w = size.getInt(0), d = size.getInt(2);
            var states = new BlockState[palette.size()];
            for (int i = 0; i < states.length; i++) states[i] = NbtHelper.toBlockState(lookup, palette.getCompound(i));
            var house = new ArrayList<Placed>();
            BlockPos door = null;
            for (NbtElement e : nbt.getList("blocks", NbtElement.COMPOUND_TYPE)) {
                NbtCompound b = (NbtCompound) e;
                NbtList p = b.getList("pos", NbtElement.INT_TYPE);
                BlockState st = states[b.getInt("state")];
                if (st.isAir() || st.isOf(Blocks.STRUCTURE_VOID) || st.isOf(Blocks.JIGSAW)) continue;
                BlockPos pos = new BlockPos(p.getInt(0), p.getInt(1) - 1, p.getInt(2)); // layer 0 is the foundation, set into the ground
                if (door == null && Registries.BLOCK.getId(st.getBlock()).getPath().endsWith("_door")) door = pos;
                house.add(new Placed(pos, st));
            }
            if (door == null) door = new BlockPos(w / 2, 0, 0);
            // Step out of the door on the house side it is closest to.
            int[] dist = {door.getZ(), d - 1 - door.getZ(), door.getX(), w - 1 - door.getX()};
            int side = 0;
            for (int i = 1; i < 4; i++) if (dist[i] < dist[side]) side = i;
            int nx = side == 2 ? -1 : side == 3 ? 1 : 0, nz = side == 0 ? -1 : side == 1 ? 1 : 0;
            facing = side == 0 ? 0 : side == 1 ? 180 : side == 2 ? -90 : 90;
            BlockPos feet = door.add(nx * 3, 0, nz * 3).withY(0);
            var occupied = new java.util.HashSet<BlockPos>();
            for (Placed pl : house) { out.add(new Placed(pl.pos().subtract(feet), pl.state())); if (pl.pos().getY() == -1) occupied.add(pl.pos().withY(0)); } // only the foundation replaces ground, not roof overhangs
            // Ground patch around the house, with a few plants away from the house and the player.
            Random rnd = Random.create(scene);
            for (int x = -5; x < w + 5; x++) for (int z = -5; z < d + 5; z++) {
                BlockPos col = new BlockPos(x, 0, z);
                if (occupied.contains(col)) continue;
                out.add(new Placed(col.add(0, -1, 0).subtract(feet), s.ground().getDefaultState()));
                if (s.plants().length > 0 && rnd.nextFloat() < 0.12f && col.getManhattanDistance(feet) > 2)
                    out.add(new Placed(col.subtract(feet), s.plants()[rnd.nextInt(s.plants().length)].getDefaultState()));
            }
        } catch (Exception e) {
            HomeMenu.LOG.warn("Lobby scene {} failed to load", s.house(), e);
        }
        blocks = out;
    }

    /** cx, feetY = where the feet stand on screen; scale = pixels per block. */
    public static void render(DrawContext c, int cx, int feetY, float scale, int mx, int my) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (built != scene) build();
        var profile = mc.getSession().getProfile();
        Identifier skin = mc.getSkinProvider().loadSkin(profile);
        if (model == null) {
            var tex = mc.getSkinProvider().getTextures(profile).get(MinecraftProfileTexture.Type.SKIN);
            boolean slim = tex != null ? "slim".equals(tex.getMetadata("model")) : "slim".equals(DefaultSkinHelper.getModel(profile.getId()));
            model = new PlayerEntityModel<>(mc.getEntityModelLoader().getModelPart(slim ? EntityModelLayers.PLAYER_SLIM : EntityModelLayers.PLAYER), slim);
        }
        float t = (Util.getMeasuringTimeMs() % 1_000_000L) / 50f; // ticks
        float lookX = (float) Math.atan((mx - cx) / 120f), lookY = (float) Math.atan((my - (feetY - scale * 1.6f)) / 120f);

        MatrixStack m = c.getMatrices();
        m.push();
        m.translate(cx, feetY, 0);
        m.scale(scale, scale, -scale * 0.2f); // flattened depth keeps the whole scene inside the GUI depth range
        m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(180)); // now y up, like an entity renderer
        m.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-20)); // camera above, looking down
        float orbit = lookX * 12 + MathHelper.sin(t * 0.004f) * 15 - 25;
        m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(orbit));
        DiffuseLighting.method_34742();
        var consumers = c.getVertexConsumers();

        m.push();
        m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(facing));
        for (Placed p : blocks) {
            m.push();
            m.translate(p.pos().getX() - 0.5, p.pos().getY(), p.pos().getZ() - 0.5);
            mc.getBlockRenderManager().renderBlockAsEntity(p.state(), m, consumers, LightmapTextureManager.MAX_LIGHT_COORDINATE, OverlayTexture.DEFAULT_UV);
            m.pop();
        }
        m.pop();

        // Player (same transform as LivingEntityRenderer), turned back toward the camera.
        m.push();
        m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-orbit * 0.6f));
        m.scale(-1, -1, 1);
        m.translate(0, -1.501, 0);
        model.child = false;
        model.sneaking = false;
        model.head.yaw = lookX * 0.6f;
        model.head.pitch = lookY * 0.5f;
        model.hat.copyTransform(model.head);
        model.body.yaw = 0;
        float sway = MathHelper.cos(t * 0.09f) * 0.05f + 0.05f, swing = MathHelper.sin(t * 0.067f) * 0.05f;
        model.rightArm.pitch = swing; model.rightArm.roll = sway; model.rightArm.yaw = 0;
        model.leftArm.pitch = -swing; model.leftArm.roll = -sway; model.leftArm.yaw = 0;
        model.rightLeg.pitch = 0; model.leftLeg.pitch = 0;
        model.rightSleeve.copyTransform(model.rightArm); model.leftSleeve.copyTransform(model.leftArm);
        model.rightPants.copyTransform(model.rightLeg); model.leftPants.copyTransform(model.leftLeg);
        model.jacket.copyTransform(model.body);
        model.render(m, consumers.getBuffer(model.getLayer(skin)), LightmapTextureManager.MAX_LIGHT_COORDINATE, OverlayTexture.DEFAULT_UV, 1, 1, 1, 1);
        m.pop();

        c.draw();
        DiffuseLighting.enableGuiDepthLighting();
        m.pop();
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, MinecraftClient.IS_SYSTEM_MAC); // panels drawn later must not hide behind the scene
    }
}
