package dev.casino;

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
import net.minecraft.util.math.Direction;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Builds the casino (the same one that spawns in the world, see Build) in front of you.
 * Creative mode or operators only, and it asks for a second click because it replaces everything in its area.
 */
class Blueprint extends Item {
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
                    + (Build.HALF * 2 + 1) + " x " + (Build.BACK + Build.FRONT + 1) + " block area in front of you.").formatted(Formatting.GOLD), false);
            return ActionResult.SUCCESS;
        }
        Direction f = p.getHorizontalFacing();
        new Build(w, ctx.getBlockPos().up().offset(f, Build.FRONT), f, null).build();
        w.playSound(null, p.getBlockPos(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundCategory.PLAYERS, 1, 1);
        p.sendMessage(Text.literal("Welcome to the Casino!").formatted(Formatting.GOLD, Formatting.BOLD), false);
        return ActionResult.SUCCESS;
    }
}
