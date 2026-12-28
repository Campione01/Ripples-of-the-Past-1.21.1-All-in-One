package rotp.addons.twoh.overwrite.conversion.interop.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.twoh.overwrite.conversion.interop.FormStandPlace;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** The way to a target is measured from the user's middle, and the offset made of it is spread by a wide form: that part is taken off. */
@Mixin(value = EntityActionInstance.class, remap = false)
abstract class MorphStandStrikeMixin {
    @WrapOperation(method = "setStandFrontOffsetFromTarget",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/phys/Vec3;length()D"))
    private double twoh$pastTheForm(Vec3 way, Operation<Double> length, @Local(argsOnly = true) StandEntity stand) {
        return length.call(way) - FormStandPlace.addedBlocks(stand.getUser(), stand, way);
    }
}
