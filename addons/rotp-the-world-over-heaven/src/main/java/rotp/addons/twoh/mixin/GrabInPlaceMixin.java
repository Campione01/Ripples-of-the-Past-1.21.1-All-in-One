package rotp.addons.twoh.mixin;

import javax.annotation.Nullable;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohGrabBlinkAbility;
import rotp.addons.twoh.TwohGrabBlinkSync;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.entity_grab.LivingComponentGrab;

@Mixin(value = LivingComponentGrab.class, remap = false)
abstract class GrabInPlaceMixin {
    @Shadow @Final private LivingEntity thisEntity;
    @Shadow @Nullable private LivingEntity grabbingEntity;

    // Correct the requested grip position before core sweeps it in stopped time.
    @ModifyExpressionValue(method = "positionInGrip",
            slice = @Slice(from = @At(value = "INVOKE", target =
                    "Lnet/minecraft/world/entity/LivingEntity;position()Lnet/minecraft/world/phys/Vec3;", ordinal = 0)),
            at = @At(value = "INVOKE", target =
                    "Lnet/minecraft/world/phys/Vec3;add(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;",
                    ordinal = 0))
    private Vec3 twoh$clearGripFloor(Vec3 position) {
        if (grabbingEntity instanceof StandEntity stand
                && TheWorldOverHeavenAddon.STAND_ID.equals(stand.getStandType()) && TwohConfig.enabled()) {
            return TwohGrabBlinkAbility.clearGripFloor(thisEntity, position);
        }
        return position;
    }

    @WrapOperation(method = "positionInGrip", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/entity/LivingEntity;setPos(Lnet/minecraft/world/phys/Vec3;)V"))
    private void twoh$applyFixedGrip(LivingEntity target, Vec3 pos, Operation<Void> original) {
        original.call(target, TwohGrabBlinkSync.gripPosition(target, grabbingEntity, pos));
    }

    @Inject(method = "setGrabbedBy(Lnet/minecraft/world/entity/LivingEntity;Z)V", at = @At("TAIL"))
    private void twoh$clearFixedGrip(@Nullable LivingEntity carrier, boolean updateReleasePosition, CallbackInfo ci) {
        if (carrier == null) {
            TwohGrabBlinkSync.clearAnchor(thisEntity);
        }
    }
}