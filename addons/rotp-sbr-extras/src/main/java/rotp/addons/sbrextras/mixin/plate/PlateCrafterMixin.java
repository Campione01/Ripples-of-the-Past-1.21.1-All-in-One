package rotp.addons.sbrextras.mixin.plate;

import java.util.Optional;

import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CrafterBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.addons.sbrextras.plate.PlateRecipe;

@Mixin(CrafterBlock.class)
abstract class PlateCrafterMixin {
    // RecipeCache also remembers misses. A grid first tried while supply was off must recover on re-enable.
    @Inject(method = "getPotentialResults", at = @At("RETURN"), cancellable = true)
    private static void extras$plateMiss(Level level, CraftingInput input,
            CallbackInfoReturnable<Optional<RecipeHolder<CraftingRecipe>>> result) {
        if (result.getReturnValue().isEmpty() && input.width() == 3 && input.height() == 2) {
            var id = ExtrasAddon.id("number_plate");
            var holder = level.getRecipeManager().byKey(id);
            if (holder.isPresent() && holder.get().value() instanceof PlateRecipe recipe && recipe.matches(input, level)) {
                result.setReturnValue(Optional.of(new RecipeHolder<>(id, recipe)));
            }
        }
    }
}
