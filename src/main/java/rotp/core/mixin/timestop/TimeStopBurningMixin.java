package rotp.core.mixin.timestop;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.core.api.timestop.StoppedTime;

import net.minecraft.world.entity.Entity;

@Mixin(Entity.class)
public abstract class TimeStopBurningMixin {
	// The first read alone decides whether the fire takes its tick; the flames a body shows are read after it.
	@ModifyExpressionValue(method = "baseTick", at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
			target = "Lnet/minecraft/world/entity/Entity;remainingFireTicks:I", ordinal = 0))
	private int jojo_ripples$holdFireInStoppedTime(int remaining) {
		return remaining > 0 && StoppedTime.movesIn((Entity) (Object) this) ? 0 : remaining;
	}

	@Inject(method = "lavaHurt", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$holdLavaInStoppedTime(CallbackInfo ci) {
		if (StoppedTime.movesIn((Entity) (Object) this)) {
			ci.cancel();
		}
	}
}
