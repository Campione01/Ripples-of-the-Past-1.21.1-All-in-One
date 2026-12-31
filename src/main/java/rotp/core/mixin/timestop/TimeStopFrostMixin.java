package rotp.core.mixin.timestop;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import rotp.core.api.timestop.StoppedTime;

import net.minecraft.world.entity.LivingEntity;

@Mixin(LivingEntity.class)
public abstract class TimeStopFrostMixin {
	// The first call chills whoever is in powder snow, the second thaws whoever is out of it and stays.
	@WrapWithCondition(method = "aiStep", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;setTicksFrozen(I)V", ordinal = 0))
	private boolean jojo_ripples$chillNobodyWhoMovesInStoppedTime(LivingEntity entity, int ticksFrozen) {
		return !StoppedTime.movesIn(entity);
	}
}
