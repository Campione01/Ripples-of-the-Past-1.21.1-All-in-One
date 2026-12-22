package rotp.core.mixin.damage;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Zoglin;
import net.minecraft.world.entity.monster.hoglin.Hoglin;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.monster.piglin.PiglinBrute;
import net.minecraft.world.entity.monster.warden.Warden;
import rotp.core.powersystem.standpower.StandUtil;

/** They answer a hit in their own hurt, past setLastHurtByMob, where every other creature is told the user. Their anger
 * would go to a Stand they may not attack, and leave the one they were after. */
@Mixin({Piglin.class, PiglinBrute.class, Hoglin.class, Zoglin.class, Warden.class})
abstract class BrainMobRetaliationMixin {
	@ModifyExpressionValue(method = "hurt", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/damagesource/DamageSource;getEntity()Lnet/minecraft/world/entity/Entity;"))
	private Entity jojo_ripples$blameTheUser(Entity attacker) {
		return attacker instanceof LivingEntity living ? StandUtil.getStandUser(living) : attacker;
	}
}
