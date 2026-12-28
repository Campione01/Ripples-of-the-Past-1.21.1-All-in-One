package rotp.addons.anubis.mixin;

import java.util.List;
import java.util.Optional;

import javax.annotation.Nullable;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.anubis.dwelling.HostRules;

/** The sword the spirit lives in is nobody's ingredient: two worn swords make one new one, and an iron one melts. */
@Mixin(RecipeManager.class)
abstract class RecipeManagerMixin {
    // The other ways to ask for one recipe end here.
    @Inject(method = "getRecipeFor(Lnet/minecraft/world/item/crafting/RecipeType;Lnet/minecraft/world/item/crafting/RecipeInput;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/crafting/RecipeHolder;)Ljava/util/Optional;",
            at = @At("HEAD"), cancellable = true)
    private <I extends RecipeInput, T extends Recipe<I>> void anubis$isNoIngredient(RecipeType<T> type, I input, Level level,
            @Nullable RecipeHolder<T> last, CallbackInfoReturnable<Optional<RecipeHolder<T>>> cir) {
        if (HostRules.usesUpItsHome(input)) {
            cir.setReturnValue(Optional.empty());
        }
    }

    // The smithing table and the stonecutter ask for all of them.
    @ModifyReturnValue(method = "getRecipesFor", at = @At("RETURN"))
    private <I extends RecipeInput, T extends Recipe<I>> List<RecipeHolder<T>> anubis$onlyWhatKeepsTheSpirit(
            List<RecipeHolder<T>> found, RecipeType<T> type, I input, Level level) {
        return found.isEmpty() || !HostRules.usesUpItsHome(input) ? found
                : found.stream().filter(recipe -> HostRules.keepsWhatLiesOnTheSword(recipe.value())).toList();
    }
}
