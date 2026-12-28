package rotp.addons.twoh.overwrite.conversion.abilities.mixin;

import java.util.List;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrownPotion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.twoh.overwrite.conversion.abilities.MorphPartImpacts;

@Mixin(ThrownPotion.class)
abstract class MorphSplashMixin {
    @ModifyExpressionValue(method = "applySplash", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getEntitiesOfClass(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"))
    private List<LivingEntity> twoh$morphSplashContacts(List<LivingEntity> targets,
            @Local(argsOnly = true) Iterable<MobEffectInstance> effects, @Local(argsOnly = true) Entity struck) {
        return MorphPartImpacts.splash((ThrownPotion) (Object) this, targets, effects, struck);
    }
}
