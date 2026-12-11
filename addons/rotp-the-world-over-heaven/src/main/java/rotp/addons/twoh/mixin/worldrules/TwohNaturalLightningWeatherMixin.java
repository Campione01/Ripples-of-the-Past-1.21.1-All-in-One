package rotp.addons.twoh.mixin.worldrules;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.twoh.worldrules.WorldRuleEnvironment;

@Mixin(ServerLevel.class)
public abstract class TwohNaturalLightningWeatherMixin {
    @WrapOperation(method = "tickChunk", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;isRainingAt(Lnet/minecraft/core/BlockPos;)Z"))
    private boolean twoh$allowNaturalStrike(ServerLevel level, BlockPos strikePos, Operation<Boolean> original) {
        return WorldRuleEnvironment.weather(level, strikePos, null) == null && original.call(level, strikePos);
    }
}
