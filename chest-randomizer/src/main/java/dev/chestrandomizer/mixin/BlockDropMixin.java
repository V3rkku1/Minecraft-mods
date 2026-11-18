package dev.chestrandomizer.mixin;

import dev.chestrandomizer.ChestRandomizer;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

// Only drops from a player mining; explosions, water and pistons drop normally.
@Mixin(Block.class)
public class BlockDropMixin {
    @Inject(method = "getDroppedStacks(Lnet/minecraft/block/BlockState;Lnet/minecraft/server/world/ServerWorld;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/entity/BlockEntity;Lnet/minecraft/entity/Entity;Lnet/minecraft/item/ItemStack;)Ljava/util/List;",
            at = @At("RETURN"), cancellable = true)
    private static void chestrandomizer$randomize(BlockState state, ServerWorld world, BlockPos pos, BlockEntity be, Entity entity, ItemStack tool,
                                                  CallbackInfoReturnable<List<ItemStack>> cir) {
        if (!(entity instanceof PlayerEntity) || !ChestRandomizer.lootOn(world)) return;
        // Stacks with NBT (shulker boxes with contents, named blocks) stay as-is so their contents are never lost.
        cir.setReturnValue(cir.getReturnValue().stream().map(s -> s.hasNbt() ? s : ChestRandomizer.randomize(s, world.random)).toList());
    }
}
