package rotp.core.mixin.client.timeflow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import com.llamalad7.mixinextras.sugar.Local;

import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.world.entity.Entity;

import rotp.core.client.timeflow.ClientEntityTimeFlow;

@Mixin(LevelRenderer.class)
public abstract class LevelRendererTimeFlowMixin {
	/**
	 * An entity the server steps once in several ticks is drawn on its way through that step for all of them: with
	 * the frame's own partial tick it would cover the step in one tick and stand for the rest.
	 */
	@ModifyVariable(method = "renderEntity", at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 1)
	private float jojo_ripples$drawEntityAtItsRate(float partialTick, @Local(argsOnly = true) Entity entity) {
		return ClientEntityTimeFlow.partialTick(entity, partialTick);
	}
}
