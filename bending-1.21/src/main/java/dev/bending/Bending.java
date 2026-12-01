package dev.bending;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.tag.DamageTypeTags;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.world.PersistentState;

import java.util.*;

import static net.minecraft.server.command.CommandManager.literal;

public class Bending implements ModInitializer {
    static final String ID = "bending";
    static final int NONE = -1, WATER = 0, EARTH = 1, FIRE = 2, AIR = 3, AVATAR = 4;
    // Shared with the client (HUD). Row = element, column = ability slot.
    public static final String[] ELEMENTS = {"Water", "Earth", "Fire", "Air"};
    public static final int[] COLORS = {0x3FA9FF, 0x6FCF4A, 0xFF5A1F, 0xE8F4FF};
    public static final String[][] NAMES = {
            {"Water Whip", "Ice Spikes", "Water Spout", "Healing Waters", "Tidal Wave", "Bloodbending"},
            {"Rock Throw", "Earth Wall", "Earth Pillar", "Earthquake", "Earth Armor", "Meteor"},
            {"Fire Blast", "Flamethrower", "Fire Jets", "Blazing Ring", "Lightning", "Combustion"},
            {"Air Blast", "Air Scooter", "Glider", "Air Shield", "Tornado", "Hurricane"}};
    public static final String[][] PASSIVES = {
            {"Needs water nearby, rain, or a water bottle", "Breathe and swim fast underwater", "Stronger at night, strongest at full moon"},
            {"Seismic sense: sneak to see what walks", "Resistance while on the ground", "Haste"},
            {"Punch to throw fire", "Immune to fire and lava", "Stronger by day, weaker at night"},
            {"Punch to air swipe", "No fall damage, double jump", "Speed and Jump Boost"}};
    static final int[][] COOLDOWN = {
            {20, 60, 200, 300, 160, 600},
            {20, 100, 80, 140, 600, 500},
            {16, 120, 80, 140, 260, 500},
            {16, 160, 60, 240, 300, 600}};

    // Mastery: every successful move gives XP (ultimates 3). Levels make moves hit harder, reach further, grow bigger,
    // recharge faster, and unlock the stronger moves. Shared with the client HUD.
    public static final int MAX_LEVEL = 10;
    public static final int[] UNLOCK = {0, 0, 0, 1, 2, 4}; // mastery level each slot needs
    public static int need(int level) { return 5 * level * (level + 1); } // total XP for a level: 10, 30, 60, 100, 150...
    public static int levelFor(int xp) { int l = 0; while (l < MAX_LEVEL && xp >= need(l + 1)) l++; return l; }

    // Packets carry raw bytes written/read with PacketByteBuf, like the 1.20.1 version; 1.21 needs a payload type per id.
    public record Raw(CustomPayload.Id<Raw> id, byte[] data) implements CustomPayload {
        public PacketByteBuf buf() { return new PacketByteBuf(io.netty.buffer.Unpooled.wrappedBuffer(data)); }
        @Override public Id<Raw> getId() { return id; }
        public static Raw of(Id<Raw> id, PacketByteBuf b) { byte[] d = new byte[b.readableBytes()]; b.readBytes(d); return new Raw(id, d); }
    }

    static CustomPayload.Id<Raw> packet(String name, boolean toServer) {
        CustomPayload.Id<Raw> id = new CustomPayload.Id<>(Identifier.of(ID, name));
        PacketCodec<PacketByteBuf, Raw> codec = PacketCodec.of((v, b) -> b.writeBytes(v.data()), b -> Raw.of(id, b));
        (toServer ? PayloadTypeRegistry.playC2S() : PayloadTypeRegistry.playS2C()).register(id, codec);
        return id;
    }

    static final CustomPayload.Id<Raw> CAST = packet("cast", true), JUMP = packet("jump", true), PUNCH = packet("punch", true), SWITCH = packet("switch", true);
    public static final CustomPayload.Id<Raw> SYNC = packet("sync", false), COOL = packet("cool", false), FX = packet("fx", false);

    interface Handler { void run(MinecraftServer s, ServerPlayerEntity p, PacketByteBuf buf); }

    static void on(CustomPayload.Id<Raw> id, Handler h) { ServerPlayNetworking.registerGlobalReceiver(id, (pl, ctx) -> h.run(ctx.server(), ctx.player(), pl.buf())); }

