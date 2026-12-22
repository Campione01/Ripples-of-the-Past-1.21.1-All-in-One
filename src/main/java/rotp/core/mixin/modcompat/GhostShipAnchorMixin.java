package rotp.core.mixin.modcompat;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** The soul anchor takes the blows of a boarded player only, and the ship asks again. A Stand's blow is its user's. */
@Pseudo
@Mixin(targets = { "server.ghostship.AnchorEntity", "server.ghostship.ShipEntity" }, remap = false)
abstract class GhostShipAnchorMixin {
	// The ship's own hurt asks only for its own kind, which neither a Stand nor a player is.
	@ModifyExpressionValue(method = { "hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z",
			"hurtThroughAnchor(Lserver/ghostship/AnchorEntity;Lnet/minecraft/world/damagesource/DamageSource;F)Z" }, require = 0, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/damagesource/DamageSource;getEntity()Lnet/minecraft/world/entity/Entity;"))
	private Entity jojo_ripples$userOfTheStand(Entity attacker) {
		return attacker instanceof StandEntity stand && stand.getUser() instanceof Player user ? user : attacker;
	}
}
