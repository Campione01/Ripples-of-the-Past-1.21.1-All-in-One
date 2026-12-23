package rotp.core.mixin.container.open_as_non_player;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.core.subsystems.entity_opencontainer.OpenContainerAsNonPlayer;

import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.RecipeBookMenu;

@Mixin(RecipeBookMenu.class)
public abstract class RecipeBookMenuMixin {

	/** A recipe is laid out of the player's bag, and what lay there before goes into it. */
	@Inject(method = "handlePlacement", at = @At("HEAD"), cancellable = true, require = 1)
	private void jojo_ripples$keepOutOfTheirBag(CallbackInfo ci) {
		if (OpenContainerAsNonPlayer.openerOf((AbstractContainerMenu) (Object) this) != null) {
			ci.cancel();
		}
	}
}
