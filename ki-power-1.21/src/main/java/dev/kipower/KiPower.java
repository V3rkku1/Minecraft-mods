package dev.kipower;

import com.mojang.serialization.Codec;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.tag.DamageTypeTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Ki for every player. Charge (hold C) refills it and slowly raises max Ki; max Ki unlocks the forms.
 * Server owns all state; clients get flags for animation and draw every effect themselves.
 */
public class KiPower implements ModInitializer {
    public static final String ID = "kipower";
    // State flags, shared with the client for auras and arm poses.
    // FLASH / GALICK / CANNON mark which beam is charging or firing (none = Kamehameha); DISC = charging a Destructo Disc.
    public static final int CHARGE = 1, KAME_CHARGE = 2, KAME_FIRE = 4, FLASH = 8, DISC = 16, TP_POSE = 32, FLY = 128, FLYING = 256,
            BOMB_CHARGE = 512, BLAST = 1024, JUMP_CHARGE = 2048, LEAP = 4096, FORMS = Forms.MASK, GALICK = 64, CANNON = 1 << 17;
    /** Beam techniques, by kind: 0 Kamehameha, 1 Final Flash, 2 Galick Gun, 3 Special Beam Cannon. */
    public static final String[] BEAM_NAME = {"Kamehameha", "Final Flash", "Galick Gun", "Special Beam Cannon"};
    public static final int[] BEAM_BIT = {0, FLASH, GALICK, CANNON}, BEAM_NEED = {0, 250, 180, 220}, BEAM_CD = {60, 100, 80, 120},
            BEAM_COLOR = {0x60B0FF, 0xFFE040, 0xB040FF, 0xFFF080};
    static final float[] BEAM_COST = {0.6f, 0.9f, 0.7f, 0.8f}, BEAM_MULT = {1, 1.4f, 1.2f, 2.2f}, BEAM_WIDTH = {1, 1.4f, 1.15f, 0.3f};
    public static final int BEAMS = FLASH | GALICK | CANNON;

    public static int beamKind(int flags) { return (flags & FLASH) != 0 ? 1 : (flags & GALICK) != 0 ? 2 : (flags & CANNON) != 0 ? 3 : 0; }
    public static final int TP_NEED = 200, BOMB_NEED = 350, FLY_NEED = 300, DISC_NEED = 150, DISC_MAX = 20, MAX_CAP = 1000, KAME_MAX = 80;
    public static final float BOMB_MAX = 6;
    // Key actions sent by the client.
    public static final int A_CHARGE_ON = 0, A_CHARGE_OFF = 1, A_KAME_ON = 2, A_KAME_OFF = 3, A_SSJ = 4, A_FORM = 5, A_TP = 6, A_FLY = 7,
            A_BLAST_ON = 8, A_BLAST_OFF = 9, A_BOMB_ON = 10, A_BOMB_OFF = 11, A_JUMP_ON = 12, A_JUMP_OFF = 13,
            A_FLASH_ON = 14, A_DISC_ON = 15, A_DISC_OFF = 16, A_GALICK_ON = 17, A_CANNON_ON = 18; // every beam ends with A_KAME_OFF
    // Effect kinds the client draws.
    public static final int FX_BURST = 0, FX_TELEPORT = 1, FX_IMPACT = 2, FX_AFTERIMAGE = 3, FX_CRATER = 4, FX_DOME = 5, FX_STREAK = 6;
    public static final int JUMP_MAX = 40;

    static final AttachmentType<Float> MAX = AttachmentRegistry.<Float>builder()
            .persistent(Codec.FLOAT).copyOnDeath().initializer(() -> 100f).buildAndRegister(Identifier.of(ID, "max_ki"));

    // Raw byte payloads like the Bending mod: one payload type per id, written with PacketByteBuf.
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

    public static final CustomPayload.Id<Raw> KEY = packet("key", true);
    public static final CustomPayload.Id<Raw> STATE = packet("state", false), KI = packet("ki", false), BEAM = packet("beam", false), FX = packet("fx", false),
            BLASTS = packet("blast", false), BOMB = packet("bomb", false), DEBRIS = packet("debris", false);

    static final class St {
        float ki = -1, bombR;
        int flags, sentFlags, charge, fire, fireLen, tpPose, tpCd, age, blastCd, blastSide, bombLife, kameCd, bombCd, jumpCharge, leapAt, discCharge, discCd;
        float leapPower;
        Vec3d bombPos, bombVel;
        ServerWorld bombWorld;
    }
    static final Map<UUID, St> states = new HashMap<>();
    /** Ki blasts in flight: moved by the server; clients fly their own copy from the spawn packet. */
    static final class Shot { int id, life; ServerPlayerEntity owner; ServerWorld w; Vec3d pos, vel; float mult, disc; java.util.Set<Entity> cut; } // disc > 0: Destructo Disc radius
    static final java.util.List<Shot> shots = new java.util.ArrayList<>();
    static int nextShot;
    /** Transformation blast rolling outward one block a tick, tearing leaves and grass off. */
    static final class Wave { ServerWorld w; Vec3d c; float max, r; int color; }
    static final java.util.List<Wave> waves = new java.util.ArrayList<>();

    static float max(PlayerEntity p) { return p.getAttachedOrCreate(MAX); }

    static St st(ServerPlayerEntity p) {
        St s = states.computeIfAbsent(p.getUuid(), u -> new St());
        if (s.ki < 0) s.ki = max(p);
        return s;
    }

