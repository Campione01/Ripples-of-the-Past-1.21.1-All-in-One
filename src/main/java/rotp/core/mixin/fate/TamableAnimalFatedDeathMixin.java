package rotp.core.mixin.fate;

import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.WrapWithCondition;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.logging.LogUtils;

import rotp.core.subsystems.fate.FateDamageSource;

import net.minecraft.network.chat.Component;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;

/**
 * A tamed animal's death that fate brings about is not told to its owner in chat either (owner, R773 G7: no fated death
 * is announced in chat); the server's log keeps the line.
 */
@Mixin(TamableAnimal.class)
public abstract class TamableAnimalFatedDeathMixin {
	@Unique
	private static final Logger jojo_ripples$LOGGER = LogUtils.getLogger();

	@WrapWithCondition(method = "die", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;sendSystemMessage(Lnet/minecraft/network/chat/Component;)V"))
	private boolean jojo_ripples$fatedDeathToTheOwner(LivingEntity owner, Component message,
			@Local(argsOnly = true) DamageSource cause) {
		if (cause instanceof FateDamageSource) {
			jojo_ripples$LOGGER.info("Fated death, not told to its owner in chat: {}", message.getString());
			return false;
		}
		return true;
	}
}
