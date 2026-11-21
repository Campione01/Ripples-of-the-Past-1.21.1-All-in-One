package rotp.core.mixin.gametest;

import java.util.Collection;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import rotp.core.gametest.GameTestChunkMargin;

import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.server.level.ServerLevel;

@Mixin(GameTestRunner.class)
public abstract class GameTestRunnerMixin {
	@Shadow @Final private ServerLevel level;

	@Inject(method = "createStructuresForBatch", at = @At("RETURN"))
	private void jojo_ripples$holdBatchMargins(Collection<GameTestInfo> batch,
			CallbackInfoReturnable<Collection<GameTestInfo>> cir) {
		GameTestChunkMargin.prepare(level, cir.getReturnValue());
	}

	@WrapMethod(method = "runBatch")
	private void jojo_ripples$releaseMarginsOnSetupError(int index, Operation<Void> original) {
		try {
			original.call(index);
		}
		catch (RuntimeException | Error failure) {
			GameTestChunkMargin.release(((GameTestRunner) (Object) this).getTestInfos());
			throw failure;
		}
	}

	@WrapMethod(method = "stop")
	private void jojo_ripples$releaseAbortedTestMargins(Operation<Void> original) {
		try {
			original.call();
		}
		finally {
			GameTestChunkMargin.release(((GameTestRunner) (Object) this).getTestInfos());
		}
	}
}
