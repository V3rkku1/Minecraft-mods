package dev.firearms;

import net.minecraft.block.BlockState;
import net.minecraft.client.item.TooltipContext;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.sound.SoundEvent;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.List;

/** Ammo lives in the stack's NBT ("Ammo", missing = full), a running reload as its end time ("Reload"). Reserve ammo is unlimited. */
public class GunItem extends Item {
    /** delay = ticks between shots, spreads in radians, recoil in degrees, zoom = FOV multiplier while aiming. */
    public record Spec(int mag, float damage, int delay, boolean auto, int reloadTicks, double falloffStart, double range,
                       float hipSpread, float adsSpread, float recoil, float zoom, SoundEvent shot, SoundEvent reload) {
        /** Full damage up close, falling off linearly to half at max range; headshots double it. */
        public float damageAt(double dist, boolean head) {
            double f = dist <= falloffStart ? 1 : 1 - 0.5 * Math.min(1, (dist - falloffStart) / (range - falloffStart));
            return (float) (damage * f * (head ? 2 : 1));
        }
    }

    public final Spec spec;

    public GunItem(Spec spec) { super(new Item.Settings().maxCount(1)); this.spec = spec; }

    public static int ammo(ItemStack s) {
        NbtCompound n = s.getNbt();
        return n != null && n.contains("Ammo") ? n.getInt("Ammo") : ((GunItem) s.getItem()).spec.mag;
    }

    public static long reloadEnd(ItemStack s) { NbtCompound n = s.getNbt(); return n == null ? 0 : n.getLong("Reload"); }

    @Override
    public void inventoryTick(ItemStack s, World w, Entity e, int slot, boolean selected) {
        if (w.isClient || reloadEnd(s) == 0) return;
        if (!selected) s.getNbt().remove("Reload"); // switching weapons cancels the reload
        else if (w.getTime() >= reloadEnd(s)) { s.getNbt().putInt("Ammo", spec.mag); s.getNbt().remove("Reload"); }
    }

    @Override public boolean allowNbtUpdateAnimation(PlayerEntity p, Hand h, ItemStack a, ItemStack b) { return false; } // ammo changes shouldn't re-draw the gun
    @Override public boolean canMine(BlockState state, World world, BlockPos pos, PlayerEntity miner) { return false; }

    @Override
    public void appendTooltip(ItemStack s, World w, List<Text> t, TooltipContext c) {
        t.add(Text.literal(ammo(s) + " / " + spec.mag).formatted(Formatting.GRAY));
        t.add(Text.literal("Left click: fire · Right click: aim · R: reload").formatted(Formatting.DARK_GRAY));
    }
}
