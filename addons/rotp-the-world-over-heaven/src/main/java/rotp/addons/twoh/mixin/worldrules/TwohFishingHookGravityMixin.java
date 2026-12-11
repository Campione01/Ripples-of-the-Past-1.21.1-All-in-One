package rotp.addons.twoh.mixin.worldrules;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.projectile.FishingHook;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import rotp.addons.twoh.worldrules.WorldRuleEnvironment;

@Mixin(FishingHook.class)
public abstract class TwohFishingHookGravityMixin {
    @ModifyConstant(method = "tick", constant = @Constant(doubleValue = -0.03))
    private double twoh$scaleFishingHookGravity(double gravity) {
        FishingHook hook = (FishingHook) (Object) this;
        return hook.level() instanceof ServerLevel ? gravity * WorldRuleEnvironment.gravityMultiplier(hook) : gravity;
    }
}
