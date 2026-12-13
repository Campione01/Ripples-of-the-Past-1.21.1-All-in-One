package rotp.core.mixin.client.hitfeel;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.core.client.hitfeel.HitFeelClient;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;

// vanilla's damage event, which a landed hit sends to the target's trackers and the target itself: HitFeel's signal
@Mixin(LivingEntity.class)
public abstract class LivingEntityHitFeelMixin {
	@Inject(method = "handleDamageEvent", at = @At("HEAD"))
	private void jojo_ripples$hitFeel(DamageSource source, CallbackInfo ci) {
		LivingEntity entity = (LivingEntity) (Object) this;
		if (entity.level().isClientSide()) {
			HitFeelClient.onDamageEvent(entity, source);
		}
	}
}
