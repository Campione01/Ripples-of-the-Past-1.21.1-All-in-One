package rotp.addons.d4c.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.d4c.D4CCorpseAssembly;

@Mixin(ShapelessRecipe.class)
public abstract class CorpseShapelessRecipeMixin {
    @Inject(method = "matches(Lnet/minecraft/world/item/crafting/CraftingInput;Lnet/minecraft/world/level/Level;)Z",
            at = @At("RETURN"), cancellable = true)
    private void d4c$checkIngredients(CraftingInput input, Level level, CallbackInfoReturnable<Boolean> result) {
        if (!result.getReturnValueZ() || !(level instanceof ServerLevel server)) return;
        var recipe = (ShapelessRecipe) (Object) this;
        var output = recipe.getResultItem(level.registryAccess());
        if (D4CCorpseAssembly.isAssembly(output) && !D4CCorpseAssembly.canPreview(input, output.getItem(), server)) {
            result.setReturnValue(false);
        }
    }
}
