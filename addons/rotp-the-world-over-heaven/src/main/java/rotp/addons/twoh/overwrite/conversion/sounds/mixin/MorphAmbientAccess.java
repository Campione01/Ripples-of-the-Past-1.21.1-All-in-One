package rotp.addons.twoh.overwrite.conversion.sounds.mixin;

import javax.annotation.Nullable;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** A species probe's ambient sound (protected in vanilla). */
@Mixin(Mob.class)
public interface MorphAmbientAccess {
    @Nullable
    @Invoker("getAmbientSound")
    SoundEvent twoh$ambientSound();
}