    @Override
    public void onInitialize() {
        ServerPlayNetworking.registerGlobalReceiver(KEY, (pl, ctx) -> {
            var buf = pl.buf();
            int a = buf.readByte(), arg = buf.isReadable() ? buf.readByte() : 0; // A_FORM carries the form index
            ctx.server().execute(() -> { if (a == A_FORM) pickForm(ctx.player(), arg); else key(ctx.player(), a); });
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) tick(p);
            shots.removeIf(KiPower::moveShot);
            waves.removeIf(KiPower::wave);
            for (var en : states.entrySet()) if (en.getValue().bombLife > 0) moveBomb(server.getPlayerManager().getPlayer(en.getKey()), en.getValue());
        });
        ServerPlayConnectionEvents.DISCONNECT.register((h, s) -> states.remove(h.player.getUuid()));
        net.fabricmc.fabric.api.event.player.AttackEntityCallback.EVENT.register((pl, world, hand, e, hr) -> {
            if (pl instanceof ServerPlayerEntity p && e instanceof LivingEntity) punch(p, e);
            return net.minecraft.util.ActionResult.PASS;
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((e, src) -> { St s = states.get(e.getUuid()); if (s != null) s.flags = 0; });
        ServerLivingEntityEvents.ALLOW_DAMAGE.register(KiPower::dodge);
    }

    static boolean unlocked(ServerPlayerEntity p, int need) { return p.isCreative() || max(p) >= need; }

    static void spend(ServerPlayerEntity p, St s, float amt) {
        if (!p.isCreative()) s.ki -= amt;
        p.setAttached(MAX, Math.min(MAX_CAP, max(p) + amt * 0.05f)); // using ki trains it
    }

    static void key(ServerPlayerEntity p, int a) {
        St s = st(p);
        if (!p.isAlive() || p.isSpectator()) return;
        switch (a) {
            case A_CHARGE_ON -> { s.flags |= CHARGE; sound(p, p.getPos(), SoundEvents.BLOCK_BEACON_ACTIVATE, 0.6f, 1.4f); }
            case A_CHARGE_OFF -> s.flags &= ~CHARGE;
            case A_KAME_ON, A_FLASH_ON, A_GALICK_ON, A_CANNON_ON -> {
                int k = a == A_FLASH_ON ? 1 : a == A_GALICK_ON ? 2 : a == A_CANNON_ON ? 3 : 0;
                if (!unlocked(p, BEAM_NEED[k])) { p.sendMessage(Text.literal(BEAM_NAME[k] + " needs " + BEAM_NEED[k] + " max Ki.").formatted(Formatting.RED), true); return; }
                if ((s.flags & (KAME_FIRE | KAME_CHARGE)) != 0 || cooling(p, s.kameCd)) return;
                s.flags = s.flags & ~BEAMS | KAME_CHARGE | BEAM_BIT[k]; s.charge = 0;
                sound(p, p.getPos(), SoundEvents.BLOCK_BEACON_POWER_SELECT, 1, 1.5f);
            }
            case A_KAME_OFF -> {
                if ((s.flags & KAME_CHARGE) == 0) return;
                s.flags = s.flags & ~KAME_CHARGE | KAME_FIRE;
                s.fire = s.fireLen = beamKind(s.flags) == 3 ? 16 : 20 + s.charge / 4; // the cannon is one quick piercing shot
                sound(p, p.getPos(), SoundEvents.ENTITY_WARDEN_SONIC_BOOM, 1.5f, 1.3f - s.charge / 200f);
                sound(p, p.getPos(), SoundEvents.ENTITY_LIGHTNING_BOLT_IMPACT, 1, 0.6f);
            }
            case A_SSJ -> { // tap: step up to the next unlocked form, past the strongest powers down
                int cur = Forms.of(s.flags), next = -1;
                for (int i = cur + 1; i < Forms.ALL.length && next < 0; i++) if (unlocked(p, Forms.ALL[i].need())) next = i;
                if (next > 0) form(p, s, next);
                else if (cur > 0) powerDown(p, s);
                else form(p, s, 1); // locked: tells the player what it needs
            }
            case A_TP -> teleport(p, s);
            case A_FLY -> {
                if ((s.flags & FLY) != 0) { stopFly(p, s); return; }
                if (p.isCreative()) return; // creative already flies
                if (!unlocked(p, FLY_NEED)) { p.sendMessage(Text.literal("Flight needs " + FLY_NEED + " max Ki.").formatted(Formatting.RED), true); return; }
                if (s.ki < 15) { p.sendMessage(Text.literal("Not enough Ki!").formatted(Formatting.RED), true); return; }
                s.flags |= FLY;
                var ab = p.getAbilities();
                ab.allowFlying = true; ab.flying = true;
                p.sendAbilitiesUpdate();
                if (p.isOnGround()) { p.addVelocity(0, 0.7, 0); p.velocityModified = true; } // the client drops flight while standing, so lift off
                sound(p, p.getPos(), SoundEvents.ENTITY_BREEZE_JUMP, 1, 1.2f);
            }
            case A_JUMP_ON -> { if (p.isOnGround() && (s.flags & LEAP) == 0) { s.flags |= JUMP_CHARGE; s.jumpCharge = 0; } }
            case A_JUMP_OFF -> { if ((s.flags & JUMP_CHARGE) != 0) { s.flags &= ~JUMP_CHARGE; leap(p, s); } }
            case A_BLAST_ON -> s.flags |= BLAST;
            case A_DISC_ON -> {
                if (!unlocked(p, DISC_NEED)) { p.sendMessage(Text.literal("Destructo Disc needs " + DISC_NEED + " max Ki.").formatted(Formatting.RED), true); return; }
                if ((s.flags & DISC) != 0 || cooling(p, s.discCd)) return;
                s.flags |= DISC; s.discCharge = 0;
                sound(p, p.getPos(), SoundEvents.BLOCK_BEACON_POWER_SELECT, 1, 1.9f);
            }
            case A_DISC_OFF -> {
                if ((s.flags & DISC) == 0) return;
                s.flags &= ~DISC;
                if (s.discCharge >= 6) throwDisc(p, s);
            }
            case A_BLAST_OFF -> s.flags &= ~BLAST;
            case A_BOMB_ON -> {
                if (!unlocked(p, BOMB_NEED)) { p.sendMessage(Text.literal("Spirit Bomb needs " + BOMB_NEED + " max Ki.").formatted(Formatting.RED), true); return; }
                if ((s.flags & BOMB_CHARGE) != 0 || s.bombLife > 0 || cooling(p, s.bombCd)) return;
                s.flags |= BOMB_CHARGE; s.bombR = 0.4f; s.bombWorld = p.getServerWorld();
                sound(p, p.getPos(), SoundEvents.BLOCK_BEACON_ACTIVATE, 1.5f, 0.6f);
            }
            case A_BOMB_OFF -> {
                if ((s.flags & BOMB_CHARGE) == 0) return;
                s.flags &= ~BOMB_CHARGE;
                s.bombVel = p.getRotationVec(1).multiply(0.6 + 0.3 / s.bombR); // small bombs fly faster
                s.bombLife = 1;
                sound(p, p.getPos(), SoundEvents.ENTITY_WARDEN_SONIC_BOOM, 1.5f, 0.6f);
            }
        }
    }

    static float mult(int flags) { return Forms.get(flags).mult(); }

    static void pickForm(ServerPlayerEntity p, int i) {
        St s = st(p);
        if (!p.isAlive() || p.isSpectator() || i < 0 || i >= Forms.ALL.length || i == Forms.of(s.flags)) return;
        if (i == 0) powerDown(p, s); else form(p, s, i);
    }

    static boolean cooling(ServerPlayerEntity p, int cd) {
        if (cd <= 0 || p.isCreative()) return false;
        p.sendMessage(Text.literal("Recharging: " + (cd + 19) / 20 + " s").formatted(Formatting.GRAY), true);
        return true;
    }

    static void powerDown(ServerPlayerEntity p, St s) {
        s.flags &= ~FORMS;
        sound(p, p.getPos(), SoundEvents.BLOCK_BEACON_DEACTIVATE, 1, 1);
    }

    static void stopFly(ServerPlayerEntity p, St s) {
        s.flags &= ~(FLY | FLYING);
        var ab = p.getAbilities();
        if (!p.isCreative() && !p.isSpectator()) { ab.allowFlying = false; ab.flying = false; }
        p.sendAbilitiesUpdate();
    }

    static void form(ServerPlayerEntity p, St s, int i) {
        Forms.Form f = Forms.ALL[i];
        if (!unlocked(p, f.need())) { p.sendMessage(Text.literal(f.name() + " needs " + f.need() + " max Ki. Charge (Left Alt) and use Ki to grow it.").formatted(Formatting.RED), true); return; }
        if (s.ki < 20 && !p.isCreative()) { p.sendMessage(Text.literal("Not enough Ki!").formatted(Formatting.RED), true); return; }
        s.flags = s.flags & ~FORMS | i << Forms.SHIFT;
        ServerWorld w = p.getServerWorld();
        Vec3d at = p.getPos();
        float tier = i / (float) (Forms.ALL.length - 1); // stronger forms: deeper thunder, bigger blast
        sound(p, at, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, 1.2f + tier, i == Forms.UI ? 1.8f : 1.3f - tier * 0.6f);
        sound(p, at, i == Forms.UI ? SoundEvents.BLOCK_AMETHYST_BLOCK_RESONATE : i == Forms.KAIOKEN ? SoundEvents.ENTITY_BLAZE_SHOOT : SoundEvents.ITEM_TOTEM_USE, 1, i == Forms.UI ? 0.8f : 1.3f - tier * 0.4f);
        sound(p, at, SoundEvents.BLOCK_RESPAWN_ANCHOR_CHARGE, 1, 0.6f);
        if (i >= 4) sound(p, at, SoundEvents.ENTITY_WARDEN_ROAR, 0.6f, 1.4f);
        fx(w, FX_BURST, at, 6 + 5 * tier, f.aura(), p.getId());
        Wave wv = new Wave();
        wv.w = w; wv.c = at; wv.max = 8 + 14 * tier; wv.color = f.aura();
        waves.add(wv);
        // The power-up shockwave shoves everything nearby away.
        for (Entity e : w.getOtherEntities(p, p.getBoundingBox().expand(5 + 4 * tier), e -> e instanceof LivingEntity || e.isPushable())) {
            Vec3d d = e.getPos().subtract(at).add(0, 0.5, 0).normalize().multiply(1.2 + tier);
            e.addVelocity(d.x, 0.5, d.z);
            e.velocityModified = true;
        }
    }

    static void tick(ServerPlayerEntity p) {
        St s = st(p);
        float mx = max(p);
        s.age++;
        int form = Forms.of(s.flags);
        Forms.Form ff = Forms.ALL[form];
        boolean busy = (s.flags & (KAME_CHARGE | KAME_FIRE | BOMB_CHARGE | FLYING)) != 0;
        if ((s.flags & CHARGE) != 0) {
            s.ki += mx * 0.006f;
            p.setAttached(MAX, Math.min(MAX_CAP, mx + 0.02f)); // charging trains max ki: ~+25 a minute
            effect(p, StatusEffects.SLOWNESS, 2);
            if (s.age % 20 == 0) sound(p, p.getPos(), SoundEvents.BLOCK_BEACON_AMBIENT, 1, 1.6f);
        } else if (form == 0 && !busy) s.ki += mx * 0.0015f;
        if (form != 0 && !p.isCreative()) s.ki -= ff.drain();
        if (form == Forms.KAIOKEN && s.age % 40 == 0 && p.getHealth() > 4 && !p.isCreative()) p.damage(p.getDamageSources().generic(), 1); // the body strains
        if (form != 0 && s.ki <= 0) {
            s.flags &= ~FORMS;
            p.sendMessage(Text.literal("Out of Ki!").formatted(Formatting.RED), true);
            sound(p, p.getPos(), SoundEvents.BLOCK_BEACON_DEACTIVATE, 1, 0.7f);
        }
        if (s.age % 10 == 0 && form != 0) {
            if (ff.strength() >= 0) effect(p, StatusEffects.STRENGTH, ff.strength());
            if (ff.speed() >= 0) effect(p, StatusEffects.SPEED, ff.speed());
            if (ff.resistance() >= 0) effect(p, StatusEffects.RESISTANCE, ff.resistance());
        }
        if ((s.flags & KAME_CHARGE) != 0) {
            float cost = BEAM_COST[beamKind(s.flags)];
            if (s.charge < KAME_MAX && (p.isCreative() || s.ki >= cost)) { s.charge++; spend(p, s, cost); }
            effect(p, StatusEffects.SLOWNESS, 3);
            if (s.age % 8 == 0) sound(p, p.getPos(), SoundEvents.BLOCK_BEACON_AMBIENT, 1.2f, 0.8f + s.charge / 80f);
        }
        if ((s.flags & KAME_FIRE) != 0) {
            beam(p, s);
            if (--s.fire <= 0) { s.kameCd = BEAM_CD[beamKind(s.flags)]; s.flags &= ~(KAME_FIRE | BEAMS); }
        }
        if ((s.flags & FLY) != 0) {
            if (!p.getAbilities().allowFlying) s.flags &= ~(FLY | FLYING); // game mode change reset abilities
            else if (p.getAbilities().flying) {
                s.flags |= FLYING;
                if (!p.isCreative()) s.ki -= 0.2f;
                if (s.ki <= 0) { stopFly(p, s); p.sendMessage(Text.literal("Out of Ki!").formatted(Formatting.RED), true); }
            } else if (p.isOnGround()) stopFly(p, s); // landing ends flight
            else s.flags &= ~FLYING;
        }
        if ((s.flags & JUMP_CHARGE) != 0) {
            if (!p.isOnGround()) s.flags &= ~JUMP_CHARGE;
            else {
                if (s.jumpCharge < JUMP_MAX && (p.isCreative() || s.ki >= 0.3f)) { s.jumpCharge++; spend(p, s, 0.3f); }
                effect(p, StatusEffects.SLOWNESS, 4);
                if (s.age % 6 == 0) sound(p, p.getPos(), SoundEvents.BLOCK_BEACON_AMBIENT, 1, 0.6f + s.jumpCharge / 40f);
            }
        }
        if ((s.flags & LEAP) != 0) {
            p.fallDistance = 0; // the landing makes the crater instead of hurting you
            if (p.isTouchingWater() || p.getAbilities().flying) s.flags &= ~LEAP;
            else if (p.isOnGround() && s.age - s.leapAt > 4) land(p, s);
        }
        if (s.blastCd > 0) s.blastCd--;
        if (s.kameCd > 0) s.kameCd--;
        if (s.bombCd > 0) s.bombCd--;
        if (s.discCd > 0) s.discCd--;
        if ((s.flags & DISC) != 0) {
            if (s.discCharge < DISC_MAX && (p.isCreative() || s.ki >= 0.5f)) { s.discCharge++; spend(p, s, 0.5f); }
            if (s.age % 4 == 0) sound(p, p.getPos(), SoundEvents.ENTITY_BREEZE_IDLE_GROUND, 0.8f, 1 + s.discCharge / 20f);
        }
        if ((s.flags & BLAST) != 0 && s.blastCd == 0 && (p.isCreative() || s.ki >= 4)) shoot(p, s);
        if ((s.flags & BOMB_CHARGE) != 0) {
            if (s.bombR < BOMB_MAX && (p.isCreative() || s.ki >= 0.5f)) { s.bombR += 0.03f; spend(p, s, 0.6f); }
            s.bombPos = p.getPos().add(0, 2.8 + s.bombR, 0);
            effect(p, StatusEffects.SLOWNESS, 3);
            if (s.age % 15 == 0) sound(p, s.bombPos, SoundEvents.BLOCK_BEACON_AMBIENT, 2, 0.5f + s.bombR / 12);
            sendBomb(s, p.getId(), 0);
        }
        if (s.tpCd > 0) s.tpCd--;
        if (s.tpPose > 0 && --s.tpPose == 0) s.flags &= ~TP_POSE;
        s.ki = Math.max(0, Math.min(max(p), s.ki));

        if (s.age % 2 == 0) {
            PacketByteBuf b = PacketByteBufs.create();
            b.writeFloat(s.ki); b.writeFloat(max(p)); b.writeShort(s.kameCd); b.writeShort(s.tpCd); b.writeShort(s.bombCd); b.writeShort(s.discCd);
            ServerPlayNetworking.send(p, Raw.of(KI, b));
        }
        if (s.flags != 0 || s.sentFlags != 0) {
            PacketByteBuf b = PacketByteBufs.create();
            b.writeInt(p.getId()); b.writeInt(s.flags); b.writeByte((s.flags & JUMP_CHARGE) != 0 ? s.jumpCharge * 2 : (s.flags & DISC) != 0 ? s.discCharge * 4 : s.charge);
            near(p.getServerWorld(), p.getPos(), b, STATE);
            s.sentFlags = s.flags;
        }
    }

    static void effect(ServerPlayerEntity p, RegistryEntry<StatusEffect> e, int amp) {
        p.addStatusEffect(new StatusEffectInstance(e, 30, amp, true, false, false));
    }

    /** Distance from point q to the segment a-b. */
    static double segDist(Vec3d q, Vec3d a, Vec3d b) {
        Vec3d ab = b.subtract(a);
        double len2 = ab.lengthSquared();
        double t = len2 == 0 ? 0 : Math.max(0, Math.min(1, q.subtract(a).dotProduct(ab) / len2));
        return q.distanceTo(a.add(ab.multiply(t)));
    }

    static void beam(ServerPlayerEntity p, St s) {
        ServerWorld w = p.getServerWorld();
        float power = s.charge / (float) KAME_MAX;
        float mult = mult(s.flags);
        int kind = beamKind(s.flags);
        boolean cannon = kind == 3;
        mult *= BEAM_MULT[kind];
        float width = cannon ? 0.3f : (0.35f + power * 0.9f) * (mult > 1 ? 1.25f : 1) * BEAM_WIDTH[kind];
        int age = s.fireLen - s.fire;
        Vec3d look = p.getRotationVec(1), start = p.getEyePos().add(0, -0.35, 0).add(look.multiply(0.9));
        BlockHitResult hit = w.raycast(new RaycastContext(start, start.add(look.multiply(64)), RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, p));
        Vec3d end = cannon ? start.add(look.multiply(64)) : hit.getPos(); // the cannon drills through walls
        if (cannon && age == 0) { // one piercing hit on everything in the line: huge damage, no explosion
            for (Entity e : w.getOtherEntities(p, new Box(start, end).expand(1.5), e -> e instanceof LivingEntity && e.isAlive())) {
                if (segDist(e.getBoundingBox().getCenter(), start, end) > e.getWidth() / 2 + 0.6) continue;
                e.timeUntilRegen = 0;
                e.damage(w.getDamageSources().playerAttack(p), (4 + power * 14) * mult);
                fx(w, FX_IMPACT, e.getBoundingBox().getCenter(), 1.2f, BEAM_COLOR[3], -1);
            }
            if (hit.getType() != HitResult.Type.MISS) fx(w, FX_IMPACT, hit.getPos(), 1.5f, BEAM_COLOR[3], -1);
        }
        if (!cannon && age % 5 == 0) {
            float dmg = (1.5f + power * 4) * mult; // full charge: ~44 total over 8 hits before forms
            for (Entity e : w.getOtherEntities(p, new Box(start, end).expand(width + 1), e -> e instanceof LivingEntity && e.isAlive())) {
                if (segDist(e.getBoundingBox().getCenter(), start, end) > width + e.getWidth() / 2 + 0.3) continue;
                e.timeUntilRegen = 0; // the beam hits every 5 ticks, faster than normal invulnerability
                e.damage(w.getDamageSources().playerAttack(p), dmg);
                e.addVelocity(look.x * 0.6, 0.15, look.z * 0.6);
                e.velocityModified = true;
            }
        }
        if (!cannon && hit.getType() != HitResult.Type.MISS && age % 8 == 0) {
            w.createExplosion(p, end.x, end.y, end.z, (1 + power * 2f) * Math.min(mult, 1.5f), false, World.ExplosionSourceType.MOB); // obeys mobGriefing
            fx(w, FX_IMPACT, end, width * 3, BEAM_COLOR[kind], -1);
        }
        if (age % 8 == 0) sound(p, p.getPos(), SoundEvents.BLOCK_BEACON_AMBIENT, 2, 1.8f);
        p.addVelocity(-look.x * 0.02, 0, -look.z * 0.02); // recoil
        effect(p, StatusEffects.SLOWNESS, 3);
        PacketByteBuf b = PacketByteBufs.create();
        b.writeInt(p.getId()); b.writeFloat((float) start.distanceTo(end)); b.writeFloat(width); b.writeByte(age); b.writeByte(s.fireLen);
        near(w, p.getPos(), b, BEAM);
    }

    /** Transformed melee: a full-strength punch lands like a bomb, scaled by the form. Strength from the form adds the damage. */
    static void punch(ServerPlayerEntity p, Entity e) {
        St s = st(p);
        int fi = Forms.of(s.flags);
        if (fi == 0 || p.getAttackCooldownProgress(0.5f) < 0.9f) return;
        ServerWorld w = p.getServerWorld();
        float tier = fi / (float) (Forms.ALL.length - 1);
        Vec3d dir = e.getPos().subtract(p.getPos()).multiply(1, 0, 1);
        dir = dir.lengthSquared() < 1e-4 ? p.getRotationVector().multiply(1, 0, 1).normalize() : dir.normalize();
        // vanilla knockback halves existing velocity right after this, so push twice as hard
        e.addVelocity(dir.x * (1.6 + 3 * tier), 0.4 + 0.5 * tier, dir.z * (1.6 + 3 * tier));
        e.velocityModified = true;
        Vec3d at = e.getBoundingBox().getCenter().subtract(dir.multiply(e.getWidth() / 2));
        fx(w, FX_IMPACT, at, 1 + 2 * tier, Forms.ALL[fi].aura(), -1);
        w.spawnParticles(net.minecraft.particle.ParticleTypes.EXPLOSION, at.x, at.y, at.z, 1, 0, 0, 0, 0);
        w.playSound(null, at.x, at.y, at.z, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), SoundCategory.PLAYERS, 0.5f + 0.5f * tier, 1.6f - 0.5f * tier);
        w.playSound(null, at.x, at.y, at.z, SoundEvents.ENTITY_PLAYER_ATTACK_STRONG, SoundCategory.PLAYERS, 1.2f, 0.6f);
    }

