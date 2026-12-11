package rotp.addons.twoh.overwrite.conversion.sounds.mixin;

import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** A species probe is as wet as the player (its sounds may differ in water); it never ticks, so it is set by hand. */
@Mixin(Entity.class)
public interface MorphWaterAccess {
    @Accessor("wasTouchingWater")
    void twoh$setTouchingWater(boolean value);
}
