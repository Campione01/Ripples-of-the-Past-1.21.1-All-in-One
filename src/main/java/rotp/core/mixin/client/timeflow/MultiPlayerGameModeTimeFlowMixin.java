package rotp.core.mixin.client.timeflow;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import rotp.core.subsystems.time.TimeFlowPlayerActions;
import rotp.core.subsystems.time.TimeFlowProgress;

@Mixin(MultiPlayerGameMode.class)
public abstract class MultiPlayerGameModeTimeFlowMixin {
	@Shadow @Final private Minecraft minecraft;
	@Shadow private int destroyDelay;

	@Unique private double jojo_ripples$breakPauseFraction;

	/**
	 * The cracks follow the field through the block break speed, but the pause between two blocks is counted in ticks
	 * by this client alone: left at five, a player at four times the rate would mine little more than twice as fast,
	 * and one at a quarter would start the next block as early as ever. The pause passes at the player's rate.
	 */
	@Inject(method = "continueDestroyBlock", at = @At("HEAD"), require = 1)
	private void jojo_ripples$passFieldBreakPause(BlockPos pos, Direction face, CallbackInfoReturnable<Boolean> cir) {
		float rate = destroyDelay > 0 && minecraft.player != null ? TimeFlowPlayerActions.actionRate(minecraft.player) : 1.0F;
		if (rate == 1.0F) {
			jojo_ripples$breakPauseFraction = 0.0;
			return;
		}
		double elapsed = jojo_ripples$breakPauseFraction + rate;
		int steps = (int) elapsed;
		jojo_ripples$breakPauseFraction = elapsed - steps;
		destroyDelay = TimeFlowProgress.pauseBeforeVanillaStep(destroyDelay, steps);
	}
}
