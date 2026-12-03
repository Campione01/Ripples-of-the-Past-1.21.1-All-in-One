package rotp.core.mixin.client.timeflow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import net.minecraft.client.Minecraft;

import rotp.core.client.timeflow.ClientEntityTimeFlow;

/**
 * Tells the entity rates how many ticks a frame runs. A frame that catches up with several ticks counts the level's
 * time on from a value that may already cover them, so the server's step index is not read from it in such a frame.
 * Not required: without it every frame counts as one that runs a single tick, and the index follows the level's time.
 */
@Mixin(Minecraft.class)
public abstract class MinecraftTimeFlowFrameMixin {
	@ModifyExpressionValue(method = "runTick", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/DeltaTracker$Timer;advanceTime(JZ)I"), require = 0)
	private int jojo_ripples$countFrameTicks(int ticks) {
		ClientEntityTimeFlow.beginFrame(ticks);
		return ticks;
	}
}
