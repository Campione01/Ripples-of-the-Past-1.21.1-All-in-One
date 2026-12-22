package rotp.core.mixin.modcompat;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * A mob's blow starts a fight with the Winefox that nobody can win, and in a duel it counts against the challenger.
 * A Stand's blow is its user's.
 */
@Pseudo
@Mixin(targets = "com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.winefox.MagicalWinefoxBossEntity", remap = false)
abstract class WinefoxStandMixin {
	// At the result: from a projectile she finds her way back to the Stand by herself.
	@ModifyReturnValue(method = "mobAttacker(Lnet/minecraft/world/damagesource/DamageSource;)Lnet/minecraft/world/entity/LivingEntity;", require = 0, at = @At("RETURN"))
	private static LivingEntity jojo_ripples$noMob(LivingEntity attacker) {
		return attacker instanceof StandEntity stand && stand.getUser() instanceof Player ? null : attacker;
	}

	@ModifyExpressionValue(method = "isChallengerPlayerDamage(Lnet/minecraft/world/damagesource/DamageSource;)Z", require = 0, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/damagesource/DamageSource;getEntity()Lnet/minecraft/world/entity/Entity;"))
	private Entity jojo_ripples$userOfTheStand(Entity attacker) {
		return attacker instanceof StandEntity stand && stand.getUser() instanceof Player user ? user : attacker;
	}
}
