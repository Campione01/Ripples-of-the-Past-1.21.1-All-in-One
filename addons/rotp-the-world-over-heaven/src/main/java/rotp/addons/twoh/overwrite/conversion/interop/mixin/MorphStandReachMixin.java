package rotp.addons.twoh.overwrite.conversion.interop.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.twoh.overwrite.conversion.FormReach;
import rotp.core.impl.stands._entitybase.StandEntityPunchAbility;

/** The reach of a large form is that of its own arms: how far a Stand aims and strikes stays as its user has it without the form. */
@Mixin(value = StandEntityPunchAbility.class, remap = false)
abstract class MorphStandReachMixin {
    @ModifyExpressionValue(method = "userAimReach(Lnet/minecraft/world/entity/LivingEntity;Lrotp/core/powersystem/standpower/entity/StandEntity;D)D",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/LivingEntity;getAttribute(Lnet/minecraft/core/Holder;)Lnet/minecraft/world/entity/ai/attributes/AttributeInstance;"))
    private static AttributeInstance twoh$ownReach(AttributeInstance reach) {
        return FormReach.withoutForm(reach);
    }
}