    static void send(ServerPlayerEntity p, CustomPayload.Id<Raw> id, PacketByteBuf buf) { ServerPlayNetworking.send(p, Raw.of(id, buf)); }
    static final String TEMP_TAG = "bending_temp"; // display entities we spawn; removed if a chunk saved them mid-animation

    static MinecraftServer server;
    static final Map<UUID, long[]> ready = new HashMap<>();
    static final Map<UUID, Long> safeFall = new HashMap<>();
    static final Map<UUID, Integer> active = new HashMap<>(); // the element an Avatar is bending right now

    /** One step of an animation, called every tick with its age. Return false when finished. */
    interface Step { boolean run(int age); }
    static final class Task { final Step step; int age; Task(Step s) { step = s; } }
    static List<Task> tasks = new ArrayList<>();
    static void every(Step s) { tasks.add(new Task(s)); }
    static void later(int ticks, Runnable r) { every(a -> { if (a < ticks) return true; r.run(); return false; }); }

    record TempBlock(ServerWorld w, BlockPos pos, BlockState state, BlockState original) {} // state = what we put there
    static final Set<TempBlock> temps = new HashSet<>();

    @Override
    public void onInitialize() {
        Boss.register();
        Scroll.register();
        ServerLifecycleEvents.SERVER_STARTED.register(s -> server = s);
        ServerLifecycleEvents.SERVER_STOPPING.register(s -> {
            tasks.clear();
            List.copyOf(temps).forEach(Bending::unplace);
            // Cooldowns hold world times: another world (or a single-player reload) has a different clock.
            ready.clear(); safeFall.clear(); active.clear(); Earth.held.clear(); Air.swipeReady.clear(); Water.held.clear(); Fire.punchReady.clear();
        });
        // ENTITY_LOAD also fires on spawn, so only discard tagged entities that aren't live animations (= loaded from a saved chunk).
        ServerEntityEvents.ENTITY_LOAD.register((e, w) -> { if (e.getCommandTags().contains(TEMP_TAG) && !Fx.live.contains(e)) e.discard(); });
        ServerTickEvents.END_SERVER_TICK.register(s -> {
            List<Task> now = tasks;
            tasks = new ArrayList<>();
            for (Task t : now) {
                try { if (t.step.run(t.age++)) tasks.add(t); }
                catch (RuntimeException ex) { org.slf4j.LoggerFactory.getLogger(ID).error("Bending ability failed", ex); } // drop it, keep the server up
            }
            if (s.getTicks() % 10 == 0) for (ServerPlayerEntity p : s.getPlayerManager().getPlayerList()) passives(p);
            if (s.getTicks() % Boss.CHECK_TICKS == 0) for (ServerPlayerEntity p : s.getPlayerManager().getPlayerList()) Boss.spawnCheck(p);
        });

        ServerPlayConnectionEvents.JOIN.register((h, sender, s) -> {
            sync(h.player);
            if (chosen(h.player) == NONE) h.player.sendMessage(Text.literal("To learn bending, defeat the Water Queen (oceans, beaches, rivers), Earth Lord (forests, taiga, jungle), "
                    + "Fire Lord (desert, badlands, savanna) or Air Monk (mountains). Craft its essence into a scroll.").formatted(Formatting.GOLD), false);
        });
        on(CAST, (s, p, buf) -> {
            int slot = buf.readByte();
            s.execute(() -> cast(p, slot));
        });
        // Left click in the air (the server gets no packet for that on its own).
        on(PUNCH, (s, p, buf) -> s.execute(() -> {
            if (!alive(p) || p.isSpectator()) return;
            if (element(p) == EARTH) Earth.punch(p);
            else if (element(p) == WATER) Water.punch(p);
            else if (element(p) == FIRE && p.getMainHandStack().isEmpty()) Fire.punch(p);
            else if (element(p) == AIR && p.getMainHandStack().isEmpty()) Air.swipe(p);
        }));
        on(JUMP, (s, p, buf) -> s.execute(() -> { if (has(p, AIR)) Air.doubleJump(p); }));
        on(SWITCH, (s, p, buf) -> s.execute(() -> {
            if (chosen(p) != AVATAR) return;
            int e = (element(p) + 1) % 4;
            active.put(p.getUuid(), e);
            sync(p);
            Fx.snd(p.getServerWorld(), p.getPos(), SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, 1, 0.7f + 0.2f * e);
            p.sendMessage(Text.literal(ELEMENTS[e]).styled(st -> st.withColor(COLORS[e]).withBold(true)), true);
        }));

        CommandRegistrationCallback.EVENT.register((d, reg, env) -> d.register(literal("bending").then(literal("forget").executes(c -> {
            ServerPlayerEntity p = c.getSource().getPlayerOrThrow();
            Chosen.get().map.remove(p.getUuid()); Chosen.get().markDirty(); active.remove(p.getUuid());
            sync(p);
            say(p, "You forgot your bending. Read a scroll to learn again.");
            return 1;
        }))));

        // Passives that react to damage and hits.
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((e, src, amount) -> {
            if (!(e instanceof ServerPlayerEntity p)) return true;
            if (src.isIn(DamageTypeTags.IS_FALL) && (has(p, AIR) || safeFall.getOrDefault(p.getUuid(), 0L) > p.getServerWorld().getTime())) return false;
            return !(has(p, FIRE) && src.isIn(DamageTypeTags.IS_FIRE));
        });
        AttackEntityCallback.EVENT.register((p, w, hand, target, hit) -> {
            if (!w.isClient && p.getMainHandStack().isEmpty() && p instanceof ServerPlayerEntity sp && element(sp) == FIRE) {
                target.setOnFireFor(4);
                Fx.p(sp.getServerWorld(), ParticleTypes.FLAME, target.getBoundingBox().getCenter(), 15, 0.3, 0.05);
            }
            return ActionResult.PASS;
        });
    }

