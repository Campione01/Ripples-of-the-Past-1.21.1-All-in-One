package rotp.core.mixin.damage;

import java.util.Stack;

import javax.annotation.Nullable;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import rotp.core.JojoModLivingVariables;
import rotp.core.api.power.NativeGift;
import rotp.core.api.power.NativeGifts;
import rotp.core.subsystems.scale.EntityBodyScaleApplier;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.impl.powers.hamon.sunburst.SunburstState;
import rotp.core.init.ModDamageTypes;
import rotp.core.powersystem.standpower.entity.NoKnockbackOnBlocking;
import rotp.core.powersystem.standpower.entity.StandEntity;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.damagesource.DamageContainer;

@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin extends Entity {
	public LivingEntityMixin(EntityType<?> entityType, Level level) {
		super(entityType, level);
	}
	
	
	@Inject(method = "tick", at = @At("HEAD"))
	public void jojo_ripples$tickLivingDamageStuff(CallbackInfo ci) {
		if (jojo_ripples$armorBreakCooldown > 0) --jojo_ripples$armorBreakCooldown;
	}

	@Inject(method = "playHurtSound", at = @At("HEAD"), cancellable = true)
	public void jojo_ripples$cancelDyingBodyHurtSound(DamageSource source, CallbackInfo ci) {
		if (JojoModLivingVariables.get((LivingEntity) (Entity) this).isDyingBody()) {
			ci.cancel();
		}
		// 1.16 LivingEntityMixin: no hurt sound for a hit the guard blocked
		else if (NoKnockbackOnBlocking.cancelHurtSound((LivingEntity) (Entity) this)) {
			ci.cancel();
		}
	}

	// 1.16 LivingEntityClMixin.jojoCancelClientHurtSound: the client plays a player's own hurt sound here
	@WrapOperation(method = "handleDamageEvent", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;getHurtSound(Lnet/minecraft/world/damagesource/DamageSource;)"
					+ "Lnet/minecraft/sounds/SoundEvent;"))
	public SoundEvent jojo_ripples$cancelBlockedClientHurtSound(LivingEntity entity, DamageSource source,
			Operation<SoundEvent> original) {
		if (NoKnockbackOnBlocking.cancelHurtSound(entity)) {
			return null;
		}
		return original.call(entity, source);
	}

	// the server's death cry and the one each client makes itself: a body its own Hamon has burst is not there to cry
	@WrapOperation(method = { "hurt", "handleEntityEvent" }, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;getDeathSound()Lnet/minecraft/sounds/SoundEvent;"))
	private SoundEvent jojo_ripples$silenceBurstBody(LivingEntity entity, Operation<SoundEvent> original) {
		return SunburstState.hasBurst(entity) ? null : original.call(entity);
	}

	@WrapOperation(method = "handleDamageEvent", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;getHurtSound(Lnet/minecraft/world/damagesource/DamageSource;)"
					+ "Lnet/minecraft/sounds/SoundEvent;"))
	private SoundEvent jojo_ripples$silenceBurstBodyOnDamage(LivingEntity entity, DamageSource source, Operation<SoundEvent> original) {
		return SunburstState.hasBurst(entity) ? null : original.call(entity, source);
	}


	@Shadow protected LivingEntity lastHurtByMob;
	// Vanilla would clamp the old health to the new maximum before the post-tick ratio calculation.
	@Inject(method = "onAttributeUpdated", at = @At("HEAD"))
	private void jojo_ripples$beforeHealthClamp(Holder<Attribute> attribute, CallbackInfo ci) {
		if (attribute.is(Attributes.MAX_HEALTH)) {
			EntityBodyScaleApplier.beforeHealthClamp((LivingEntity) (Object) this);
		}
	}
	@Shadow protected Player lastHurtByPlayer;
	@Shadow public int lastHurtByPlayerTime;

	@Inject(method = "setLastHurtByMob", at = @At("TAIL"))
	public void jojo_ripples$entityResposibleForStandAttack(@Nullable LivingEntity attacker, CallbackInfo ci) {
		if (attacker instanceof StandEntity stand) {
			LivingEntity user = stand.getUser();
			if (user != null) {
				this.lastHurtByMob = user;
			}
		}
	}

