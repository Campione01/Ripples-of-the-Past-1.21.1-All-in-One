package rotp.addons.twoh.mixin.worldrules;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import rotp.addons.twoh.worldrules.WorldRuleEnvironment;

@Mixin(LivingEntity.class)
public abstract class TwohLivingFallGravityMixin {
    @WrapMethod(method = "hurt")
    private boolean twoh$scaleFallDamage(DamageSource source, float amount, Operation<Boolean> original) {
        LivingEntity entity = (LivingEntity) (Object) this;
        if (!(entity.level() instanceof ServerLevel) || !source.is(DamageTypeTags.IS_FALL)) {
            return original.call(source, amount);
        }

        // Preserve vanilla fall distance, block modifiers and subclass reductions before scaling.
        double multiplier = WorldRuleEnvironment.gravityMultiplier(entity);
        return multiplier != 0.0 && original.call(source, (float) (amount * multiplier));
    }
}