    /** Learns an element from a scroll (AVATAR = all four), replacing the old one. */
    static void learn(ServerPlayerEntity p, int e) {
        Chosen c = Chosen.get(); c.map.put(p.getUuid(), e); c.markDirty();
        active.remove(p.getUuid());
        sync(p);
        ServerWorld w = p.getServerWorld();
        Fx.snd(w, p.getPos(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1, 1);
        Fx.p(w, ParticleTypes.TOTEM_OF_UNDYING, p.getPos().add(0, 1, 0), 60, 0.6, 0.5);
        int color = e == AVATAR ? 0xFFE070 : COLORS[e];
        p.sendMessage(Text.literal(e == AVATAR ? "You are the Avatar. Switch elements with the Switch Element key." : "You are " + (e == EARTH || e == AIR ? "an " : "a ") + ELEMENTS[e] + "bender.")
                .styled(st -> st.withColor(color).withBold(true)), false);
    }

    static int chosen(ServerPlayerEntity p) { return Chosen.get().map.getOrDefault(p.getUuid(), NONE); }
    /** The element being bent: an Avatar's current one, otherwise the chosen one. */
    static int element(ServerPlayerEntity p) { int c = chosen(p); return c == AVATAR ? active.getOrDefault(p.getUuid(), WATER) : c; }
    /** Has this element's passives: its own bender, or the Avatar. */
    static boolean has(ServerPlayerEntity p, int el) { int c = chosen(p); return c == el || c == AVATAR; }

    /** Mastery XP is kept per element, so learning a new element from a scroll starts that element from scratch. */
    static UUID xpKey(ServerPlayerEntity p) { return UUID.nameUUIDFromBytes((p.getUuid() + ":" + element(p)).getBytes(java.nio.charset.StandardCharsets.UTF_8)); }
    static int xp(ServerPlayerEntity p) { return Chosen.xp().map.getOrDefault(xpKey(p), 0); }
    static int level(ServerPlayerEntity p) { return levelFor(xp(p)); }
    /** Damage multiplier: +8% per level. */
    static float strength(ServerPlayerEntity p) { return 1 + 0.08f * level(p); }
    /** Size, reach and area multiplier: +6% per level. */
    static float size(ServerPlayerEntity p) { return 1 + 0.06f * level(p); }

    static void addXp(ServerPlayerEntity p, int amount) {
        int before = level(p);
        Chosen x = Chosen.xp();
        x.map.merge(xpKey(p), amount, Integer::sum);
        x.markDirty();
        int now = level(p);
        if (now > before) {
            int el = element(p);
            StringBuilder msg = new StringBuilder(ELEMENTS[el] + "bending mastery level " + now + "! Stronger, bigger and faster moves.");
            for (int s = 0; s < 6; s++) if (UNLOCK[s] == now) msg.append(" Unlocked: ").append(NAMES[el][s]).append('.');
            p.sendMessage(Text.literal(msg.toString()).styled(st -> st.withColor(COLORS[el]).withBold(true)), false);
            Fx.snd(p.getServerWorld(), p.getPos(), SoundEvents.ENTITY_PLAYER_LEVELUP, 1, 0.8f);
            Fx.p(p.getServerWorld(), ParticleTypes.TOTEM_OF_UNDYING, p.getPos().add(0, 1, 0), 40, 0.5, 0.4);
        }
        sync(p);
    }

    static void sync(ServerPlayerEntity p) {
        var buf = PacketByteBufs.create();
        buf.writeByte(element(p));
        buf.writeInt(element(p) == NONE ? 0 : xp(p));
        buf.writeBoolean(chosen(p) == AVATAR);
        send(p, SYNC, buf);
    }

    static void cast(ServerPlayerEntity p, int slot) {
        int el = element(p);
        if (el == NONE || slot < 0 || slot > 5 || !p.isAlive() || p.isSpectator()) return;
        long now = p.getServerWorld().getTime();
        long[] r = ready.computeIfAbsent(p.getUuid(), k -> new long[24]); // per element, so an Avatar's cooldowns survive switching
        if (now < r[el * 6 + slot] && !p.isCreative()) return;
        if (!p.isCreative() && level(p) < UNLOCK[slot]) { say(p, NAMES[el][slot] + " unlocks at mastery level " + UNLOCK[slot] + "."); return; }
        boolean ok = switch (el) {
            case WATER -> Water.use(p, slot);
            case EARTH -> Earth.use(p, slot);
            case FIRE -> Fire.use(p, slot);
            default -> Air.use(p, slot);
        };
        if (!ok) return;
        int cd = p.isCreative() ? 10 : Math.round(COOLDOWN[el][slot] * (1 - 0.03f * level(p))); // up to 30% faster
        r[el * 6 + slot] = now + cd;
        p.addExhaustion(slot == 5 ? 6 : 1);
        var buf = PacketByteBufs.create();
        buf.writeByte(slot);
        buf.writeInt(cd);
        send(p, COOL, buf);
        addXp(p, slot == 5 ? 3 : 1);
    }

    static void noFall(ServerPlayerEntity p, int ticks) { safeFall.put(p.getUuid(), p.getServerWorld().getTime() + ticks); }

    static boolean alive(ServerPlayerEntity p) { return p.isAlive() && !p.isRemoved(); }

    static void say(ServerPlayerEntity p, String msg) { p.sendMessage(Text.literal(msg).formatted(Formatting.YELLOW), true); }

    /** Places a block that disappears after `ticks`, only into empty space the player may build in. */
    static boolean place(ServerPlayerEntity p, BlockPos pos, BlockState s, int ticks) {
        ServerWorld w = p.getServerWorld();
        BlockState old = w.getBlockState(pos);
        if (!old.isReplaceable() || !old.getFluidState().isEmpty() || !w.canPlayerModifyAt(p, pos)) return false;
        if (!w.getEntitiesByClass(LivingEntity.class, new Box(pos), e -> true).isEmpty()) return false; // don't bury anyone
        w.setBlockState(pos.toImmutable(), s);
        temp(new TempBlock(w, pos.toImmutable(), s, Blocks.AIR.getDefaultState()), ticks);
        return true;
    }

    /** Takes a block out of the ground (earthbending source); it grows back after `ticks` if the hole is still empty. */
    static BlockState dig(ServerPlayerEntity p, BlockPos pos, int ticks) {
        ServerWorld w = p.getServerWorld();
        BlockState s = w.getBlockState(pos);
        if (!earthy(w, pos) || !w.canPlayerModifyAt(p, pos)) return null;
        w.setBlockState(pos.toImmutable(), Blocks.AIR.getDefaultState());
        temp(new TempBlock(w, pos.toImmutable(), Blocks.AIR.getDefaultState(), s), ticks);
        return s;
    }

    /** Full solid block without contents that isn't too hard (no obsidian, bedrock, ores... are fine). */
    static boolean earthy(ServerWorld w, BlockPos pos) {
        BlockState s = w.getBlockState(pos);
        float h = s.getHardness(w, pos);
        return s.isSolidBlock(w, pos) && s.isFullCube(w, pos) && !s.hasBlockEntity() && h >= 0 && h < 10;
    }

    static void temp(TempBlock t, int ticks) {
        temps.add(t);
        later(ticks, () -> unplace(t));
    }

    static void unplace(TempBlock t) {
        if (temps.remove(t) && t.w().getBlockState(t.pos()) == t.state()) {
            BlockState shown = t.state().isAir() ? t.original() : t.state();
            if (shown.getRenderType() == net.minecraft.block.BlockRenderType.MODEL) Fx.p(t.w(), Fx.block(shown), t.pos().toCenterPos(), 6, 0.3, 0.05);
            t.w().setBlockState(t.pos(), t.original());
        }
    }

    static void passives(ServerPlayerEntity p) {
        for (int el = WATER; el <= AIR; el++) if (has(p, el)) passives(p, el);
    }

    static void passives(ServerPlayerEntity p, int el) {
        ServerWorld w = p.getServerWorld();
        switch (el) {
            case WATER -> {
                effect(p, StatusEffects.WATER_BREATHING, 0);
                effect(p, StatusEffects.DOLPHINS_GRACE, 0);
                if (p.isSubmergedInWater()) p.addStatusEffect(new StatusEffectInstance(StatusEffects.NIGHT_VISION, 260, 0, true, false, true));
                if (p.isTouchingWaterOrRain()) effect(p, StatusEffects.REGENERATION, 0);
                if (w.isNight()) effect(p, StatusEffects.STRENGTH, w.getMoonPhase() == 0 ? 1 : 0);
            }
            case EARTH -> {
                effect(p, StatusEffects.HASTE, 0);
                if (p.isOnGround()) effect(p, StatusEffects.RESISTANCE, 0);
                if (p.isSneaking() && p.isOnGround() && w.getTime() % 20 == 0) {
                    for (LivingEntity e : w.getEntitiesByClass(LivingEntity.class, p.getBoundingBox().expand(24), e -> e != p && e.isOnGround()))
                        e.addStatusEffect(new StatusEffectInstance(StatusEffects.GLOWING, 30, 0, true, false, false));
                    Fx.ring(w, Fx.block(w.getBlockState(p.getBlockPos().down())), p.getPos().add(0, 0.1, 0), 1.5, 16);
                }
            }
            case FIRE -> {
                if (w.isDay() && w.isSkyVisible(p.getBlockPos())) effect(p, StatusEffects.STRENGTH, 0);
                if (p.isOnFire()) p.extinguish();
            }
            case AIR -> {
                effect(p, StatusEffects.SPEED, 0);
                effect(p, StatusEffects.JUMP_BOOST, 0);
            }
            default -> {}
        }
    }

    /** Short effect refreshed by passives(); hidden particles so the player isn't covered in swirls. */
    static void effect(ServerPlayerEntity p, net.minecraft.registry.entry.RegistryEntry<StatusEffect> e, int amp) {
        p.addStatusEffect(new StatusEffectInstance(e, 40, amp, true, false, true));
    }

    /** Which element each player picked, saved with the world. */
    static class Chosen extends PersistentState {
        final Map<UUID, Integer> map = new HashMap<>();

        static Chosen get() { return get("_chosen"); }

        static Chosen xp() { return get("_xp"); }

        static Chosen get(String name) {
            return server.getOverworld().getPersistentStateManager().getOrCreate(new PersistentState.Type<>(Chosen::new, (nbt, lookup) -> {
                Chosen c = new Chosen();
                for (String k : nbt.getKeys()) c.map.put(UUID.fromString(k), nbt.getInt(k));
                return c;
            }, null), ID + name);
        }

        @Override public NbtCompound writeNbt(NbtCompound nbt, net.minecraft.registry.RegistryWrapper.WrapperLookup lookup) { map.forEach((k, v) -> nbt.putInt(k.toString(), v)); return nbt; }
    }
}
