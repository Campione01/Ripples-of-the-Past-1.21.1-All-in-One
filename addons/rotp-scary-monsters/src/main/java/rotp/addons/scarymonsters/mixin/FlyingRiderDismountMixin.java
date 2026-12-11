package rotp.addons.scarymonsters.mixin;

import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.scarymonsters.entity.FlyingScaryDinosaur;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;

@Mixin(Player.class)
abstract class FlyingRiderDismountMixin {
    @Unique private int scaryMonsters$mountId = -1;
    @Unique private boolean scaryMonsters$mountingCrouch;

    @Inject(method = "tick", at = @At("HEAD"))
    private void scaryMonsters$clearAfterDismount(CallbackInfo callback) {
        if (scaryMonsters$mountId != -1 && !((Player) (Object) this).isPassenger()) scaryMonsters$mountId = -1;
    }

    @Inject(method = "wantsToStopRiding", at = @At("HEAD"), cancellable = true)
    private void scaryMonsters$useMountedCrouch(CallbackInfoReturnable<Boolean> result) {
        var player = (Player) (Object) this;
        if (!(player.getVehicle() instanceof ScaryDinosaurEntity dinosaur) || !dinosaur.isOrdinaryMount()) return;
        boolean crouched = player.isShiftKeyDown();
        if (scaryMonsters$mountId != dinosaur.getId()) {
            scaryMonsters$mountId = dinosaur.getId();
            scaryMonsters$mountingCrouch = crouched;
        }
        if (!crouched) scaryMonsters$mountingCrouch = false;
        if (scaryMonsters$mountingCrouch || dinosaur instanceof FlyingScaryDinosaur && !dinosaur.onGround()) {
            result.setReturnValue(false);
        }
    }
}
