package rotp.core.mixin.damage;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import rotp.core.api.damage.LimitBreakingHits;

@Mixin(Entity.class)
abstract class EntityLimitMixin {
	@WrapMethod(method = "isInvulnerableTo")
	private boolean jojo_ripples$maskEntityCheck(DamageSource source, Operation<Boolean> original) {
		return LimitBreakingHits.baseCheck(source, () -> original.call(source));
	}
}
