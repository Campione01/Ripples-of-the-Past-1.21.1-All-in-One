package rotp.core.mixin.powerimmunity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.subsystems.powerimmunity.PowerAbilityGuards;

@Mixin(ServerPlayer.class)
public abstract class ServerPlayerAbilityGuardMixin {
	@Inject(method = {"teleportTo(DDD)V", "teleportTo(Lnet/minecraft/server/level/ServerLevel;DDDFF)V"},
			at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardTeleport(CallbackInfo ci) {
		if (PowerAbilityGuards.deny((ServerPlayer) (Object) this, Kind.DISPLACEMENT, "ServerPlayer#teleportTo")) ci.cancel();
	}

	@Inject(method = "teleportTo(Lnet/minecraft/server/level/ServerLevel;DDDLjava/util/Set;FF)Z",
			at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardLevelTeleport(CallbackInfoReturnable<Boolean> cir) {
		if (PowerAbilityGuards.deny((ServerPlayer) (Object) this, Kind.DISPLACEMENT, "ServerPlayer#teleportTo")) cir.setReturnValue(false);
	}

	@Inject(method = "changeDimension(Lnet/minecraft/world/level/portal/DimensionTransition;)Lnet/minecraft/world/entity/Entity;",
			at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardDimension(CallbackInfoReturnable<Entity> cir) {
		if (PowerAbilityGuards.deny((ServerPlayer) (Object) this, Kind.DISPLACEMENT, "ServerPlayer#changeDimension")) cir.setReturnValue(null);
	}

	@Inject(method = "moveTo(DDD)V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardMove(CallbackInfo ci) {
		if (PowerAbilityGuards.deny((ServerPlayer) (Object) this, Kind.DISPLACEMENT, "Entity#moveTo")) ci.cancel();
	}

	@Inject(method = "stopRiding()V", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardDismount(CallbackInfo ci) {
		if (PowerAbilityGuards.deny((ServerPlayer) (Object) this, Kind.DISPLACEMENT, "Entity#stopRiding")) ci.cancel();
	}

	@Inject(method = "drop(Z)Z", at = @At("HEAD"), cancellable = true)
	private void jojo_ripples$guardSelectedDrop(CallbackInfoReturnable<Boolean> cir) {
		if (PowerAbilityGuards.deny((ServerPlayer) (Object) this, Kind.INVENTORY, "Player#drop")) cir.setReturnValue(false);
	}
}
