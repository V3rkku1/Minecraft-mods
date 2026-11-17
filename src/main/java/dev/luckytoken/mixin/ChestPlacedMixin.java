package dev.luckytoken.mixin;

import dev.luckytoken.LuckyToken;
import net.minecraft.block.BarrelBlock;
import net.minecraft.block.BlockState;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Fabric API 1.20.1 has no block-placed event, so record who placed each chest/barrel/shulker box here.
@Mixin({ChestBlock.class, BarrelBlock.class, ShulkerBoxBlock.class})
public class ChestPlacedMixin {
    @Inject(method = "onPlaced", at = @At("HEAD"))
    private void luckytoken$placed(World world, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack, CallbackInfo ci) {
        if (world instanceof ServerWorld sw) LuckyToken.Opened.get(sw).placed(world, pos, placer);
    }
}
