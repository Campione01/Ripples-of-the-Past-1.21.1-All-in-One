package rotp.addons.twoh.mixin.worldrules;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.PhantomSpawner;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.twoh.worldrules.WorldRuleDaylightHooks;
import rotp.addons.twoh.worldrules.WorldRuleEnvironment;

@Mixin(PhantomSpawner.class)
abstract class TwohPhantomSpawnTimeMixin {
    @Unique private static final int twoh$PHANTOM_DARKNESS = 5;

    @ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;getSkyDarken()I"))
    private int twoh$allowLocalNight(int vanilla, @Local(argsOnly = true) ServerLevel level,
                                    @Share("phantomNativeDarken") LocalIntRef nativeDarken) {
        nativeDarken.set(vanilla);
        if (vanilla < twoh$PHANTOM_DARKNESS && level.dimensionType().hasSkyLight()) {
            // Open the native level gate only when the loop has a candidate in local darkness.
            for (ServerPlayer player : level.players()) {
                if (!player.isSpectator() && twoh$phantomDarkEnough(level, player, vanilla)) {
                    return twoh$PHANTOM_DARKNESS;
                }
            }
        }
        return vanilla;
    }

    @ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;isSpectator()Z"))
    private boolean twoh$skipLocalDaylightPlayer(boolean spectator, @Local(argsOnly = true) ServerLevel level,
                                                @Local ServerPlayer player,
                                                @Share("phantomNativeDarken") LocalIntRef nativeDarken) {
        return spectator || (level.dimensionType().hasSkyLight()
                && !twoh$phantomDarkEnough(level, player, nativeDarken.get()));
    }

    @Unique
    private static boolean twoh$phantomDarkEnough(ServerLevel level, ServerPlayer player, int vanilla) {
        BlockPos pos = player.blockPosition();
        Long time = WorldRuleEnvironment.localTime(level, pos, player);
        int darken = time == null ? vanilla : WorldRuleDaylightHooks.skyDarken(level, time,
                WorldRuleEnvironment.weather(level, pos, player));
        return darken >= twoh$PHANTOM_DARKNESS;
    }
}
