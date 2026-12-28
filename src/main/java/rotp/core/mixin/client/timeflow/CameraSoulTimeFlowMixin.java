package rotp.core.mixin.client.timeflow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import com.llamalad7.mixinextras.sugar.Local;

import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;

import rotp.core.client.timeflow.ClientEntityTimeFlow;
import rotp.core.subsystems.soul.SoulEntity;

@Mixin(Camera.class)
public abstract class CameraSoulTimeFlowMixin {
	/**
	 * A dead player sees from their soul: in a slow time field the view goes through each of its ticks once, as the
	 * soul is drawn, and not anew with every tick of the client.
	 */
	@ModifyVariable(method = "setup", at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 1)
	private float jojo_ripples$seeFromSoulAtItsRate(float partialTick, @Local(argsOnly = true) Entity entity) {
		return entity instanceof SoulEntity ? ClientEntityTimeFlow.partialTick(entity, partialTick) : partialTick;
	}
}
