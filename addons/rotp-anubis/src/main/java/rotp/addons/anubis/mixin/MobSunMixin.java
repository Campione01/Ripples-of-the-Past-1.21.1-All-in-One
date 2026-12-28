package rotp.addons.anubis.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.anubis.grip.Grips;

/** The game's burning by day, see {@link Grips#keepsFromTheSun}; {@link SunWeaknessMixin} is the core's. There is no event for it. */
@Mixin(Mob.class)
abstract class MobSunMixin {
    @ModifyReturnValue(method = "isSunBurnTick", at = @At("RETURN"))
    private boolean anubis$bearsTheSun(boolean burns) {
        return burns && !Grips.keepsFromTheSun((Mob) (Object) this);
    }
}
