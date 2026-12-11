package rotp.addons.twoh.overwrite.conversion.interop.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.twoh.overwrite.conversion.ConversionMorphs;
import rotp.core.api.entity.PlayerForms;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.entity_grab.LivingComponentGrab;

@Mixin(value = StandEntity.class, remap = false)
abstract class MorphStandRetractionMixin {
    @WrapOperation(method = "updatePosition", at = @At(value = "INVOKE",
            target = "Lrotp/core/powersystem/standpower/entity/StandEntity;isCloseToUser()Z"))
    private boolean twoh$finishReturnAtLargeMorphIdlePosition(StandEntity stand, Operation<Boolean> closeToUser,
            @Local(argsOnly = true) LivingEntity user) {
        if (closeToUser.call(stand)) {
            return true;
        }
        if (!(user instanceof Player player) || player.getBbWidth() <= player.getType().getDimensions().width()
                || stand.isManuallyControlled() || !stand.followingUserIsEnabled() || stand.getCurStandAction() != null
                || !stand.offsetFromUser.isIdle() || LivingComponentGrab.getEntityGrabbedBy(stand) != null
                || PlayerForms.form(player).filter(form -> form.speciesDimensions()
                        && ConversionMorphs.SOURCE.equals(form.source())).isEmpty()) {
            return false;
        }

        var userPosition = user.position();
        var idleOffset = stand.offsetFromUser.getPosition(user).subtract(userPosition);
        double idleDistance = idleOffset.length();
        if (idleDistance < 2.0D) {
            return false;
        }

        // Retraction flies toward the idle position, but StandEntity.move clamps its travel to the existing range.
        double travelRange = stand.getMaxRangeForMovement(user);
        var arrivalPosition = userPosition.add(idleOffset.scale(Math.min(1.0D, travelRange / idleDistance)));
        return stand.position().distanceToSqr(arrivalPosition) < 4.0D;
    }
}
