package dev.hyrulegear;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.UseAction;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/** Sneak + right click picks a song; hold right click to play it through, and its magic happens at the last note. */
public class OcarinaItem extends Item {
    static final int TICKS_PER_NOTE = 5;

    /** Notes are note-block steps (0 = F#3 .. 24 = F#5). Original melodies. */
    enum Song {
        SUN("Song of the Sun", 9, 13, 16, 21, 16, 13, 21),
        STORM("Song of Storms", 4, 6, 4, 11, 9, 6, 4, 11),
        HEALING("Song of Healing", 16, 14, 11, 9, 11, 14, 16),
        HOMEWARD("Song of Home", 11, 9, 4, 9, 11, 16, 11);

        final String title;
        final int[] notes;
        Song(String title, int... notes) { this.title = title; this.notes = notes; }
    }

    public OcarinaItem(Settings settings) { super(settings); }

    static Song song(ItemStack stack) { return Song.values()[Math.floorMod(stack.getOrCreateNbt().getInt("Song"), Song.values().length)]; }

    @Override public UseAction getUseAction(ItemStack stack) { return UseAction.TOOT_HORN; }
    @Override public int getMaxUseTime(ItemStack stack) { return song(stack).notes.length * TICKS_PER_NOTE; }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        ItemStack stack = user.getStackInHand(hand);
        if (user.isSneaking()) {
            stack.getOrCreateNbt().putInt("Song", (song(stack).ordinal() + 1) % Song.values().length);
            user.sendMessage(Text.literal("♪ " + song(stack).title), true);
            return TypedActionResult.success(stack, world.isClient);
        }
        user.setCurrentHand(hand);
        return TypedActionResult.consume(stack);
    }

    @Override
    public void usageTick(World world, LivingEntity user, ItemStack stack, int remaining) {
        int used = getMaxUseTime(stack) - remaining;
        if (!(world instanceof ServerWorld sw) || used % TICKS_PER_NOTE != 0) return;
        int note = song(stack).notes[used / TICKS_PER_NOTE];
        world.playSound(null, user.getX(), user.getEyeY(), user.getZ(), SoundEvents.BLOCK_NOTE_BLOCK_FLUTE.value(), SoundCategory.PLAYERS, 2f, (float) Math.pow(2, (note - 12) / 12.0));
        sw.spawnParticles(ParticleTypes.NOTE, user.getX(), user.getEyeY() + 0.6, user.getZ(), 1, note / 24.0, 0, 0, 1);
    }

    @Override
    public ItemStack finishUsing(ItemStack stack, World world, LivingEntity user) {
        if (!(world instanceof ServerWorld sw) || !(user instanceof ServerPlayerEntity p)) return stack;
        switch (song(stack)) {
            case SUN -> {
                long t = sw.getTimeOfDay(), day = t - Math.floorMod(t, 24000);
                sw.setTimeOfDay(Math.floorMod(t, 24000) < 12000 ? day + 13000 : day + 25000); // noon side -> night, night -> next morning
            }
            case STORM -> {
                if (sw.isRaining()) sw.setWeather(12000, 0, false, false);
                else sw.setWeather(0, 6000, true, true);
            }
            case HEALING -> {
                for (PlayerEntity o : sw.getEntitiesByClass(PlayerEntity.class, p.getBoundingBox().expand(8), o -> true)) {
                    o.heal(8);
                    o.addStatusEffect(new StatusEffectInstance(StatusEffects.REGENERATION, 200, 1));
                }
                sw.spawnParticles(ParticleTypes.HEART, p.getX(), p.getY() + 1, p.getZ(), 12, 2, 0.5, 2, 0);
            }
            case HOMEWARD -> {
                BlockPos bed = p.getSpawnPointPosition();
                ServerWorld dest = bed == null ? null : sw.getServer().getWorld(p.getSpawnPointDimension());
                Vec3d to = dest == null ? null : PlayerEntity.findRespawnPosition(dest, bed, p.getSpawnAngle(), p.isSpawnForced(), true).orElse(null);
                if (to == null) { dest = sw.getServer().getOverworld(); to = Vec3d.ofBottomCenter(dest.getSpawnPos()); }
                p.teleport(dest, to.x, to.y, to.z, p.getYaw(), p.getPitch());
                dest.playSound(null, to.x, to.y, to.z, SoundEvents.ENTITY_ENDERMAN_TELEPORT, SoundCategory.PLAYERS, 1f, 1f);
            }
        }
        p.getItemCooldownManager().set(this, 100);
        return stack;
    }
}
