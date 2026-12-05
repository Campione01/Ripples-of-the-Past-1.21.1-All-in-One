package rotp.core.mixin.timeflow;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.server.level.ServerEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import rotp.core.subsystems.time.TimeFlowCatchUp;
import rotp.core.subsystems.time.TimeFlowEntitySync;
import rotp.core.subsystems.time.TimeFlowVehicleSync;

@Mixin(ServerEntity.class)
public abstract class ServerEntityTimeFlowMixin {
	@Shadow @Final private Entity entity;
	@Shadow private int teleportDelay;
	@Shadow private Vec3 lastSentMovement;
	@Unique private boolean jojo_ripples$placeHeld;

	/**
	 * The clients of a boat or minecart dropped the tracker's steps while a field moved it and they followed the pose
	 * stream; the client of a boat's driver took none of them in at all. Counted on from there, the tracker's next steps
	 * would leave the vehicle beside its place on those clients until vanilla's whole position came round, up to twenty
	 * seconds later. So the first position after the field is a whole one.
	 */
	@Inject(method = "sendChanges", at = @At("HEAD"), require = 1)
	private void jojo_ripples$placeVehicleAfterField(CallbackInfo ci) {
		TimeFlowEntitySync.refreshPersonalStop(entity);
		TimeFlowVehicleSync.Release release = TimeFlowVehicleSync.takeRelease(entity);
		if (release == null) {
			return;
		}
		// Vanilla sends the whole position once this count is past 400.
		teleportDelay = Math.max(teleportDelay, 400);
		if (release == TimeFlowVehicleSync.Release.HANDED_BACK) {
			// The server's copy of a boat stands still while its driver's client moves it. Sent as a change from the
			// field's speed, that stillness would stop the boat on that client just after it took up the motion.
			lastSentMovement = entity.getDeltaMovement();
		}
	}

	/** While the server catches up after a stall, see TimeFlowCatchUp. */
	@Inject(method = "sendChanges", at = @At("HEAD"), cancellable = true, require = 1)
	private void jojo_ripples$holdPlaceWhileCatchingUp(CallbackInfo ci) {
		if (TimeFlowCatchUp.holdsPlace(entity)) {
			jojo_ripples$placeHeld = true;
			ci.cancel();
		}
		else if (jojo_ripples$placeHeld) {
			jojo_ripples$placeHeld = false;
			// Sent now, not at the tracker's next turn, which may be a second off.
			entity.hasImpulse = true;
		}
	}
}
