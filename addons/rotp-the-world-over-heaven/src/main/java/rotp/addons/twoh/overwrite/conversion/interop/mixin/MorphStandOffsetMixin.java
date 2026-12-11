package rotp.addons.twoh.overwrite.conversion.interop.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.twoh.overwrite.conversion.ConversionMorphs;
import rotp.core.api.entity.PlayerForms;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandOffsetFromUser;
import rotp.core.subsystems.entity_grab.LivingComponentGrab;

@Mixin(value = StandOffsetFromUser.class, remap = false)
abstract class MorphStandOffsetMixin {
    @Shadow private StandEntity standEntity;

    @Shadow public abstract boolean isIdle();

    @WrapOperation(method = "getPosition", at = @At(value = "INVOKE",
            target = "Lrotp/core/powersystem/standpower/entity/StandOffsetFromUser;scaleOffsetForUser(Lnet/minecraft/world/phys/Vec3;FFFF)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 twoh$keepSmallMorphIdleOffset(Vec3 offset, float width, float height, float defaultWidth, float defaultHeight,
            Operation<Vec3> scale, @Local(argsOnly = true) LivingEntity user) {
        if (width < defaultWidth && user instanceof Player player
                && standEntity.isFollowingUser() && standEntity.getCurStandAction() == null && isIdle()
                && LivingComponentGrab.getEntityGrabbedBy(standEntity) == null
                && PlayerForms.form(player).filter(form -> form.speciesDimensions()
                        && ConversionMorphs.SOURCE.equals(form.source())).isPresent()) {
            // Keep the ordinary idle distance for small morphs. Larger forms already follow the core size rule.
            return scale.call(offset, defaultWidth, defaultHeight, defaultWidth, defaultHeight);
        }
        return scale.call(offset, width, height, defaultWidth, defaultHeight);
    }
}
