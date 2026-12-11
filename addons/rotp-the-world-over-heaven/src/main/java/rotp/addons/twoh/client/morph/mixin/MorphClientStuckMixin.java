package rotp.addons.twoh.client.morph.mixin;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.addons.twoh.client.morph.MorphClientMovement;

/** Cobwebs and the blocks his species ignores do not slow the local player on his own client either. */
@Mixin(Entity.class)
abstract class MorphClientStuckMixin {
    @Inject(method = "makeStuckInBlock", at = @At("HEAD"), cancellable = true)
    private void twoh$morphClientUnstuck(BlockState state, Vec3 multiplier, CallbackInfo callback) {
        if ((Object) this instanceof LocalPlayer player && MorphClientMovement.ignoresBlock(player, state)) {
            callback.cancel();
        }
    }
}
