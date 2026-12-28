package rotp.addons.twoh.overwrite.position.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The counters a renderer reads a swim and a glide from, which a position echo's stand-in never ticks itself. */
@Mixin(LivingEntity.class)
public interface PositionEchoBodyAccessor {
    @Accessor("swimAmount")
    void rotpTwoh$setSwimAmount(float amount);

    @Accessor("swimAmountO")
    void rotpTwoh$setSwimAmountO(float amount);

    @Accessor("fallFlyTicks")
    void rotpTwoh$setFallFlyTicks(int ticks);
}