    static int auraColor(int flags) { return Forms.get(flags).aura(); }

    /** Super jump: power from how long jump was held, launches along your facing. */
    static void leap(ServerPlayerEntity p, St s) {
        float c = s.jumpCharge / (float) JUMP_MAX;
        Vec3d look = p.getRotationVector(), h = new Vec3d(look.x, 0, look.z);
        h = h.lengthSquared() < 1e-4 ? Vec3d.ZERO : h.normalize().multiply(0.3 + 0.9 * c);
        p.setVelocity(h.x, 0.6 + 1.7 * c, h.z);
        p.velocityModified = true;
        s.flags |= LEAP; s.leapPower = c; s.leapAt = s.age;
        ServerWorld w = p.getServerWorld();
        fx(w, FX_CRATER, p.getPos(), 2 + 3 * c, auraColor(s.flags), p.getId());
        sound(p, p.getPos(), SoundEvents.ENTITY_BREEZE_JUMP, 1.5f, 0.7f);
        w.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ENTITY_GENERIC_EXPLODE, SoundCategory.PLAYERS, 0.5f + c, 1.4f);
    }

    static void land(ServerPlayerEntity p, St s) {
        s.flags &= ~LEAP;
        float c = s.leapPower, r = 1.5f + 3 * c;
        ServerWorld w = p.getServerWorld();
        Vec3d at = p.getPos();
        BlockPos ground = p.getBlockPos().down();
        net.minecraft.block.BlockState under = w.getBlockState(ground);
        if (!under.isAir()) w.spawnParticles(new net.minecraft.particle.BlockStateParticleEffect(net.minecraft.particle.ParticleTypes.BLOCK, under),
                at.x, at.y + 0.2, at.z, (int) (20 + 60 * c), r * 0.4, 0.3, r * 0.4, 0.4);
        fx(w, FX_CRATER, at, r + 1.5f, auraColor(s.flags), p.getId());
        w.playSound(null, at.x, at.y, at.z, SoundEvents.ENTITY_GENERIC_EXPLODE, SoundCategory.PLAYERS, 0.6f + c, 0.6f);
        if (c < 0.25f) return; // small hops only puff dust
        carve(w, ground, r, 0.5f + 1.6f * c, p);
        float mult = mult(s.flags);
        for (Entity e : w.getOtherEntities(p, Box.of(at, r * 2 + 4, 4, r * 2 + 4), e -> e instanceof LivingEntity && e.isAlive()))
            if (e.getPos().distanceTo(at) < r + 2) {
                e.damage(w.getDamageSources().playerAttack(p), (2 + 6 * c) * mult);
                Vec3d d = e.getPos().subtract(at).multiply(1, 0, 1).normalize().multiply(0.8);
                e.addVelocity(d.x, 0.6, d.z);
                e.velocityModified = true;
            }
    }

    /** Bowl-shaped crater, deepest in the middle. No drops; skips fluids, containers and very hard blocks. Obeys mobGriefing. */
    /** One step of a transformation wave: strip leaves and plants in the next shell, fling their bits outward, puff dust on the ground. */
    static boolean wave(Wave v) {
        float r0 = v.r, r1 = v.r += 1.2f;
        boolean grief = v.w.getGameRules().getBoolean(net.minecraft.world.GameRules.DO_MOB_GRIEFING);
        int R = (int) Math.ceil(r1), H = (int) (v.max * 0.8f);
        BlockPos c = BlockPos.ofFloored(v.c);
        PacketByteBuf deb = PacketByteBufs.create();
        int[] n = {0};
        var rnd = v.w.getRandom();
        for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) {
            double d = Math.sqrt(x * x + z * z);
            if (d < r0 || d >= r1) continue;
            Vec3d out = new Vec3d(x, 0, z).normalize();
            if (rnd.nextInt(3) == 0) { // dust kicked up where the wave hits the ground
                BlockPos g = v.w.getTopPosition(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, c.add(x, 0, z));
                if (Math.abs(g.getY() - c.getY()) < 6) v.w.spawnParticles(net.minecraft.particle.ParticleTypes.POOF, g.getX() + 0.5, g.getY() + 0.2, g.getZ() + 0.5, 0, out.x, 0.25, out.z, 0.4);
            }
            if (!grief) continue;
            for (int y = -3; y <= H; y++) {
                BlockPos bp = c.add(x, y, z);
                var st = v.w.getBlockState(bp);
                if (st.isIn(net.minecraft.registry.tag.BlockTags.LOGS) && d < v.max * 0.6f) { // trunk base in the inner blast: the tree falls
                    var below = v.w.getBlockState(bp.down());
                    if (!below.isIn(net.minecraft.registry.tag.BlockTags.LOGS) && !below.isIn(net.minecraft.registry.tag.BlockTags.LEAVES) && !below.isAir()) fell(v.w, bp, out, deb, n);
                    continue;
                }
                boolean leaf = st.isIn(net.minecraft.registry.tag.BlockTags.LEAVES);
                if (!leaf && !(st.isReplaceable() && st.getFluidState().isEmpty() && !st.isAir())) continue;
                v.w.removeBlock(bp, false);
                if (leaf && n[0] < 250 && rnd.nextBoolean()) { // half the leaves fly off as real blocks, drawn by the client
                    deb.writeByte(0); deb.writeLong(bp.asLong()); deb.writeInt(net.minecraft.block.Block.getRawIdFromState(st)); deb.writeLong(bp.asLong());
                    n[0]++;
                    continue;
                }
                if (leaf || rnd.nextInt(3) == 0) // leaves blown off with the wave
                    v.w.spawnParticles(new net.minecraft.particle.BlockStateParticleEffect(net.minecraft.particle.ParticleTypes.BLOCK, st),
                            bp.getX() + 0.5, bp.getY() + 0.5, bp.getZ() + 0.5, 4, 0.3, 0.3, 0.3, 0.6);
                if (leaf && rnd.nextInt(4) == 0)
                    v.w.spawnParticles(net.minecraft.particle.ParticleTypes.CHERRY_LEAVES, bp.getX() + 0.5, bp.getY() + 0.5, bp.getZ() + 0.5, 0, out.x, 0.3, out.z, 1.2);
            }
        }
        if (n[0] > 0) {
            PacketByteBuf b = PacketByteBufs.create();
            b.writeDouble(v.c.x); b.writeDouble(v.c.z); b.writeInt(n[0]); b.writeBytes(deb);
            near(v.w, v.c, b, DEBRIS);
        }
        if ((int) r0 % 4 == 0) v.w.playSound(null, v.c.x + 0, v.c.y, v.c.z, SoundEvents.BLOCK_AZALEA_LEAVES_BREAK, SoundCategory.PLAYERS, 2, 0.6f + r1 / v.max);
        return v.r >= v.max;
    }

    /** Knock a tree over: every log connected to the trunk above the stump goes, the client animates it toppling away from the blast. */
    static void fell(ServerWorld w, BlockPos base, Vec3d out, PacketByteBuf deb, int[] n) {
        BlockPos pivot = base.up();
        java.util.ArrayDeque<BlockPos> todo = new java.util.ArrayDeque<>(java.util.List.of(pivot));
        java.util.Set<BlockPos> seen = new java.util.HashSet<>(todo);
        int count = 0;
        while (!todo.isEmpty() && count < 120) {
            BlockPos q = todo.poll();
            var st = w.getBlockState(q);
            if (!st.isIn(net.minecraft.registry.tag.BlockTags.LOGS) || st.hasBlockEntity()) continue;
            w.removeBlock(q, false);
            deb.writeByte(1); deb.writeLong(q.asLong()); deb.writeInt(net.minecraft.block.Block.getRawIdFromState(st)); deb.writeLong(pivot.asLong());
            n[0]++; count++;
            for (BlockPos o : BlockPos.iterate(q.add(-1, 0, -1), q.add(1, 1, 1))) if (o.getY() >= pivot.getY() && seen.add(o.toImmutable())) todo.add(o.toImmutable());
        }
        if (count > 0) w.playSound(null, base, SoundEvents.BLOCK_WOOD_BREAK, SoundCategory.BLOCKS, 2, 0.5f);
    }

    static void carve(ServerWorld w, BlockPos center, float r, float depth, Entity by) {
        if (!w.getGameRules().getBoolean(net.minecraft.world.GameRules.DO_MOB_GRIEFING)) return;
        int R = (int) Math.ceil(r);
        for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) {
            double d2 = (x * x + z * z) / (double) (r * r);
            int dig = (int) Math.round(depth * (1 - d2));
            if (d2 >= 1 || dig < 1) continue;
            for (int y = 1; y > -dig; y--) { // y = 1: grass and flowers on top
                BlockPos bp = center.add(x, y, z);
                var st = w.getBlockState(bp);
                float hard = st.getHardness(w, bp);
                if (st.isAir() || st.hasBlockEntity() || hard < 0 || hard > 5 || !st.getFluidState().isEmpty()) continue;
                w.breakBlock(bp, false, by);
            }
        }
    }

    static void shoot(ServerPlayerEntity p, St s) {
        spend(p, s, 4);
        s.blastCd = 6;
        s.blastSide ^= 1; // alternate hands
        Vec3d look = p.getRotationVec(1), right = look.crossProduct(new Vec3d(0, 1, 0)).normalize().multiply(s.blastSide == 0 ? 0.4 : -0.4);
        Shot sh = new Shot();
        sh.id = nextShot++; sh.owner = p; sh.w = p.getServerWorld(); sh.mult = mult(s.flags);
        sh.pos = p.getEyePos().add(0, -0.3, 0).add(look.multiply(0.8)).add(right);
        var r = p.getRandom();
        sh.vel = look.add((r.nextDouble() - 0.5) * 0.06, (r.nextDouble() - 0.5) * 0.06, (r.nextDouble() - 0.5) * 0.06).normalize().multiply(1.8);
        shots.add(sh);
        p.swingHand(s.blastSide == 0 ? net.minecraft.util.Hand.MAIN_HAND : net.minecraft.util.Hand.OFF_HAND, true);
        sound(p, sh.pos, SoundEvents.ENTITY_BREEZE_SHOOT, 0.8f, 1.6f + r.nextFloat() * 0.3f);
        PacketByteBuf b = PacketByteBufs.create();
        b.writeByte(0); b.writeInt(sh.id); b.writeDouble(sh.pos.x); b.writeDouble(sh.pos.y); b.writeDouble(sh.pos.z);
        b.writeFloat((float) sh.vel.x); b.writeFloat((float) sh.vel.y); b.writeFloat((float) sh.vel.z);
        b.writeInt(Forms.get(s.flags).aura());
        near(sh.w, sh.pos, b, BLASTS);
    }

    /** Moves one ki blast; returns true when it is gone. */
    static boolean moveShot(Shot sh) {
        if (sh.disc > 0) return moveDisc(sh);
        Vec3d next = sh.pos.add(sh.vel);
        BlockHitResult bh = sh.w.raycast(new RaycastContext(sh.pos, next, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, sh.owner));
        EntityHitResult eh = ProjectileUtil.getEntityCollision(sh.w, sh.owner, sh.pos, bh.getPos(), new Box(sh.pos, next).expand(0.6),
                e -> e != sh.owner && e.canHit() && !e.isSpectator());
        Vec3d hit = eh != null ? eh.getPos() : bh.getType() != HitResult.Type.MISS ? bh.getPos() : null;
        if (eh != null) {
            eh.getEntity().damage(sh.w.getDamageSources().playerAttack(sh.owner), 3 * sh.mult); // normal hit invulnerability applies
        }
        if (hit != null) {
            sh.w.spawnParticles(net.minecraft.particle.ParticleTypes.EXPLOSION, hit.x, hit.y, hit.z, 1, 0, 0, 0, 0);
            sh.w.playSound(null, hit.x, hit.y, hit.z, SoundEvents.ENTITY_GENERIC_EXPLODE, SoundCategory.PLAYERS, 0.4f, 1.6f);
            fx(sh.w, FX_IMPACT, hit, 0.8f, 0x80C8FF, -1);
        }
        sh.pos = next;
        if (hit == null && ++sh.life < 40 && !sh.owner.isRemoved()) return false;
        PacketByteBuf b = PacketByteBufs.create();
        b.writeByte(1); b.writeInt(sh.id);
        near(sh.w, sh.pos, b, BLASTS);
        return true;
    }

    static void throwDisc(ServerPlayerEntity p, St s) {
        float c = s.discCharge / (float) DISC_MAX;
        s.discCd = 80;
        Vec3d look = p.getRotationVec(1);
        Shot sh = new Shot();
        sh.id = nextShot++; sh.owner = p; sh.w = p.getServerWorld(); sh.mult = mult(s.flags) * (0.5f + 0.5f * c);
        sh.disc = 0.5f + 0.9f * c; sh.cut = new java.util.HashSet<>();
        sh.pos = p.getEyePos().add(0, 0.6, 0).add(look.multiply(1));
        sh.vel = look.multiply(1.3);
        shots.add(sh);
        p.swingHand(net.minecraft.util.Hand.MAIN_HAND, true);
        sound(p, sh.pos, SoundEvents.ITEM_TRIDENT_RIPTIDE_1.value(), 1.2f, 1.6f);
        PacketByteBuf b = PacketByteBufs.create();
        b.writeByte(2); b.writeInt(sh.id); b.writeDouble(sh.pos.x); b.writeDouble(sh.pos.y); b.writeDouble(sh.pos.z);
        b.writeFloat((float) sh.vel.x); b.writeFloat((float) sh.vel.y); b.writeFloat((float) sh.vel.z);
        b.writeInt(0xFFF070); b.writeFloat(sh.disc);
        near(sh.w, sh.pos, b, BLASTS);
    }

    /** Destructo Disc: slices through every mob in its path and through soft blocks (wood, leaves, dirt); stops at stone and harder. */
    static boolean moveDisc(Shot sh) {
        Vec3d next = sh.pos.add(sh.vel);
        float r = sh.disc;
        for (Entity e : sh.w.getOtherEntities(sh.owner, new Box(sh.pos, next).expand(r, 0.4, r), e -> e instanceof LivingEntity && e.isAlive() && !sh.cut.contains(e))) {
            sh.cut.add(e); // each mob is cut once
            e.timeUntilRegen = 0;
            e.damage(sh.w.getDamageSources().playerAttack(sh.owner), 14 * sh.mult);
            sh.w.spawnParticles(net.minecraft.particle.ParticleTypes.SWEEP_ATTACK, e.getX(), e.getBodyY(0.5), e.getZ(), 1, 0, 0, 0, 0);
            sh.w.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, SoundCategory.PLAYERS, 1, 0.7f);
        }
        boolean stop = false, grief = sh.w.getGameRules().getBoolean(net.minecraft.world.GameRules.DO_MOB_GRIEFING);
        int R = (int) Math.ceil(r);
        BlockPos c = BlockPos.ofFloored(next);
        for (int x = -R; x <= R && !stop; x++) for (int z = -R; z <= R && !stop; z++) { // the flat blade, one block thick
            if (x * x + z * z > r * r + 0.5) continue;
            BlockPos bp = c.add(x, 0, z);
            var st = sh.w.getBlockState(bp);
            if (st.isAir() || st.getCollisionShape(sh.w, bp).isEmpty() && st.getFluidState().isEmpty() && !st.isIn(net.minecraft.registry.tag.BlockTags.LEAVES)) continue;
            float hard = st.getHardness(sh.w, bp);
            if (!grief || hard < 0 || hard > 2.5f || st.hasBlockEntity() || !st.getFluidState().isEmpty()) { if (x == 0 && z == 0) stop = true; continue; }
            sh.w.breakBlock(bp, false, sh.owner);
        }
        sh.pos = next;
        if (sh.life % 5 == 0) sh.w.playSound(null, next.x, next.y, next.z, SoundEvents.ENTITY_BREEZE_WIND_BURST.value(), SoundCategory.PLAYERS, 0.5f, 1.8f);
        if (stop) {
            fx(sh.w, FX_IMPACT, next, 1.5f, 0xFFF070, -1);
            sh.w.playSound(null, next.x, next.y, next.z, SoundEvents.BLOCK_ANVIL_LAND, SoundCategory.PLAYERS, 0.6f, 1.8f);
        }
        if (!stop && ++sh.life < 50 && !sh.owner.isRemoved()) return false;
        PacketByteBuf b = PacketByteBufs.create();
        b.writeByte(1); b.writeInt(sh.id);
        near(sh.w, sh.pos, b, BLASTS);
        return true;
    }

    static void moveBomb(ServerPlayerEntity owner, St s) {
        ServerWorld w = s.bombWorld;
        Vec3d next = s.bombPos.add(s.bombVel);
        BlockHitResult bh = w.raycast(new RaycastContext(s.bombPos, next.add(s.bombVel.normalize().multiply(s.bombR * 0.5)), RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, owner));
        boolean touch = !w.getOtherEntities(owner, Box.of(next, s.bombR * 2, s.bombR * 2, s.bombR * 2),
                e -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator() && e.getBoundingBox().getCenter().distanceTo(next) < s.bombR + 0.5).isEmpty();
        s.bombPos = bh.getType() != HitResult.Type.MISS ? bh.getPos() : next;
        if (bh.getType() == HitResult.Type.MISS && !touch && ++s.bombLife < 200) { sendBomb(s, owner == null ? -1 : owner.getId(), 1); return; }
        // Detonation: one huge blast plus heavy damage to everything inside its reach.
        Vec3d at = s.bombPos;
        float mult = owner == null ? 1 : mult(s.flags);
        w.createExplosion(owner, at.x, at.y, at.z, Math.min(10, (2.5f + s.bombR * 1.2f) * (mult > 1 ? 1.2f : 1)), false, World.ExplosionSourceType.MOB);
        double reach = s.bombR * 2 + 3;
        for (Entity e : w.getOtherEntities(owner, Box.of(at, reach * 2, reach * 2, reach * 2), e -> e instanceof LivingEntity && e.isAlive()))
            if (e.getPos().distanceTo(at) < reach) {
                e.timeUntilRegen = 0;
                e.damage(owner != null ? w.getDamageSources().playerAttack(owner) : w.getDamageSources().magic(), (8 + s.bombR * 4) * mult);
            }
        fx(w, FX_BURST, at, s.bombR * 3 + 4, 0x80D0FF, -1);
        fx(w, FX_DOME, at, s.bombR * 2.5f + 4, 0x80D0FF, -1);
        fx(w, FX_IMPACT, at, s.bombR * 2, 0xE0F8FF, -1);
        w.playSound(null, at.x, at.y, at.z, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.PLAYERS, 4, 0.5f);
        sendBomb(s, owner == null ? -1 : owner.getId(), 2);
        s.bombLife = 0;
        s.bombCd = 600;
    }

    static void sendBomb(St s, int owner, int state) {
        PacketByteBuf b = PacketByteBufs.create();
        b.writeInt(owner); b.writeByte(state); b.writeDouble(s.bombPos.x); b.writeDouble(s.bombPos.y); b.writeDouble(s.bombPos.z); b.writeFloat(s.bombR);
        near(s.bombWorld, s.bombPos, b, BOMB);
    }

    static void teleport(ServerPlayerEntity p, St s) {
        if (!unlocked(p, TP_NEED)) { p.sendMessage(Text.literal("Instant Transmission needs " + TP_NEED + " max Ki.").formatted(Formatting.RED), true); return; }
        if (cooling(p, s.tpCd)) return;
        if (s.ki < 30 && !p.isCreative()) { p.sendMessage(Text.literal("Not enough Ki!").formatted(Formatting.RED), true); return; }
        ServerWorld w = p.getServerWorld();
        Vec3d eye = p.getEyePos(), look = p.getRotationVec(1), far = eye.add(look.multiply(100));
        BlockHitResult bh = w.raycast(new RaycastContext(eye, far, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, p));
        EntityHitResult eh = ProjectileUtil.raycast(p, eye, bh.getPos(), p.getBoundingBox().stretch(look.multiply(100)).expand(1), e -> !e.isSpectator() && e.canHit(), 100 * 100);
        Vec3d dest;
        float yaw = p.getYaw(), pitch = p.getPitch();
        if (eh != null) { // locked on: appear right behind the target, facing its back
            Entity t = eh.getEntity();
            dest = t.getPos().subtract(Vec3d.fromPolar(0, t.getYaw()).multiply(t.getWidth() / 2 + 1.2));
            yaw = t.getYaw(); pitch = 15;
        } else if (bh.getType() != HitResult.Type.MISS) {
            Direction side = bh.getSide();
            dest = bh.getPos().add(side.getOffsetX() * 0.5, side == Direction.DOWN ? -1.9 : 0, side.getOffsetZ() * 0.5);
        } else dest = eye.add(look.multiply(30)).subtract(0, p.getStandingEyeHeight(), 0); // open sky: dash 30 blocks
        Box box = p.getBoundingBox().offset(dest.subtract(p.getPos()));
        int up = 0;
        while (up < 3 && !w.isSpaceEmpty(p, box.offset(0, up, 0))) up++;
        if (up == 3) { p.sendMessage(Text.literal("No room there.").formatted(Formatting.GRAY), true); return; }
        dest = dest.add(0, up, 0);
        Vec3d from = p.getPos();
        fx(w, FX_TELEPORT, from, 1, 0xBFF4FF, -1);
        sound(p, from, SoundEvents.ENTITY_ENDERMAN_TELEPORT, 0.8f, 1.8f);
        fx(w, FX_STREAK, from.add(0, 1, 0), dest.add(0, 1, 0), 1, 0xBFF4FF, p.getId());
        p.teleport(w, dest.x, dest.y, dest.z, yaw, pitch);
        p.fallDistance = 0;
        fx(w, FX_TELEPORT, dest, 1, 0xBFF4FF, -1);
        sound(p, dest, SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, 1.5f, 1.6f);
        spend(p, s, 30);
        s.tpCd = 60; s.tpPose = 15; s.flags |= TP_POSE;
    }

    /** Ultra Instinct: the body dodges any attack by itself, sidestepping and leaving an afterimage. */
    static boolean dodge(LivingEntity e, net.minecraft.entity.damage.DamageSource src, float amt) {
        if (!(e instanceof ServerPlayerEntity p)) return true;
        St s = states.get(p.getUuid());
        Entity by = src.getAttacker() != null ? src.getAttacker() : src.getSource();
        if (s != null && Forms.of(s.flags) == Forms.EGO && by != null && by != p) s.ki = Math.min(max(p), s.ki + 6); // Ultra Ego feeds on hits
        if (s == null || Forms.of(s.flags) != Forms.UI || by == null || by == p || src.isIn(DamageTypeTags.BYPASSES_INVULNERABILITY)) return true;
        if (s.ki < 8 && !p.isCreative()) return true;
        spend(p, s, 8);
        ServerWorld w = p.getServerWorld();
        Vec3d from = p.getPos(), away = from.subtract(by.getPos()).multiply(1, 0, 1);
        if (away.lengthSquared() < 1e-4) away = new Vec3d(1, 0, 0);
        Vec3d side = new Vec3d(-away.z, 0, away.x).normalize().multiply(p.getRandom().nextBoolean() ? 2.5 : -2.5);
        for (Vec3d step : new Vec3d[]{side, side.negate(), away.normalize().multiply(2)})
            if (w.isSpaceEmpty(p, p.getBoundingBox().offset(step))) { p.teleport(w, from.x + step.x, from.y, from.z + step.z, p.getYaw(), p.getPitch()); break; }
        fx(w, FX_AFTERIMAGE, from, 1, 0xC8DCFF, -1);
        sound(p, from, SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, 1, 1.8f);
        sound(p, from, SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, 1, 2f);
        return false;
    }

    static void sound(ServerPlayerEntity p, Vec3d at, SoundEvent ev, float vol, float pitch) {
        p.getServerWorld().playSound(null, at.x, at.y, at.z, ev, SoundCategory.PLAYERS, vol, pitch);
    }

    static void fx(ServerWorld w, int kind, Vec3d at, float size, int color, int owner) { fx(w, kind, at, at, size, color, owner); }

    static void fx(ServerWorld w, int kind, Vec3d at, Vec3d to, float size, int color, int owner) {
        PacketByteBuf b = PacketByteBufs.create();
        b.writeByte(kind); b.writeDouble(at.x); b.writeDouble(at.y); b.writeDouble(at.z); b.writeDouble(to.x); b.writeDouble(to.y); b.writeDouble(to.z);
        b.writeFloat(size); b.writeInt(color); b.writeInt(owner);
        near(w, at, b, FX);
    }

    static void near(ServerWorld w, Vec3d at, PacketByteBuf b, CustomPayload.Id<Raw> id) {
        Raw r = Raw.of(id, b);
        for (ServerPlayerEntity o : w.getPlayers()) if (o.squaredDistanceTo(at) < 160 * 160) ServerPlayNetworking.send(o, r);
    }
}
