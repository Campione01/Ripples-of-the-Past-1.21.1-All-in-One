package rotp.core.mixin.gametest;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.core.gametest.GameTestChunkMargin;

import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestRunner;

@Mixin(GameTestInfo.class)
public abstract class GameTestInfoMixin {
	@Inject(method = "finish", at = @At("RETURN"))
	private void jojo_ripples$releaseFinishedTestMargin(CallbackInfo ci) {
		GameTestChunkMargin.release((GameTestInfo) (Object) this);
	}

	@WrapMethod(method = "tick")
	private void jojo_ripples$releaseMarginsOnRunnerError(GameTestRunner runner, Operation<Void> original) {
		try {
			original.call(runner);
		}
		catch (RuntimeException | Error failure) {
			if (runner != null) {
				GameTestChunkMargin.release(runner.getTestInfos());
			}
			throw failure;
		}
	}
}
