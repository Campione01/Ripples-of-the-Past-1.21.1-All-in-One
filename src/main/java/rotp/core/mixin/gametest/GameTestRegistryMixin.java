package rotp.core.mixin.gametest;

import java.lang.reflect.Method;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import rotp.core.gametest.GameTestChunkMargin;
import rotp.core.gametest.NoGameTestChunkMargin;

import net.minecraft.gametest.framework.GameTestRegistry;
import net.minecraft.gametest.framework.TestFunction;

@Mixin(GameTestRegistry.class)
public abstract class GameTestRegistryMixin {
	@Inject(method = "turnMethodIntoTestFunction", at = @At("RETURN"))
	private static void jojo_ripples$readChunkMarginOptOut(Method method, CallbackInfoReturnable<TestFunction> cir) {
		if (method.isAnnotationPresent(NoGameTestChunkMargin.class)) {
			GameTestChunkMargin.optOut(cir.getReturnValue());
		}
	}
}
