package rotp.addons.twoh.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import rotp.addons.twoh.TwohTrueDamage;
import rotp.core.powersystem.standpower.entity.StandEntity;

@Mixin(value = StandEntity.class, remap = false)
abstract class ArmamentStandAttackMixin {
    @WrapMethod(method = "hurtWithStandAttack")
    private boolean twoh$standHit(Entity target, DamageSource source, float amount, Operation<Boolean> original) {
        DamageSource routed = TwohTrueDamage.forDirectAttack(target, source);
        return routed != null && original.call(target, routed, amount);
    }
}