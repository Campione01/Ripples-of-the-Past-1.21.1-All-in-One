package rotp.addons.twoh.overwrite.conversion.interop.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.twoh.overwrite.conversion.interop.FormStandPlace;
import rotp.core.impl.stands._entitybase.StandMeleeReach;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** Whether a Stand flies out is asked with the same way as {@link MorphStandStrikeMixin} then places it with. */
@Mixin(value = StandMeleeReach.class, remap = false)
abstract class MorphStandFlyOutMixin {
    @WrapOperation(method = "fliesOutTo", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/phys/Vec3;length()D"))
    private static double twoh$pastTheForm(Vec3 way, Operation<Double> length, @Local(argsOnly = true) StandEntity stand) {
        return length.call(way) - FormStandPlace.addedBlocks(stand.getUser(), stand, way);
    }
}
