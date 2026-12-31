package rotp.core.mixin.powerimmunity;

import java.util.Set;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.level.portal.DimensionTransition;
import rotp.core.subsystems.powerimmunity.GuardedWrites;

@Mixin(ServerPlayer.class)
public abstract class ServerPlayerAbilityGuardMixin {
	@Inject(method = "teleportTo(DDD)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardTeleport(double x, double y, double z, CallbackInfo ci) {
		if (GuardedWrites.refusesPosition(jojo_ripples$player(), x, y, z, "ServerPlayer#teleportTo")) ci.cancel();
	}

	@Inject(method = "teleportTo(Lnet/minecraft/server/level/ServerLevel;DDDFF)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardPlacement(ServerLevel level, double x, double y, double z, float yRot, float xRot,
			CallbackInfo ci) {
		if (GuardedWrites.refusesArrival(jojo_ripples$player(), level, x, y, z, yRot, xRot, "ServerPlayer#teleportTo")) {
			ci.cancel();
		}
	}

	@Inject(method = "teleportTo(Lnet/minecraft/server/level/ServerLevel;DDDLjava/util/Set;FF)Z",
			at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardLevelTeleport(ServerLevel level, double x, double y, double z, Set<RelativeMovement> relative,
			float yRot, float xRot, CallbackInfoReturnable<Boolean> cir) {
		if (GuardedWrites.refusesArrival(jojo_ripples$player(), level, x, y, z, yRot, xRot, "ServerPlayer#teleportTo")) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "changeDimension(Lnet/minecraft/world/level/portal/DimensionTransition;)Lnet/minecraft/world/entity/Entity;",
			at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardDimension(DimensionTransition transition, CallbackInfoReturnable<Entity> cir) {
		if (GuardedWrites.refusesArrival(jojo_ripples$player(), transition, "ServerPlayer#changeDimension")) cir.setReturnValue(null);
	}

	@Inject(method = "moveTo(DDD)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardMove(double x, double y, double z, CallbackInfo ci) {
		if (GuardedWrites.refusesPosition(jojo_ripples$player(), x, y, z, "Entity#moveTo")) ci.cancel();
	}

	@Inject(method = "stopRiding()V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardDismount(CallbackInfo ci) {
		if (GuardedWrites.refusesDismount(jojo_ripples$player(), "Entity#stopRiding")) ci.cancel();
	}

	@Inject(method = "drop(Z)Z", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardSelectedDrop(CallbackInfoReturnable<Boolean> cir) {
		if (GuardedWrites.refusesDropFromHand(jojo_ripples$player(), "Player#drop")) cir.setReturnValue(false);
	}

	@Unique
	private ServerPlayer jojo_ripples$player() {
		return (ServerPlayer) (Object) this;
	}
}
