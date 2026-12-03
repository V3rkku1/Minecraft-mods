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
    public static final int CHARGE = 1, KAME_CHARGE = 2, KAME_FIRE = 4, SSJ = 8, UI = 16, TP_POSE = 32;
    public static final int SSJ_NEED = 150, TP_NEED = 200, UI_NEED = 300, MAX_CAP = 1000, KAME_MAX = 80;
    // Key actions sent by the client.
    public static final int A_CHARGE_ON = 0, A_CHARGE_OFF = 1, A_KAME_ON = 2, A_KAME_OFF = 3, A_SSJ = 4, A_UI = 5, A_TP = 6;
    // Effect kinds the client draws.
    public static final int FX_BURST = 0, FX_TELEPORT = 1, FX_IMPACT = 2, FX_AFTERIMAGE = 3;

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
    public static final CustomPayload.Id<Raw> STATE = packet("state", false), KI = packet("ki", false), BEAM = packet("beam", false), FX = packet("fx", false);

    static final class St { float ki = -1; int flags, sentFlags, charge, fire, fireLen, tpPose, tpCd, age; }
    static final Map<UUID, St> states = new HashMap<>();

    static float max(PlayerEntity p) { return p.getAttachedOrCreate(MAX); }

    static St st(ServerPlayerEntity p) {
        St s = states.computeIfAbsent(p.getUuid(), u -> new St());
        if (s.ki < 0) s.ki = max(p);
        return s;
    }

    @Override
    public void onInitialize() {
        ServerPlayNetworking.registerGlobalReceiver(KEY, (pl, ctx) -> {
            int a = pl.buf().readByte();
            ctx.server().execute(() -> key(ctx.player(), a));
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) tick(p);
        });
        ServerPlayConnectionEvents.DISCONNECT.register((h, s) -> states.remove(h.player.getUuid()));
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
            case A_KAME_ON -> {
                if ((s.flags & (KAME_FIRE | KAME_CHARGE)) != 0) return;
                s.flags |= KAME_CHARGE; s.charge = 0;
                sound(p, p.getPos(), SoundEvents.BLOCK_BEACON_POWER_SELECT, 1, 1.5f);
            }
            case A_KAME_OFF -> {
                if ((s.flags & KAME_CHARGE) == 0) return;
                s.flags = s.flags & ~KAME_CHARGE | KAME_FIRE;
                s.fire = s.fireLen = 20 + s.charge / 2;
                sound(p, p.getPos(), SoundEvents.ENTITY_WARDEN_SONIC_BOOM, 1.5f, 1.3f - s.charge / 200f);
                sound(p, p.getPos(), SoundEvents.ENTITY_LIGHTNING_BOLT_IMPACT, 1, 0.6f);
            }
            case A_SSJ -> form(p, s, SSJ, SSJ_NEED, "Super Saiyan", 0xFFD030);
            case A_UI -> form(p, s, UI, UI_NEED, "Ultra Instinct", 0xC8DCFF);
            case A_TP -> teleport(p, s);
        }
    }

    static void form(ServerPlayerEntity p, St s, int flag, int need, String name, int color) {
        if ((s.flags & flag) != 0) {
            s.flags &= ~flag;
            sound(p, p.getPos(), SoundEvents.BLOCK_BEACON_DEACTIVATE, 1, 1);
            return;
        }
        if (!unlocked(p, need)) { p.sendMessage(Text.literal(name + " needs " + need + " max Ki. Charge (C) and use Ki to grow it.").formatted(Formatting.RED), true); return; }
        if (s.ki < 20 && !p.isCreative()) { p.sendMessage(Text.literal("Not enough Ki!").formatted(Formatting.RED), true); return; }
        s.flags = s.flags & ~(SSJ | UI) | flag;
        ServerWorld w = p.getServerWorld();
        Vec3d at = p.getPos();
        sound(p, at, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, 1.2f, flag == UI ? 1.8f : 1.2f);
        sound(p, at, flag == UI ? SoundEvents.BLOCK_AMETHYST_BLOCK_RESONATE : SoundEvents.ITEM_TOTEM_USE, 1, flag == UI ? 0.8f : 1.3f);
        sound(p, at, SoundEvents.BLOCK_RESPAWN_ANCHOR_CHARGE, 1, 0.6f);
        fx(w, FX_BURST, at, 7, color, p.getId());
        // The power-up shockwave shoves everything nearby away.
        for (Entity e : w.getOtherEntities(p, p.getBoundingBox().expand(6), e -> e instanceof LivingEntity || e.isPushable())) {
            Vec3d d = e.getPos().subtract(at).add(0, 0.5, 0).normalize().multiply(1.4);
            e.addVelocity(d.x, 0.5, d.z);
            e.velocityModified = true;
        }
    }

    static void tick(ServerPlayerEntity p) {
        St s = st(p);
        float mx = max(p);
        s.age++;
        int form = s.flags & (SSJ | UI);
        boolean busy = (s.flags & (KAME_CHARGE | KAME_FIRE)) != 0;
        if ((s.flags & CHARGE) != 0) {
            s.ki += mx * 0.012f;
            p.setAttached(MAX, Math.min(MAX_CAP, mx + 0.02f)); // charging trains max ki: ~+25 a minute
            effect(p, StatusEffects.SLOWNESS, 2);
            if (s.age % 20 == 0) sound(p, p.getPos(), SoundEvents.BLOCK_BEACON_AMBIENT, 1, 1.6f);
        } else if (form == 0 && !busy) s.ki += mx * 0.002f;
        if (form != 0 && !p.isCreative()) s.ki -= form == SSJ ? 0.2f : 0.4f;
        if (form != 0 && s.ki <= 0) {
            s.flags &= ~(SSJ | UI);
            p.sendMessage(Text.literal("Out of Ki!").formatted(Formatting.RED), true);
            sound(p, p.getPos(), SoundEvents.BLOCK_BEACON_DEACTIVATE, 1, 0.7f);
        }
        if (s.age % 10 == 0 && form != 0) {
            int lv = form == UI ? 2 : 1;
            effect(p, StatusEffects.STRENGTH, lv);
            effect(p, StatusEffects.SPEED, lv);
            effect(p, StatusEffects.JUMP_BOOST, 1);
            effect(p, StatusEffects.RESISTANCE, lv - 1);
        }
        if ((s.flags & KAME_CHARGE) != 0) {
            if (s.charge < KAME_MAX && (p.isCreative() || s.ki >= 0.6f)) { s.charge++; spend(p, s, 0.6f); }
            effect(p, StatusEffects.SLOWNESS, 3);
            if (s.age % 8 == 0) sound(p, p.getPos(), SoundEvents.BLOCK_BEACON_AMBIENT, 1.2f, 0.8f + s.charge / 80f);
        }
        if ((s.flags & KAME_FIRE) != 0) {
            beam(p, s);
            if (--s.fire <= 0) s.flags &= ~KAME_FIRE;
        }
        if (s.tpCd > 0) s.tpCd--;
        if (s.tpPose > 0 && --s.tpPose == 0) s.flags &= ~TP_POSE;
        s.ki = Math.max(0, Math.min(max(p), s.ki));

        if (s.age % 2 == 0) {
            PacketByteBuf b = PacketByteBufs.create();
            b.writeFloat(s.ki); b.writeFloat(max(p));
            ServerPlayNetworking.send(p, Raw.of(KI, b));
        }
        if (s.flags != 0 || s.sentFlags != 0) {
            PacketByteBuf b = PacketByteBufs.create();
            b.writeInt(p.getId()); b.writeByte(s.flags); b.writeByte(s.charge);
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
        float mult = (s.flags & UI) != 0 ? 2f : (s.flags & SSJ) != 0 ? 1.5f : 1f;
        float width = (0.35f + power * 0.9f) * (mult > 1 ? 1.25f : 1);
        int age = s.fireLen - s.fire;
        Vec3d look = p.getRotationVec(1), start = p.getEyePos().add(0, -0.35, 0).add(look.multiply(0.9));
        BlockHitResult hit = w.raycast(new RaycastContext(start, start.add(look.multiply(64)), RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, p));
        Vec3d end = hit.getPos();
        if (age % 4 == 0) {
            float dmg = (4 + power * 16) * mult;
            for (Entity e : w.getOtherEntities(p, new Box(start, end).expand(width + 1), e -> e instanceof LivingEntity && e.isAlive())) {
                if (segDist(e.getBoundingBox().getCenter(), start, end) > width + e.getWidth() / 2 + 0.3) continue;
                e.timeUntilRegen = 0; // the beam hits every 4 ticks, faster than normal invulnerability
                e.damage(w.getDamageSources().playerAttack(p), dmg);
                e.addVelocity(look.x * 0.6, 0.15, look.z * 0.6);
                e.velocityModified = true;
            }
        }
        if (hit.getType() != HitResult.Type.MISS && age % 5 == 0) {
            w.createExplosion(p, end.x, end.y, end.z, (1.5f + power * 3f) * mult, false, World.ExplosionSourceType.MOB); // obeys mobGriefing
            fx(w, FX_IMPACT, end, width * 3, 0x60B0FF, -1);
        }
        if (age % 8 == 0) sound(p, p.getPos(), SoundEvents.BLOCK_BEACON_AMBIENT, 2, 1.8f);
        p.addVelocity(-look.x * 0.02, 0, -look.z * 0.02); // recoil
        effect(p, StatusEffects.SLOWNESS, 3);
        PacketByteBuf b = PacketByteBufs.create();
        b.writeInt(p.getId()); b.writeFloat((float) start.distanceTo(end)); b.writeFloat(width); b.writeByte(age); b.writeByte(s.fireLen);
        near(w, p.getPos(), b, BEAM);
    }

    static void teleport(ServerPlayerEntity p, St s) {
        if (!unlocked(p, TP_NEED)) { p.sendMessage(Text.literal("Instant Transmission needs " + TP_NEED + " max Ki.").formatted(Formatting.RED), true); return; }
        if (s.tpCd > 0) return;
        if (s.ki < 25 && !p.isCreative()) { p.sendMessage(Text.literal("Not enough Ki!").formatted(Formatting.RED), true); return; }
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
        } else { p.sendMessage(Text.literal("Nothing to lock on to.").formatted(Formatting.GRAY), true); return; }
        Box box = p.getBoundingBox().offset(dest.subtract(p.getPos()));
        int up = 0;
        while (up < 3 && !w.isSpaceEmpty(p, box.offset(0, up, 0))) up++;
        if (up == 3) { p.sendMessage(Text.literal("No room there.").formatted(Formatting.GRAY), true); return; }
        dest = dest.add(0, up, 0);
        Vec3d from = p.getPos();
        fx(w, FX_TELEPORT, from, 1, 0xBFF4FF, -1);
        sound(p, from, SoundEvents.ENTITY_ENDERMAN_TELEPORT, 0.8f, 1.8f);
        p.teleport(w, dest.x, dest.y, dest.z, yaw, pitch);
        p.fallDistance = 0;
        fx(w, FX_TELEPORT, dest, 1, 0xBFF4FF, -1);
        sound(p, dest, SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, 1.5f, 1.6f);
        spend(p, s, 25);
        s.tpCd = 10; s.tpPose = 15; s.flags |= TP_POSE;
    }

    /** Ultra Instinct: the body dodges any attack by itself, sidestepping and leaving an afterimage. */
    static boolean dodge(LivingEntity e, net.minecraft.entity.damage.DamageSource src, float amt) {
        if (!(e instanceof ServerPlayerEntity p)) return true;
        St s = states.get(p.getUuid());
        Entity by = src.getAttacker() != null ? src.getAttacker() : src.getSource();
        if (s == null || (s.flags & UI) == 0 || by == null || by == p || src.isIn(DamageTypeTags.BYPASSES_INVULNERABILITY)) return true;
        if (s.ki < 4 && !p.isCreative()) return true;
        spend(p, s, 4);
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

    static void fx(ServerWorld w, int kind, Vec3d at, float size, int color, int owner) {
        PacketByteBuf b = PacketByteBufs.create();
        b.writeByte(kind); b.writeDouble(at.x); b.writeDouble(at.y); b.writeDouble(at.z); b.writeFloat(size); b.writeInt(color); b.writeInt(owner);
        near(w, at, b, FX);
    }

    static void near(ServerWorld w, Vec3d at, PacketByteBuf b, CustomPayload.Id<Raw> id) {
        Raw r = Raw.of(id, b);
        for (ServerPlayerEntity o : w.getPlayers()) if (o.squaredDistanceTo(at) < 160 * 160) ServerPlayNetworking.send(o, r);
    }
}
