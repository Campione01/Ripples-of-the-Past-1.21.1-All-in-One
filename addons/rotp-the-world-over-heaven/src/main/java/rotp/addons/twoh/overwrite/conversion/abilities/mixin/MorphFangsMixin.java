package rotp.addons.twoh.overwrite.conversion.abilities.mixin;

import java.util.List;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.EvokerFangs;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.twoh.overwrite.conversion.abilities.MorphPartImpacts;

@Mixin(EvokerFangs.class)
abstract class MorphFangsMixin {
    @ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getEntitiesOfClass(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"))
    private List<LivingEntity> twoh$morphFangsContacts(List<LivingEntity> targets) {
        return MorphPartImpacts.lineFangs((EvokerFangs) (Object) this, targets);
    }
}
