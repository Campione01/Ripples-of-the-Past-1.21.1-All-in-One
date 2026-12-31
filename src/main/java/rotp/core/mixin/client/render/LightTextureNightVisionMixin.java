package rotp.core.mixin.client.render;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import rotp.core.client.NightVisionView;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;

@Mixin(LightTexture.class)
public abstract class LightTextureNightVisionMixin {
	@WrapOperation(method = "updateLightTexture", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/player/LocalPlayer;hasEffect(Lnet/minecraft/core/Holder;)Z"))
	private boolean jojo_ripples$nativeNightVision(LocalPlayer player, Holder<MobEffect> effect, Operation<Boolean> original) {
		return original.call(player, effect) || effect.is(MobEffects.NIGHT_VISION) && NightVisionView.seesInTheDark(player);
	}
}
