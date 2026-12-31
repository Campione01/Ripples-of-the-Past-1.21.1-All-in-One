package rotp.core.mixin.client.timeflow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Slice;

import com.llamalad7.mixinextras.sugar.Local;

import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;

import rotp.core.client.util.functions.ClientUtil;
import rotp.core.subsystems.time.TimeFlowItemUse;

@Mixin(ItemInHandRenderer.class)
public abstract class ItemInHandRendererTimeFlowMixin {
	/**
	 * The draw of a bow or crossbow, the bob of eating and the wind-up of a trident read the remaining use ticks and
	 * the partial tick, as if every tick took one off. A field takes several off in a tick, or one in several: the
	 * hand would lurch or shake at each tick. From the two tests of an item in use on, every reading in this method
	 * is of the use, so it gets the partial tick that keeps the use it draws running on.
	 */
	@ModifyVariable(method = "renderArmWithItem", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/player/AbstractClientPlayer;isUsingItem()Z"), argsOnly = true, ordinal = 0,
			require = 2)
	private float jojo_ripples$drawFieldItemUse(float partialTicks, @Local(argsOnly = true) AbstractClientPlayer player) {
		return ((TimeFlowItemUse) player).jojo_ripples$itemUsePartialTick(ClientUtil.ownPartialTick(player, partialTicks));
	}

	/**
	 * The hands swing, nod and trail behind the view with the player's own ticks, in stopped and slowed time as the view does.
	 * They are raised and lowered with the client's: their height keeps the frame's partial tick, and so does the event.
	 */
	@ModifyArg(method = "renderHandsWithItems", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/player/LocalPlayer;getAttackAnim(F)F"), index = 0, require = 1)
	private float jojo_ripples$swingWithTheBody(float partialTicks, @Local(argsOnly = true) LocalPlayer player) {
		return ClientUtil.ownPartialTick(player, partialTicks);
	}

	/** The pitch, and what of pitch and yaw the hands have followed so far. */
	@ModifyArg(method = "renderHandsWithItems", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;lerp(FFF)F"),
			slice = @Slice(to = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getViewXRot(F)F")),
			index = 0, require = 3)
	private float jojo_ripples$trailWithTheBody(float partialTicks, @Local(argsOnly = true) LocalPlayer player) {
		return ClientUtil.ownPartialTick(player, partialTicks);
	}

	@ModifyArg(method = "renderHandsWithItems", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/player/LocalPlayer;getViewYRot(F)F"), index = 0, require = 1)
	private float jojo_ripples$turnWithTheBody(float partialTicks, @Local(argsOnly = true) LocalPlayer player) {
		return ClientUtil.ownPartialTick(player, partialTicks);
	}
}
