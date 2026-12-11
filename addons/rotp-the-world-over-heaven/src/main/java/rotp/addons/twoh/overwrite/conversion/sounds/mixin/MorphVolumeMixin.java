package rotp.addons.twoh.overwrite.conversion.sounds.mixin;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import rotp.addons.twoh.overwrite.conversion.sounds.MorphSounds;

/** A morphed player's hurt and death sounds carry as far as his species' (a ghast's 5, a warden's 4). */
@Mixin(LivingEntity.class)
abstract class MorphVolumeMixin {
    @Inject(method = "getSoundVolume", at = @At("HEAD"), cancellable = true)
    private void twoh$speciesVolume(CallbackInfoReturnable<Float> result) {
        if ((Object) this instanceof Player player) {
            LivingEntity voice = MorphSounds.voice(player);
            if (voice != null) {
                result.setReturnValue(MorphSounds.volume(voice));
            }
        }
    }
}
