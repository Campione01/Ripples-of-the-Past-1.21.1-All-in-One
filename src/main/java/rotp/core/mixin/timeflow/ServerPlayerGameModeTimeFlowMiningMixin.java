package rotp.core.mixin.timeflow;

import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;

import rotp.core.subsystems.time.TimeFlowPlayerActions;

@Mixin(ServerPlayerGameMode.class)
public abstract class ServerPlayerGameModeTimeFlowMiningMixin {
	@Unique private static final String BLOCK_PROGRESS = "Lnet/minecraft/world/level/block/state/BlockState;"
			+ "getDestroyProgress(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/BlockGetter;"
			+ "Lnet/minecraft/core/BlockPos;)F";

	@Shadow @Final protected ServerPlayer player;
	@Shadow private int gameTicks;
	@Shadow private boolean isDestroyingBlock;
	@Shadow private boolean hasDelayedDestroy;
	@Shadow private int destroyProgressStart;

	@Unique private float jojo_ripples$miningRate = 1.0F;
	@Unique private double jojo_ripples$clockOffset;
	@Unique private double jojo_ripples$destroyStartOffset;
	@Unique private double jojo_ripples$delayedStartOffset;

	@Inject(method = "tick", at = @At("HEAD"))
	private void jojo_ripples$advanceMiningClock(CallbackInfo ci) {
		jojo_ripples$miningRate = TimeFlowPlayerActions.updateMiningAttribute(player);
		if (isDestroyingBlock || hasDelayedDestroy) {
			jojo_ripples$clockOffset += jojo_ripples$miningRate - 1.0;
		}
		else {
			jojo_ripples$clockOffset = 0.0;
		}
	}

	@Inject(method = "handleBlockBreakAction", at = @At("HEAD"))
	private void jojo_ripples$refreshMiningRate(BlockPos pos, Action action, Direction face, int height, int sequence, CallbackInfo ci) {
		jojo_ripples$miningRate = TimeFlowPlayerActions.updateMiningAttribute(player);
	}

	@Inject(method = "handleBlockBreakAction", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD, shift = At.Shift.AFTER,
			target = "Lnet/minecraft/server/level/ServerPlayerGameMode;destroyProgressStart:I"))
	private void jojo_ripples$beginMiningClock(BlockPos pos, Action action, Direction face, int height, int sequence, CallbackInfo ci) {
		// The starting packet contributes its own initial step, in addition to elapsed game-mode ticks.
		jojo_ripples$destroyStartOffset = jojo_ripples$clockOffset - (jojo_ripples$miningRate - 1.0);
	}

	@Inject(method = "handleBlockBreakAction", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD, shift = At.Shift.AFTER,
			target = "Lnet/minecraft/server/level/ServerPlayerGameMode;delayedTickStart:I"))
	private void jojo_ripples$continueDelayedMiningClock(BlockPos pos, Action action, Direction face, int height, int sequence,
			CallbackInfo ci) {
		jojo_ripples$delayedStartOffset = jojo_ripples$destroyStartOffset;
	}

	@ModifyExpressionValue(method = "handleBlockBreakAction",
			at = @At(value = "INVOKE", target = BLOCK_PROGRESS, ordinal = 1))
	private float jojo_ripples$applyMiningClockOnStop(float progressPerTick) {
		return jojo_ripples$applyMiningClock(progressPerTick, destroyProgressStart, jojo_ripples$destroyStartOffset);
	}

	@ModifyExpressionValue(method = "incrementDestroyProgress", at = @At(value = "INVOKE", target = BLOCK_PROGRESS))
	private float jojo_ripples$applyMiningClockOnTick(float progressPerTick, @Local(argsOnly = true) int startTick) {
		double startOffset = hasDelayedDestroy ? jojo_ripples$delayedStartOffset : jojo_ripples$destroyStartOffset;
		return jojo_ripples$applyMiningClock(progressPerTick, startTick, startOffset);
	}

	@Unique
	private float jojo_ripples$applyMiningClock(float progressPerTick, int startTick, double startOffset) {
		int vanillaTicks = gameTicks - startTick + 1;
		double elapsed = vanillaTicks + jojo_ripples$clockOffset - startOffset;
		// Vanilla multiplies by vanillaTicks next. Replace the current field rate with its elapsed average.
		return (float) (progressPerTick * (elapsed / (vanillaTicks * (double) jojo_ripples$miningRate)));
	}
}
