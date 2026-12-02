package dev.hyrulegear;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.particle.ParticleTypes;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Spins any player whose charged Master Sword was just released. Read from the synced item-use state, so no packets. */
public class SpinAnimation {
    static final int TICKS = 8;
    private static final Map<UUID, Boolean> charged = new HashMap<>();
    private static final Map<UUID, Long> start = new HashMap<>();

    static void tick(MinecraftClient mc) {
        if (mc.world == null) { charged.clear(); start.clear(); return; }
        long now = mc.world.getTime();
        for (AbstractClientPlayerEntity p : mc.world.getPlayers()) {
            boolean c = p.getActiveItem().isOf(HyruleGear.MASTER_SWORD) && p.getItemUseTime() >= MasterSwordItem.CHARGE;
            if (Boolean.TRUE.equals(charged.put(p.getUuid(), c)) && !c && p.isHolding(HyruleGear.MASTER_SWORD)) start.put(p.getUuid(), now);
            Long s = start.get(p.getUuid());
            if (s != null && now - s <= TICKS) { // sweep trail follows the blade round
                double a = Math.toRadians(p.bodyYaw + angle(p, 0) + 60);
                mc.world.addParticle(ParticleTypes.SWEEP_ATTACK, p.getX() - Math.sin(a) * 1.8, p.getY() + 1, p.getZ() + Math.cos(a) * 1.8, 0, 0, 0);
            }
        }
        start.values().removeIf(s -> now - s > TICKS);
        charged.keySet().removeIf(id -> mc.world.getPlayerByUuid(id) == null);
    }

    /** Extra body yaw in degrees, eased out over the spin; 0 when not spinning. */
    public static float angle(AbstractClientPlayerEntity p, float tickDelta) {
        Long s = start.get(p.getUuid());
        if (s == null) return 0;
        float t = Math.min(1, (p.getWorld().getTime() - s + tickDelta) / TICKS);
        return 360 * (1 - (1 - t) * (1 - t));
    }
}
