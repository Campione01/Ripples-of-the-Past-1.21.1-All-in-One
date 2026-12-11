package rotp.addons.softandwet.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.softandwet.plunder.PlunderEvents;

@Mixin({Entity.class, Player.class})
abstract class EntitySoundPlunderMixin {
    @WrapOperation(method = "playSound(Lnet/minecraft/sounds/SoundEvent;FF)V", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/level/Level;playSound(Lnet/minecraft/world/entity/player/Player;DDD"
                    + "Lnet/minecraft/sounds/SoundEvent;Lnet/minecraft/sounds/SoundSource;FF)V"))
    private void softAndWet$markSoundSource(Level level, Player excluded, double x, double y, double z,
                                            SoundEvent sound, SoundSource source, float volume, float pitch,
                                            Operation<Void> original) {
        if (level.isClientSide()) {
            original.call(level, excluded, x, y, z, sound, source, volume, pitch);
        } else {
            PlunderEvents.withSoundSource((Entity) (Object) this,
                    () -> original.call(level, excluded, x, y, z, sound, source, volume, pitch));
        }
    }
}
