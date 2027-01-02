package rotp.core.mixin.statuseffect;

import javax.annotation.Nullable;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import rotp.core.api.power.NativeGifts;
import rotp.core.api.power.OldSaveEffects;
import rotp.core.customobjects.StatusEffectModified;
import rotp.core.init.ModStatusEffects;
import rotp.core.subsystems.nullification.StandStatusOrigins;
import rotp.core.subsystems.timestop.TimeStopState;

import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

@Mixin(LivingEntity.class)
public abstract class MobEffectLivingEntityMixin extends Entity {

	public MobEffectLivingEntityMixin(EntityType<?> entityType, Level level) {
		super(entityType, level);
	}

	@ModifyVariable(method = "addEffect(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/Entity;)Z",
			at = @At("HEAD"), argsOnly = true, ordinal = 0)
	private MobEffectInstance jojo_ripples$resistStandEffect(MobEffectInstance incoming, MobEffectInstance original,
			@Nullable Entity source) {
		return StandStatusOrigins.resistApplication((LivingEntity) (Object) this, incoming, source);
	}

	@Inject(method = "addEffect(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/Entity;)Z",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;onEffectAdded(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/Entity;)V"))
	private void jojo_ripples$trackNewStandEffect(MobEffectInstance effect, @Nullable Entity source, CallbackInfoReturnable<Boolean> cir) {
		StandStatusOrigins.recordAddition((LivingEntity) (Object) this, null, effect);
	}

	@WrapOperation(method = "addEffect(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/Entity;)Z",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/world/effect/MobEffectInstance;update(Lnet/minecraft/world/effect/MobEffectInstance;)Z"))
	private boolean jojo_ripples$trackMergedStandEffect(MobEffectInstance active, MobEffectInstance incoming, Operation<Boolean> original) {
		LivingEntity target = (LivingEntity) (Object) this;
		if (target.getEffect(active.getEffect()) == active) {
			StandStatusOrigins.recordAddition(target, active, incoming);
		}
		return original.call(active, incoming);
	}

	@WrapOperation(method = "addAdditionalSaveData",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/world/effect/MobEffectInstance;save()Lnet/minecraft/nbt/Tag;"))
	private Tag jojo_ripples$saveStandEffectOrigins(MobEffectInstance effect, Operation<Tag> original) {
		Tag tag = original.call(effect);
		if (tag instanceof CompoundTag compound) {
			StandStatusOrigins.save(effect, compound);
		}
		return tag;
	}

	@WrapOperation(method = "readAdditionalSaveData",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/world/effect/MobEffectInstance;load(Lnet/minecraft/nbt/CompoundTag;)Lnet/minecraft/world/effect/MobEffectInstance;"))
	private MobEffectInstance jojo_ripples$loadStandEffectOrigins(CompoundTag tag, Operation<MobEffectInstance> original) {
		MobEffectInstance effect = original.call(tag);
		if (effect != null && !level().isClientSide()) {
			StandStatusOrigins.load(effect, tag);
		}
		return effect;
	}

	@WrapOperation(method = "readAdditionalSaveData",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;setHealth(F)V"))
	private void jojo_ripples$rememberTheHealthOfAnOldSave(LivingEntity being, float savedHealth, Operation<Void> original) {
		original.call(being, savedHealth);
		if (level() != null && !level().isClientSide()) {
			OldSaveEffects.onHealthLoaded(being, savedHealth);
		}
	}

	@Inject(method = "tickEffects", at = @At("HEAD"))
	private void jojo_ripples$tickNativeGifts(CallbackInfo ci) {
		if (!level().isClientSide()) {
			NativeGifts.tick((LivingEntity) (Object) this);
		}
	}

	// ffs, why did they have to remove the LivingEntity parameter from MobEffect#addAttributeModifiers
	// at least they also added Entity parameter to give context about which entity is giving the effect FeelsOkayMan
	@Inject(method = "addEffect(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/Entity;)Z", at = @At("RETURN"))
	private void jojo_ripples$onAcceptedTimeStopEffect(MobEffectInstance effect, @Nullable Entity source, CallbackInfoReturnable<Boolean> cir) {
		if (cir.getReturnValueZ() && effect.is(ModStatusEffects.TIME_STOP)) {
			TimeStopState.captureMovementGrant((LivingEntity) (Entity) this);
		}
	}

	@Inject(method = "forceAddEffect", at = @At("RETURN"))
	private void jojo_ripples$onRawTimeStopReplacement(MobEffectInstance effect, @Nullable Entity source, CallbackInfo ci) {
		if (effect.is(ModStatusEffects.TIME_STOP)) {
			TimeStopState.revokeInvalidMovementGrant((LivingEntity) (Entity) this);
		}
	}

	// The removal of what lay over a power's own effect is cancelled once the power's alone is left (PassiveEffects.keepOwn).
	// Something was taken off all the same, and who takes an effect off to keep it goes by this answer.
	@WrapMethod(method = "removeEffect")
	private boolean jojo_ripples$answerForWhatLayOverAPowersEffect(Holder<MobEffect> effect, Operation<Boolean> original) {
		LivingEntity target = (LivingEntity) (Object) this;
		MobEffectInstance before = target.getEffect(effect);
		return original.call(effect) || before != null && target.getEffect(effect) != before;
	}

	@Inject(method = "removeEffectNoUpdate", at = @At("RETURN"))
	private void jojo_ripples$onDirectTimeStopRemoval(Holder<MobEffect> effect, CallbackInfoReturnable<MobEffectInstance> cir) {
		MobEffectInstance removed = cir.getReturnValue();
		if (removed != null && removed.is(ModStatusEffects.TIME_STOP)) {
			TimeStopState.revokeMovementGrant((LivingEntity) (Entity) this);
		}
	}

	@Inject(method = "onEffectAdded", at = @At("TAIL"))
	public void jojo_ripples$onAddedStatusEffect(MobEffectInstance effect, @Nullable Entity source, CallbackInfo ci) {
		if (!this.level().isClientSide()) {
			LivingEntity asLiving = (LivingEntity) (Entity) this;
			if (effect.getEffect().value() instanceof StatusEffectModified statusEffect) {
				statusEffect.onAdded(asLiving, effect, source);
			}
			ModStatusEffects.trackAddEffect(effect, asLiving);
		}
	}

	@Inject(method = "onEffectUpdated", at = @At("TAIL"))
	public void jojo_ripples$onUpdatedStatusEffect(MobEffectInstance effect, boolean forced, @Nullable Entity source, CallbackInfo ci) {
		if (!this.level().isClientSide()) {
			LivingEntity asLiving = (LivingEntity) (Entity) this;
			if (forced && effect.getEffect().value() instanceof StatusEffectModified statusEffect) {
				statusEffect.onUpdated(asLiving, effect, source);
			}
			ModStatusEffects.trackAddEffect(effect, asLiving);
		}
	}

	@Inject(method = "onEffectRemoved", at = @At("TAIL"))
	public void jojo_ripples$onRemovedStatusEffect(MobEffectInstance effect, CallbackInfo ci) {
		if (!this.level().isClientSide()) {
			LivingEntity asLiving = (LivingEntity) (Entity) this;
			if (effect.getEffect().value() instanceof StatusEffectModified statusEffect) {
				statusEffect.onRemoved(asLiving, effect);
			}
			ModStatusEffects.trackRemoveEffect(effect.getEffect(), asLiving);
			if (effect.is(ModStatusEffects.TIME_STOP)) {
				TimeStopState.revokeMovementGrant(asLiving);
			}
		}
	}
}
