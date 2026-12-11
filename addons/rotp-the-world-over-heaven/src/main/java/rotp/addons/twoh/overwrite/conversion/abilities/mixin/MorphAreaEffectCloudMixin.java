package rotp.addons.twoh.overwrite.conversion.abilities.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.entity.AreaEffectCloud;
import org.spongepowered.asm.mixin.Mixin;
import rotp.addons.twoh.overwrite.conversion.abilities.MorphAbilityService;

@Mixin(AreaEffectCloud.class)
abstract class MorphAreaEffectCloudMixin {
    @WrapMethod(method = "tick")
    private void twoh$attributeMorphCloud(Operation<Void> original) {
        try (var scope = MorphAbilityService.effectSourceScope((AreaEffectCloud) (Object) this)) {
            original.call();
        }
    }
}
