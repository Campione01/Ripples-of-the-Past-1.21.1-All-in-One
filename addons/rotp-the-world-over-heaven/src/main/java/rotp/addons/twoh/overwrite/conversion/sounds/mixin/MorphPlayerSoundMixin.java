package rotp.addons.twoh.overwrite.conversion.sounds.mixin;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import rotp.addons.twoh.overwrite.conversion.sounds.MorphSounds;

/** A morphed player is hurt and dies with his species' sounds, on the server (heard by others) and on his client. */
@Mixin(Player.class)
abstract class MorphPlayerSoundMixin {
    @Inject(method = "getHurtSound", at = @At("HEAD"), cancellable = true)
    private void twoh$speciesHurtSound(DamageSource source, CallbackInfoReturnable<SoundEvent> result) {
        LivingEntity voice = MorphSounds.voice((Player) (Object) this);
        if (voice != null) {
            result.setReturnValue(MorphSounds.hurt(voice, source));
        }
    }

    @Inject(method = "getDeathSound", at = @At("HEAD"), cancellable = true)
    private void twoh$speciesDeathSound(CallbackInfoReturnable<SoundEvent> result) {
        LivingEntity voice = MorphSounds.voice((Player) (Object) this);
        if (voice != null) {
            result.setReturnValue(MorphSounds.death(voice));
        }
    }
}
