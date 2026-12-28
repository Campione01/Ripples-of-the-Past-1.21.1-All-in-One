package rotp.core.mixin.entity_like_player.puppetcontrol.syncfix;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.core.network.s2c.EntitySyncMotionBypassingPacket;
import rotp.core.subsystems.entity_puppetcontrol.EntityComponentController;
import rotp.core.subsystems.entity_puppetcontrol.mob.SteeredMob;

import net.minecraft.server.level.ServerEntity;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.network.PacketDistributor;

@Mixin(ServerEntity.class)
public class ServerBypassSyncMotionMixin {
	@Shadow @Final private Entity entity;
	@Shadow private int teleportDelay;
	@Unique private boolean jojo_ripples$wasSteered;

	/**
	 * The client that simulates a steered body leaves out the steps told here. Counted on from there, the next ones would
	 * show the body beside its place on that client until vanilla sends the whole position by itself, up to a minute later.
	 */
	@Inject(method = "sendChanges", at = @At("HEAD"))
	public void jojo_ripples$placeReleasedBody(CallbackInfo ci) {
		boolean steered = SteeredMob.of(entity) != null;
		if (jojo_ripples$wasSteered && !steered) {
			// vanilla sends the whole position once this count is past 400
			teleportDelay = Math.max(teleportDelay, 400);
		}
		jojo_ripples$wasSteered = steered;
	}

	@Inject(method = "sendChanges", at = @At(
			value = "FIELD", 
			target =  "Lnet/minecraft/world/entity/Entity;hurtMarked:Z", 
			ordinal = 0))
	public void jojo_ripples$syncHurtMarkedFlag(CallbackInfo ci) {
		if (!entity.hurtMarked) {
			return;
		}
		SteeredMob steered = SteeredMob.of(entity);
		EntityComponentController reins = EntityComponentController.getCurrentController(entity);
		if (steered != null || reins != null && reins.suppressControlledEntity()) {
			if (steered != null) {
				steered.judge().expectShovedSteps();
			}
			PacketDistributor.sendToPlayersTrackingEntity(this.entity, new EntitySyncMotionBypassingPacket(this.entity.getId(), this.entity.getDeltaMovement()));
		}
	}
}
