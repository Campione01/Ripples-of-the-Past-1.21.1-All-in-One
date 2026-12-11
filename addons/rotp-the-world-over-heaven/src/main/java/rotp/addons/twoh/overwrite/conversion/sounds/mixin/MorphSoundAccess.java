package rotp.addons.twoh.overwrite.conversion.sounds.mixin;

import javax.annotation.Nullable;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** A species probe's own hurt and death sounds and volume (protected in vanilla). */
@Mixin(LivingEntity.class)
public interface MorphSoundAccess {
    @Nullable
    @Invoker("getHurtSound")
    SoundEvent twoh$hurtSound(DamageSource source);

    @Nullable
    @Invoker("getDeathSound")
    SoundEvent twoh$deathSound();

    @Invoker("getSoundVolume")
    float twoh$soundVolume();
}
