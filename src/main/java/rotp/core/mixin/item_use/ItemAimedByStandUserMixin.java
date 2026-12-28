package rotp.core.mixin.item_use;

import rotp.core.subsystems.entity_playerwrapper.ServerPlayerLivingWrapper;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** An item that looks for its block by itself (a bucket, a bottle, a boat) finds the one the Stand's user points at. */
@Mixin(Item.class)
public abstract class ItemAimedByStandUserMixin {
	@ModifyVariable(method = "getPlayerPOVHitResult", at = @At("HEAD"), argsOnly = true)
	private static Player jojo_ripples$aimAsTheStandsUser(Player hands) {
		return hands instanceof ServerPlayerLivingWrapper wrapper ? wrapper.whoAims() : hands;
	}
}
