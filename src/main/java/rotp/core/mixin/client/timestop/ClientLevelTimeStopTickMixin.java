package rotp.core.mixin.client.timestop;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.core.client.timeflow.ClientEntityTimeFlow;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.subsystems.timestop.TimeStopState;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

@Mixin(ClientLevel.class)
public class ClientLevelTimeStopTickMixin {
	@Shadow private void tickPassenger(Entity vehicle, Entity passenger) { throw new AssertionError(); }

	@Inject(method = "tickNonPassenger", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$cancelClientEntityTickInTimeStop(Entity entity, CallbackInfo ci) {
		if (EntityTimeRates.isPersonallyFrozen(entity) && !TimeStopState.shouldFreezeClientEntity(entity)) {
			if (entity instanceof LocalPlayer player) player.tick();
			for (Entity passenger : entity.getPassengers()) tickPassenger(entity, passenger);
			ci.cancel();
			return;
		}
		// after stopped time, which an entity's own time rate never overrides
		if (TimeStopState.shouldFreezeClientEntity(entity)) {
			if (jojo_ripples$carriesOneWhoMoves(entity)) {
				// Its riders sit at the end of its last step: drawn part of the way there, it would stand apart from them.
				jojo_ripples$endLastStep(entity);
				for (Entity passenger : entity.getPassengers()) tickPassenger(entity, passenger);
			}
			ci.cancel();
		}
		else if (!ClientEntityTimeFlow.beginTick(entity)) {
			ci.cancel();
		}
	}

	@Unique
	private static boolean jojo_ripples$carriesOneWhoMoves(Entity held) {
		for (Entity rider : held.getIndirectPassengers()) {
			if (!TimeStopState.shouldFreezeClientEntity(rider)) return true;
		}
		return false;
	}

	@Unique
	private static void jojo_ripples$endLastStep(Entity held) {
		held.setOldPosAndRot();
		if (held instanceof LivingEntity living) {
			living.yBodyRotO = living.yBodyRot;
			living.yHeadRotO = living.yHeadRot;
		}
	}

	@Inject(method = "tickPassenger", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$holdPersonallyStoppedRider(Entity vehicle, Entity passenger, CallbackInfo ci) {
		if (EntityTimeRates.isPersonallyFrozen(passenger)) {
			if (passenger instanceof LocalPlayer player && !TimeStopState.shouldFreezeClientEntity(player)) player.tick();
			for (Entity rider : passenger.getPassengers()) tickPassenger(passenger, rider);
			ci.cancel();
		}
		else if (!passenger.isRemoved() && passenger.getVehicle() == vehicle) {
			if (TimeStopState.shouldFreezeClientEntity(passenger)) {
				jojo_ripples$endLastStep(passenger);
				if (!TimeStopState.shouldFreezeClientEntity(vehicle)) vehicle.positionRider(passenger);
				for (Entity rider : passenger.getPassengers()) tickPassenger(passenger, rider);
				ci.cancel();
			}
			else if (!ClientEntityTimeFlow.beginPassengerTick(passenger)) {
				vehicle.positionRider(passenger);
				ci.cancel();
			}
		}
	}
}