//	@Inject(method = "resolvePlayerResponsibleForDamage", at = @At("TAIL"), cancellable = true)
//	public void jojo_ripples$playerResposibleForStandAttack(DamageSource damageSource, CallbackInfoReturnable<Player> ci) {
	@Inject(method = "hurt", at = @At(value = "INVOKE", target = "isDeadOrDying"))
	public void jojo_ripples$playerResposibleForStandAttack(DamageSource damageSource, float amount, CallbackInfoReturnable<Boolean> ci) {
//		if (ci.getReturnValue() == null) {
			if (damageSource.getEntity() instanceof StandEntity stand && stand.getUser() instanceof Player playerUser) {
				this.lastHurtByPlayerTime = 100;
				this.lastHurtByPlayer = playerUser;
			}
//		}
	}

	
	@Shadow(remap = false) Stack<DamageContainer> damageContainers;

	// NeoForge returns from hurt on a cancelled LivingIncomingDamageEvent without popping the hit's container, and the
	// knockback readers take the top of the stack for the hit being taken
	@WrapOperation(method = "hurt", at = @At(value = "INVOKE", remap = false,
			target = "Lnet/neoforged/neoforge/common/CommonHooks;onEntityIncomingDamage("
					+ "Lnet/minecraft/world/entity/LivingEntity;"
					+ "Lnet/neoforged/neoforge/common/damagesource/DamageContainer;)Z"))
	private boolean jojo_ripples$popCancelledDamageContainer(LivingEntity entity, DamageContainer container,
			Operation<Boolean> original) {
		// An attack a fate makes him evade is no hit at all: decided before any listener hears of it (Epitaph's dodge).
		if (rotp.core.subsystems.fate.FateRuntime.guarding && rotp.core.subsystems.fate.FateRuntime.evadesIncoming(entity, container)) {
			if (!damageContainers.isEmpty() && damageContainers.peek() == container) {
				damageContainers.pop();
			}
			return true;
		}
		boolean canceled = original.call(entity, container);
		// only its own container, in case a NeoForge build pops it itself
		if (canceled && !damageContainers.isEmpty() && damageContainers.peek() == container) {
			damageContainers.pop();
		}
		return canceled;
	}

	@Inject(method = "knockback", at = @At(
			value = "INVOKE",
			target = "setDeltaMovement",
			shift = At.Shift.AFTER))
	public void jojo_ripples$modifyKnockback(CallbackInfo ci) {
		LivingEntity entity = (LivingEntity) (Entity) this;
		DamageSourceModified.afterKnockbackApplied(entity, DamageSourceModified.currentKnockbackSource(entity));
	}
	
	
	@WrapOperation(method = "hurt", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;hasEffect(Lnet/minecraft/core/Holder;)Z"))
	private boolean jojo_ripples$nativeFireProof(LivingEntity entity, Holder<MobEffect> effect, Operation<Boolean> original) {
		return original.call(entity, effect)
				|| effect.is(MobEffects.FIRE_RESISTANCE) && NativeGifts.level(entity, NativeGift.FIRE_PROOF) > 0;
	}

	@WrapOperation(method = "getDamageAfterMagicAbsorb", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;hasEffect(Lnet/minecraft/core/Holder;)Z"))
	private boolean jojo_ripples$nativeResistance(LivingEntity entity, Holder<MobEffect> effect, Operation<Boolean> original) {
		return original.call(entity, effect)
				|| effect.is(MobEffects.DAMAGE_RESISTANCE) && NativeGifts.level(entity, NativeGift.RESISTANCE) > 0;
	}

	// of the potion's level and the native one the higher, never both; without a potion there is no instance to ask
	@WrapOperation(method = "getDamageAfterMagicAbsorb", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/effect/MobEffectInstance;getAmplifier()I"))
	private int jojo_ripples$strongerResistance(@Nullable MobEffectInstance potion, Operation<Integer> original) {
		int nativeAmplifier = NativeGifts.level((LivingEntity) (Entity) this, NativeGift.RESISTANCE) - 1;
		return potion != null ? Math.max(original.call(potion), nativeAmplifier) : nativeAmplifier;
	}


	protected int jojo_ripples$armorBreakCooldown;
	@WrapWithCondition(method = "getDamageAfterArmorAbsorb", at = @At(
			value = "INVOKE", 
			target = "Lnet/minecraft/world/entity/LivingEntity;hurtArmor("
					+ "Lnet/minecraft/world/damagesource/DamageSource;F)V"))
	public boolean jojo_ripples$armorBreakCooldownCheck(LivingEntity entity, DamageSource dmgSource, float dmgAmount) {
		if (dmgSource.is(ModDamageTypes.ARMOR_BREAK_COOLDOWN)) {
			if (jojo_ripples$armorBreakCooldown > 0) {
				return false;
			}
			jojo_ripples$armorBreakCooldown = 5;
		}
		
		return true;
	}
}
