package rotp.addons.twoh.mixin.worldrules;

import net.minecraft.world.level.GameRules;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.twoh.worldrules.WorldRuleGameruleOrigins;

@Mixin(GameRules.class)
abstract class TwohGameruleOriginMixin {
    @Inject(method = "register" + WorldRuleMixinGuard.REGISTER, at = @At("RETURN"))
    private static void twoh$recordGameruleOrigin(String id, GameRules.Category category, GameRules.Type<?> type,
            CallbackInfoReturnable<GameRules.Key<?>> result) {
        WorldRuleGameruleOrigins.register(result.getReturnValue(), type);
    }
}
