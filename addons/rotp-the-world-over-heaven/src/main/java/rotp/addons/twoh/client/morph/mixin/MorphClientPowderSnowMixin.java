package rotp.addons.twoh.client.morph.mixin;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.PowderSnowBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import rotp.addons.twoh.client.morph.MorphClientMovement;

/** The local player walks on powder snow on his own client as his species does on the server. */
@Mixin(PowderSnowBlock.class)
abstract class MorphClientPowderSnowMixin {
    @Inject(method = "canEntityWalkOnPowderSnow", at = @At("RETURN"), cancellable = true)
    private static void twoh$morphClientPowderSnow(Entity entity, CallbackInfoReturnable<Boolean> result) {
        if (!result.getReturnValue() && entity instanceof LocalPlayer player && MorphClientMovement.walksOnPowderSnow(player)) {
            result.setReturnValue(true);
        }
    }
}
