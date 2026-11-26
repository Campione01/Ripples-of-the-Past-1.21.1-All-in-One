package rotp.core.mixin.powerimmunity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.world.entity.Entity;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.subsystems.powerimmunity.PowerAbilityGuards;

@Mixin(Entity.class)
public abstract class EntityAbilityGuardMixin {
	@Inject(method = "teleportTo(DDD)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardTeleport(CallbackInfo ci) {
		if (jojo_ripples$deny(Kind.DISPLACEMENT, "Entity#teleportTo")) ci.cancel();
	}

	@Inject(method = "teleportTo(Lnet/minecraft/server/level/ServerLevel;DDDLjava/util/Set;FF)Z",
			at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardLevelTeleport(CallbackInfoReturnable<Boolean> cir) {
		if (jojo_ripples$deny(Kind.DISPLACEMENT, "Entity#teleportTo")) cir.setReturnValue(false);
	}

	@Inject(method = "changeDimension(Lnet/minecraft/world/level/portal/DimensionTransition;)Lnet/minecraft/world/entity/Entity;",
			at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardDimension(CallbackInfoReturnable<Entity> cir) {
		if (jojo_ripples$deny(Kind.DISPLACEMENT, "Entity#changeDimension")) cir.setReturnValue(null);
	}

	// The four shorter moveTo overloads delegate here.
	@Inject(method = "moveTo(DDDFF)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardMove(CallbackInfo ci) {
		if (jojo_ripples$deny(Kind.DISPLACEMENT, "Entity#moveTo")) ci.cancel();
	}

	@Inject(method = {"absMoveTo(DDD)V", "absMoveTo(DDDFF)V"}, at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardAbsoluteMove(CallbackInfo ci) {
		if (jojo_ripples$deny(Kind.DISPLACEMENT, "Entity#absMoveTo")) ci.cancel();
	}

	@Inject(method = "setPos(DDD)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardPosition(CallbackInfo ci) {
		if (jojo_ripples$deny(Kind.DISPLACEMENT, "Entity#setPos")) ci.cancel();
	}

	@Inject(method = "setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardVelocity(CallbackInfo ci) {
		if (jojo_ripples$deny(Kind.DISPLACEMENT, "Entity#setDeltaMovement")) ci.cancel();
	}

	@Inject(method = {"push(DDD)V", "push(Lnet/minecraft/world/entity/Entity;)V"}, at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardPush(CallbackInfo ci) {
		if (jojo_ripples$deny(Kind.DISPLACEMENT, "Entity#push")) ci.cancel();
	}

	@Inject(method = "startRiding(Lnet/minecraft/world/entity/Entity;Z)Z", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardMount(CallbackInfoReturnable<Boolean> cir) {
		if (jojo_ripples$deny(Kind.DISPLACEMENT, "Entity#startRiding")) cir.setReturnValue(false);
	}

	@Inject(method = "stopRiding()V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardDismount(CallbackInfo ci) {
		if (jojo_ripples$deny(Kind.DISPLACEMENT, "Entity#stopRiding")) ci.cancel();
	}

	@Inject(method = "igniteForSeconds(F)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardIgnite(CallbackInfo ci) {
		if (jojo_ripples$deny(Kind.STATE, "Entity#igniteForSeconds")) ci.cancel();
	}

	@Inject(method = "setRemainingFireTicks(I)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardFireTicks(CallbackInfo ci) {
		if (jojo_ripples$deny(Kind.STATE, "Entity#setRemainingFireTicks")) ci.cancel();
	}

	@Inject(method = "setTicksFrozen(I)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardFreeze(CallbackInfo ci) {
		if (jojo_ripples$deny(Kind.STATE, "Entity#setTicksFrozen")) ci.cancel();
	}

	@Inject(method = "setNoGravity(Z)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardGravity(CallbackInfo ci) {
		if (jojo_ripples$deny(Kind.STATE, "Entity#setNoGravity")) ci.cancel();
	}

	@Inject(method = "setInvisible(Z)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardVisibility(CallbackInfo ci) {
		if (jojo_ripples$deny(Kind.STATE, "Entity#setInvisible")) ci.cancel();
	}

	@Inject(method = "kill()V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardKill(CallbackInfo ci) {
		if (jojo_ripples$deny(Kind.VITALS, "Entity#kill")) ci.cancel();
	}

	@Inject(method = "discard()V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardDiscard(CallbackInfo ci) {
		if (jojo_ripples$deny(Kind.VITALS, "Entity#discard")) ci.cancel();
	}

	@Inject(method = "remove(Lnet/minecraft/world/entity/Entity$RemovalReason;)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardRemove(CallbackInfo ci) {
		if (jojo_ripples$deny(Kind.VITALS, "Entity#remove")) ci.cancel();
	}

	@Unique
	private boolean jojo_ripples$deny(Kind kind, String sink) {
		return PowerAbilityGuards.deny((Entity) (Object) this, kind, sink);
	}
}
