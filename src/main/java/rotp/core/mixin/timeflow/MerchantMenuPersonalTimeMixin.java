package rotp.core.mixin.timeflow;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.trading.Merchant;

import rotp.core.api.time.EntityTimeRates;

@Mixin(MerchantMenu.class)
public abstract class MerchantMenuPersonalTimeMixin {
	@Shadow @Final private Merchant trader;

	@Inject(method = "stillValid", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$closeTradeDuringPersonalStop(CallbackInfoReturnable<Boolean> cir) {
		if (trader instanceof Entity entity && EntityTimeRates.isPersonallyFrozen(entity)) cir.setReturnValue(false);
	}
}
