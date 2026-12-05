package rotp.core.mixin.timeflow;

import javax.annotation.Nullable;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

import rotp.core.api.time.EntityTimeRates;
import rotp.core.subsystems.time.PersonalTime;

@Mixin(Entity.class)
public abstract class EntityPersonalTimeMixin implements PersonalTime.ClientState {
	@Unique @Nullable private Level jojo_ripples$personalClockLevel;
	@Unique private float jojo_ripples$personalClockRate;

	@Override
	public void jojo_ripples$setPersonalRate(@Nullable Level level, float rate) {
		jojo_ripples$personalClockLevel = level;
		jojo_ripples$personalClockRate = rate;
	}

	@Override
	public float jojo_ripples$syncedPersonalRate() {
		return jojo_ripples$personalClockLevel != null
				&& jojo_ripples$personalClockLevel == ((Entity) (Object) this).level() ? jojo_ripples$personalClockRate : 1.0F;
	}

	@Inject(method = "move", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$holdPersonalPosition(CallbackInfo ci) {
		if (EntityTimeRates.isPersonallyFrozen((Entity) (Object) this)) ci.cancel();
	}

	@Inject(method = "positionRider(Lnet/minecraft/world/entity/Entity;)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$holdPersonallyStoppedPassenger(Entity passenger, CallbackInfo ci) {
		if (EntityTimeRates.isPersonallyFrozen(passenger)) ci.cancel();
	}
}
