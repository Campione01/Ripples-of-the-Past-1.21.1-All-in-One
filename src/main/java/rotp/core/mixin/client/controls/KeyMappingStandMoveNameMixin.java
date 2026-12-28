package rotp.core.mixin.client.controls;

import java.util.function.Supplier;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import rotp.core.client.input.controlscheme.StandMoveKey;
import rotp.core.impl.stands.StandInitCrazyDiamond;
import rotp.core.powersystem.MovesetBuilder;

import net.minecraft.client.KeyMapping;
import net.minecraft.network.chat.Component;

// the game looks up a text's key among its key mappings alone
@Mixin(KeyMapping.class)
public abstract class KeyMappingStandMoveNameMixin {
	@Inject(method = "createNameSupplier", at = @At("HEAD"), cancellable = true)
	private static void jojo_ripples$standMoveKey(String name, CallbackInfoReturnable<Supplier<Component>> cir) {
		if (name.equals(MovesetBuilder.MANUAL_CONTROL_KEY_NAME)) {
			cir.setReturnValue(StandMoveKey::manualControl);
		}
		else if (name.equals(StandInitCrazyDiamond.UNCRAFT_KEY_NAME)) {
			cir.setReturnValue(StandMoveKey::uncraft);
		}
	}
}
