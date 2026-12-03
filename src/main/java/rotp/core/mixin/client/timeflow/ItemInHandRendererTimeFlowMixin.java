package rotp.core.mixin.client.timeflow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import com.llamalad7.mixinextras.sugar.Local;

import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;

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
		return ((TimeFlowItemUse) player).jojo_ripples$itemUsePartialTick(partialTicks);
	}
}
