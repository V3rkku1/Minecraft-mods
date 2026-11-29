package dev.chestrandomizer.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.chestrandomizer.ChestRandomizer;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.recipe.Recipe;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Furnace, smoker and blast furnace. Both the "does the output slot fit" check and the actual smelt
// randomize the same way, so a stack of random output keeps growing like normal.
@Mixin(AbstractFurnaceBlockEntity.class)
public class FurnaceMixin {
    // canAcceptRecipeOutput/craftRecipe are static and get no world; tick (their only caller) sets it first.
    @Unique private static World chestrandomizer$world;

    @Inject(method = "tick", at = @At("HEAD"))
    private static void chestrandomizer$setWorld(World world, BlockPos pos, BlockState state, AbstractFurnaceBlockEntity be, CallbackInfo ci) {
        chestrandomizer$world = world;
    }

    @ModifyExpressionValue(method = {"canAcceptRecipeOutput", "craftRecipe"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/recipe/Recipe;getOutput(Lnet/minecraft/registry/DynamicRegistryManager;)Lnet/minecraft/item/ItemStack;"))
    private static ItemStack chestrandomizer$randomize(ItemStack result, @Local(argsOnly = true) Recipe<?> recipe) {
        return ChestRandomizer.randomizeRecipe(result, chestrandomizer$world, recipe.getId());
    }
}
