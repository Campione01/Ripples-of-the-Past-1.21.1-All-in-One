package rotp.addons.sbrextras.mixin.explosives;

import java.util.Optional;

import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CrafterBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.sbrextras.explosives.ExtrasItems;

@Mixin(CrafterBlock.class)
abstract class CrafterBlockMixin {
    // The vanilla crafter caches both hits and misses by stack alone, even across live edits.
    @Inject(method = "getPotentialResults", at = @At("HEAD"), cancellable = true)
    private static void extras$liveRecipes(Level level, CraftingInput input,
            CallbackInfoReturnable<Optional<RecipeHolder<CraftingRecipe>>> result) {
        boolean unpack = input.size() == 1 && (input.getItem(0).is(Items.TNT)
                || input.getItem(0).is(ExtrasItems.KAMIKAZE_BELT.get()));
        boolean build = input.size() == 9 && (input.getItem(4).is(Items.CLOCK)
                || input.getItem(4).is(ExtrasItems.EXPLOSIVE.get()));
        if (unpack || build) {
            result.setReturnValue(level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level));
        }
    }
}
