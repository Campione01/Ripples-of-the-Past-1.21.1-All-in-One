package rotp.addons.twoh.overwrite.conversion.interop.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.twoh.overwrite.conversion.ConversionMorphs;
import rotp.addons.twoh.overwrite.conversion.interop.FormStandPlace;
import rotp.core.api.entity.PlayerForms;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandOffsetFromUser;
import rotp.core.subsystems.entity_grab.LivingComponentGrab;

@Mixin(value = StandOffsetFromUser.class, remap = false)
abstract class MorphStandOffsetMixin {
    @Shadow private StandEntity standEntity;

    @Shadow public abstract boolean isIdle();

    @WrapOperation(method = "scaleForPose", at = @At(value = "INVOKE",
            target = "Lrotp/core/powersystem/standpower/entity/StandOffsetFromUser;scaleOffsetForUser(Lnet/minecraft/world/phys/Vec3;DD)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 twoh$keepSmallMorphIdleOffset(Vec3 offset, double horizontal, double vertical,
            Operation<Vec3> scale, @Local(argsOnly = true) LivingEntity user) {
        if (user instanceof Player player && PlayerForms.form(player).filter(form -> form.speciesDimensions()
                && ConversionMorphs.SOURCE.equals(form.source())).isPresent()) {
            // The core ratios already contain pose and direct size. Add only the form's standing proportions.
            var form = PlayerForms.dimensions(player, Pose.STANDING);
            var normal = player.getType().getDimensions();
            if (form != null && !(form.width() < normal.width() && standEntity.isFollowingUser()
                    && standEntity.getCurStandAction() == null && isIdle()
                    && LivingComponentGrab.getEntityGrabbedBy(standEntity) == null)) {
                horizontal *= form.width() > normal.width() ? FormStandPlace.spread(player, offset) : form.width() / normal.width();
                // From up there he looks down at whoever stands before him: the Stand goes to them, not into the ground he stands on.
                vertical *= form.height() > normal.height() && offset.y < 0 && player.onGround() ? 0 : form.height() / normal.height();
            }
        }
        return scale.call(offset, horizontal, vertical);
    }
}
