package rotp.core.mixin.client.render;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import rotp.core.api.power.NativeGifts;
import rotp.core.client.NightVisionView;

import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;

/** The fog for whoever sees in the dark or is fire proof by nature. Blindness and Darkness still lie over it. */
@Mixin(FogRenderer.class)
public abstract class FogRendererNativeGiftsMixin {
	@WrapOperation(method = "setupColor", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;hasEffect(Lnet/minecraft/core/Holder;)Z"))
	private static boolean jojo_ripples$nativeNightVision(LivingEntity being, Holder<MobEffect> effect, Operation<Boolean> original) {
		return original.call(being, effect) || effect.is(MobEffects.NIGHT_VISION) && NightVisionView.seesInTheDark(being);
	}

	// how far one sees in lava
	@WrapOperation(method = "setupFog", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;hasEffect(Lnet/minecraft/core/Holder;)Z"))
	private static boolean jojo_ripples$nativeFireProof(LivingEntity being, Holder<MobEffect> effect, Operation<Boolean> original) {
		return original.call(being, effect) || effect.is(MobEffects.FIRE_RESISTANCE) && NativeGifts.isFireProof(being);
	}
}
