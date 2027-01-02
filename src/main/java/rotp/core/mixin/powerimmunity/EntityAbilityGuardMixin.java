package rotp.core.mixin.powerimmunity;

import java.util.Set;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.subsystems.powerimmunity.GuardedWrites;
import rotp.core.subsystems.powerimmunity.PowerAbilityGuards;

@Mixin(Entity.class)
public abstract class EntityAbilityGuardMixin {
	@Inject(method = "teleportTo(DDD)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardTeleport(double x, double y, double z, CallbackInfo ci) {
		if (GuardedWrites.refusesPosition(jojo_ripples$self(), x, y, z, "Entity#teleportTo")) ci.cancel();
	}

	@Inject(method = "teleportTo(Lnet/minecraft/server/level/ServerLevel;DDDLjava/util/Set;FF)Z",
			at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardLevelTeleport(ServerLevel level, double x, double y, double z, Set<RelativeMovement> relative,
			float yRot, float xRot, CallbackInfoReturnable<Boolean> cir) {
		if (GuardedWrites.refusesArrival(jojo_ripples$self(), level, x, y, z, yRot, xRot, "Entity#teleportTo")) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "changeDimension(Lnet/minecraft/world/level/portal/DimensionTransition;)Lnet/minecraft/world/entity/Entity;",
			at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardDimension(DimensionTransition transition, CallbackInfoReturnable<Entity> cir) {
		if (GuardedWrites.refusesArrival(jojo_ripples$self(), transition, "Entity#changeDimension")) cir.setReturnValue(null);
	}

	// The four shorter moveTo overloads delegate here.
	@Inject(method = "moveTo(DDDFF)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardMove(double x, double y, double z, float yRot, float xRot, CallbackInfo ci) {
		if (GuardedWrites.refusesPlacement(jojo_ripples$self(), x, y, z, yRot, xRot, "Entity#moveTo")) ci.cancel();
	}

	@Inject(method = "absMoveTo(DDD)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardAbsoluteMove(double x, double y, double z, CallbackInfo ci) {
		if (GuardedWrites.refusesPosition(jojo_ripples$self(), x, y, z, "Entity#absMoveTo")) ci.cancel();
	}

	@Inject(method = "absMoveTo(DDDFF)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardAbsolutePlacement(double x, double y, double z, float yRot, float xRot, CallbackInfo ci) {
		if (GuardedWrites.refusesPlacement(jojo_ripples$self(), x, y, z, yRot, xRot, "Entity#absMoveTo")) ci.cancel();
	}

	@Inject(method = "setPos(DDD)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardPosition(double x, double y, double z, CallbackInfo ci) {
		if (GuardedWrites.refusesPosition(jojo_ripples$self(), x, y, z, "Entity#setPos")) ci.cancel();
	}

	@Inject(method = "setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardVelocity(Vec3 motion, CallbackInfo ci) {
		if (GuardedWrites.refusesMotion(jojo_ripples$self(), motion, "Entity#setDeltaMovement")) ci.cancel();
	}

	@Inject(method = "push(DDD)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardPush(double x, double y, double z, CallbackInfo ci) {
		if (GuardedWrites.refusesPush(jojo_ripples$self(), x, y, z, "Entity#push")) ci.cancel();
	}

	@Inject(method = "push(Lnet/minecraft/world/entity/Entity;)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardCollision(Entity other, CallbackInfo ci) {
		if (GuardedWrites.refusesCollision(jojo_ripples$self(), other, "Entity#push")) ci.cancel();
	}

	@Inject(method = "startRiding(Lnet/minecraft/world/entity/Entity;Z)Z", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardMount(Entity vehicle, boolean force, CallbackInfoReturnable<Boolean> cir) {
		if (GuardedWrites.refusesMount(jojo_ripples$self(), vehicle, "Entity#startRiding")) cir.setReturnValue(false);
	}

	@Inject(method = "stopRiding()V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardDismount(CallbackInfo ci) {
		if (GuardedWrites.refusesDismount(jojo_ripples$self(), "Entity#stopRiding")) ci.cancel();
	}

	@Inject(method = "igniteForSeconds(F)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardIgnite(float seconds, CallbackInfo ci) {
		if (GuardedWrites.refusesIgnition(jojo_ripples$self(), seconds, "Entity#igniteForSeconds")) ci.cancel();
	}

	@Inject(method = "setRemainingFireTicks(I)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardFireTicks(int fireTicks, CallbackInfo ci) {
		if (GuardedWrites.refusesFire(jojo_ripples$self(), fireTicks, "Entity#setRemainingFireTicks")) ci.cancel();
	}

	@Inject(method = "setTicksFrozen(I)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardFreeze(int frozenTicks, CallbackInfo ci) {
		if (GuardedWrites.refusesFrost(jojo_ripples$self(), frozenTicks, "Entity#setTicksFrozen")) ci.cancel();
	}

	@Inject(method = "setNoGravity(Z)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardGravity(boolean noGravity, CallbackInfo ci) {
		if (GuardedWrites.refusesWeightlessness(jojo_ripples$self(), noGravity, "Entity#setNoGravity")) ci.cancel();
	}

	@Inject(method = "setInvisible(Z)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardVisibility(boolean invisible, CallbackInfo ci) {
		if (GuardedWrites.refusesInvisibility(jojo_ripples$self(), invisible, "Entity#setInvisible")) ci.cancel();
	}

	@Inject(method = "kill()V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardKill(CallbackInfo ci) {
		if (PowerAbilityGuards.deny(jojo_ripples$self(), Kind.VITALS, "Entity#kill")) ci.cancel();
	}

	@Inject(method = "discard()V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardDiscard(CallbackInfo ci) {
		if (PowerAbilityGuards.deny(jojo_ripples$self(), Kind.VITALS, "Entity#discard")) ci.cancel();
	}

	@Inject(method = "remove(Lnet/minecraft/world/entity/Entity$RemovalReason;)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardRemove(CallbackInfo ci) {
		if (PowerAbilityGuards.deny(jojo_ripples$self(), Kind.VITALS, "Entity#remove")) ci.cancel();
	}

	@Unique
	private Entity jojo_ripples$self() {
		return (Entity) (Object) this;
	}
}
