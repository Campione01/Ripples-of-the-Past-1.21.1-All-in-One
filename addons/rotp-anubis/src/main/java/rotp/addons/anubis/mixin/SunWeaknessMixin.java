package rotp.addons.anubis.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.anubis.grip.Grips;
import rotp.core.impl.powers.vampirism.SunWeakness;

/** The core's own damage by day, see {@link Grips#keepsFromTheSun}; {@link MobSunMixin} is the game's. */
@Mixin(SunWeakness.class)
abstract class SunWeaknessMixin {
    @ModifyReturnValue(method = "hasSunWeakness", at = @At("RETURN"))
    private static boolean anubis$bearsTheSun(boolean weak, LivingEntity being) {
        return weak && !Grips.keepsFromTheSun(being);
    }
}
