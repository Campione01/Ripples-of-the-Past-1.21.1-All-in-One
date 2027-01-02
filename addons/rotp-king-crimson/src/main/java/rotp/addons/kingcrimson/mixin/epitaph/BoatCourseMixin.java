package rotp.addons.kingcrimson.mixin.epitaph;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.world.entity.vehicle.Boat;
import rotp.addons.kingcrimson.epitaph.human.SaddleCourse;
import rotp.addons.kingcrimson.epitaph.sandbox.EpitaphSandbox;

/** A boat of a room whose rider is on his course answers to his paddles where it answers to them on his own client. */
@Mixin(value = Boat.class, priority = 900)
public abstract class BoatCourseMixin {
    @Shadow
    private void controlBoat() {}

    @Inject(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/vehicle/Boat;floatBoat()V",
            shift = At.Shift.AFTER))
    private void kingCrimson$paddledInItsRoom(CallbackInfo ci) {
        if (EpitaphSandbox.depth == 0) {
            return;
        }
        if (SaddleCourse.driven == (Object) this) {
            controlBoat();
        }
    }
}
