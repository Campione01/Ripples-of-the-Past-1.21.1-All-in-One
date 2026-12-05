package rotp.core.mixin.timeflow;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import net.minecraft.world.entity.LivingEntity;

import rotp.core.subsystems.time.PersonalTime;

@Mixin(LivingEntity.class)
public abstract class LivingEntityPersonalTimeMixin implements PersonalTime.DamageClock {
	@Shadow public int hurtTime;
	@Shadow protected abstract void tickDeath();

	@Override
	public void jojo_ripples$tickDamageInPersonalStop() {
		LivingEntity entity = (LivingEntity) (Object) this;
		if (hurtTime > 0) hurtTime--;
		if (entity.invulnerableTime > 0) entity.invulnerableTime--;
		if (entity.isDeadOrDying() && entity.level().shouldTickDeath(entity)) tickDeath();
	}
}
