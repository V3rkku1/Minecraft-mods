package dev.chestrandomizer;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.block.BarrelBlock;
import net.minecraft.block.BlockState;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;

public class ChestRandomizer implements ModInitializer {
    @Override
    public void onInitialize() {
        // Runs before vanilla opens the container, so the player sees the randomized items.
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            BlockPos pos = hit.getBlockPos();
            BlockState state = world.getBlockState(pos);
            if (!(world instanceof ServerWorld sw) || hand != Hand.MAIN_HAND || player.isSpectator()
                    || player.shouldCancelInteraction() && !player.getMainHandStack().isEmpty()) // sneak-placing, not opening
                return ActionResult.PASS;
            // getInventory covers both halves of a double chest
            Inventory inv = state.getBlock() instanceof ChestBlock c ? ChestBlock.getInventory(c, state, world, pos, true)
                    : state.getBlock() instanceof BarrelBlock || state.getBlock() instanceof ShulkerBoxBlock ? (Inventory) world.getBlockEntity(pos)
                    : null;
            if (inv == null) return ActionResult.PASS;
            for (int i = 0; i < inv.size(); i++) {
                ItemStack old = inv.getStack(i); // also rolls unopened loot tables first
                if (old.isEmpty()) continue;
                var item = Registries.ITEM.getRandom(sw.random).map(e -> e.value()).filter(it -> it != Items.AIR).orElse(Items.STONE);
                inv.setStack(i, new ItemStack(item, Math.min(old.getCount(), item.getMaxCount())));
            }
            return ActionResult.PASS;
        });
    }
}
