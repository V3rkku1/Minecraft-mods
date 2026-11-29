package dev.energywave;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.sound.MovingSoundInstance;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class EnergyWaveClient implements ClientModInitializer {
    private static final Map<UUID, BeamSound> sounds = new HashMap<>();

    @Override
    public void onInitializeClient() {
        WorldRenderEvents.AFTER_TRANSLUCENT.register(BeamRenderer::render);
        ClientTickEvents.END_CLIENT_TICK.register(EnergyWaveClient::tickSounds);
    }

    /** Charge hum and beam roar follow each player and stop the moment they let go. */
    private static void tickSounds(MinecraftClient mc) {
        if (mc.world == null) { sounds.clear(); return; }
        for (AbstractClientPlayerEntity p : mc.world.getPlayers()) {
            int t = Beam.useTicks(p);
            boolean firing = Beam.firing(t);
            BeamSound cur = sounds.get(p.getUuid());
            if (!Beam.charging(t) && !firing) { sounds.remove(p.getUuid()); continue; }
            if (cur != null && cur.firing == firing) continue;
            BeamSound s = new BeamSound(p, firing);
            sounds.put(p.getUuid(), s);
            mc.getSoundManager().play(s);
        }
        sounds.keySet().removeIf(id -> mc.world.getPlayerByUuid(id) == null);
    }

    private static class BeamSound extends MovingSoundInstance {
        final AbstractClientPlayerEntity player;
        final boolean firing;

        BeamSound(AbstractClientPlayerEntity player, boolean firing) {
            super(firing ? EnergyWave.BEAM : EnergyWave.CHARGE, SoundCategory.PLAYERS, SoundInstance.createRandom());
            this.player = player;
            this.firing = firing;
            repeat = firing;
            volume = firing ? 2f : 1f;
            x = player.getX(); y = player.getY(); z = player.getZ();
        }

        @Override
        public void tick() {
            int t = Beam.useTicks(player);
            if (player.isRemoved() || (firing ? !Beam.firing(t) : !Beam.charging(t))) { setDone(); return; }
            x = player.getX(); y = player.getY(); z = player.getZ();
        }
    }
}
