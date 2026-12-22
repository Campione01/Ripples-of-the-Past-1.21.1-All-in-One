package rotp.core.mixin.entity_like_player.puppetcontrol.mob;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.core.subsystems.entity_puppetcontrol.EntityComponentController;
import rotp.core.subsystems.entity_puppetcontrol.mob.SteeredMob;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;

@Mixin(Mob.class)
public abstract class MobAIMixin extends LivingEntity {

	protected MobAIMixin(EntityType<? extends LivingEntity> entityType, Level level) {
		super(entityType, level);
	}
	
	@Redirect(method = "serverAiStep", at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/world/entity/Mob;customServerAiStep()V"))
	public void jojo_ripples$cancelCustomAiOnClient(Mob thisAsMob) {
		if (!this.level().isClientSide()) {
			this.customServerAiStep();
		}
	}

	@Inject(method = "serverAiStep", at = @At("HEAD"), cancellable = true)
	public void jojo_ripples$manualMobControl(CallbackInfo ci) {
		if (SteeredMob.stepInsteadOfAi((Mob) (LivingEntity) this)) {
			ci.cancel();
		}
		else if (!level().isClientSide()) {
			EntityComponentController controller = EntityComponentController.getCurrentController(this);
			if (controller != null && controller.suppressControlledEntity()) {
				ci.cancel();
			}
		}
	}
	
	@Shadow protected abstract void customServerAiStep();
}
