package rotp.addons.scarymonsters.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.AbstractMinecartContainer;
import net.minecraft.world.entity.vehicle.ChestBoat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.scarymonsters.object.SourcePose;

@Mixin({AbstractMinecartContainer.class, ChestBoat.class})
abstract class PosedVehicleContainerMixin {
    @Inject(method = "remove", at = @At("HEAD"), cancellable = true)
    private void scaryMonsters$takeBeforeSpilling(Entity.RemovalReason reason, CallbackInfo result) {
        if (reason.shouldDestroy() && SourcePose.breakEntity((Entity) (Object) this, null)) result.cancel();
    }
}
