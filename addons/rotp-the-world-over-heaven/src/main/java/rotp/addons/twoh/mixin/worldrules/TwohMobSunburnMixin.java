package rotp.addons.twoh.mixin.worldrules;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.twoh.worldrules.WorldRuleDaylightHooks;
import rotp.addons.twoh.worldrules.WorldRuleEnvironment;

@Mixin(Mob.class)
abstract class TwohMobSunburnMixin {
    @ModifyExpressionValue(method = "isSunBurnTick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;isDay()Z"))
    private boolean twoh$localSunburnDaytime(boolean vanilla, @Share("sunDarken") LocalRef<Integer> sunDarken) {
        Mob mob = (Mob) (Object) this;
        if (!(mob.level() instanceof ServerLevel level)) return vanilla;
        Long time = WorldRuleEnvironment.localTimeForSunburn(mob);
        if (time == null) return vanilla;
        int darken = WorldRuleDaylightHooks.skyDarken(level, time,
                WorldRuleEnvironment.weather(level, mob.blockPosition(), mob));
        sunDarken.set(darken);
        return WorldRuleDaylightHooks.isDay(darken);
    }

    @ModifyExpressionValue(method = "isSunBurnTick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Mob;getLightLevelDependentMagicValue()F"))
    private float twoh$localSunburnBrightness(float vanilla, @Share("sunDarken") LocalRef<Integer> sunDarken) {
        Integer darken = sunDarken.get();
        return darken == null ? vanilla
                : WorldRuleDaylightHooks.sunburnBrightness((Mob) (Object) this, darken, vanilla);
    }

    @WrapOperation(method = "isSunBurnTick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;canSeeSky(Lnet/minecraft/core/BlockPos;)Z"))
    private boolean twoh$localSunburnExposure(Level level, BlockPos pos, Operation<Boolean> original,
                                              @Share("sunDarken") LocalRef<Integer> sunDarken) {
        if (sunDarken.get() != null && level instanceof ServerLevel server && WorldRuleDaylightHooks.hasRealmSky(server)) {
            // Check the roof against the arena's local sun before the queued light update.
            return WorldRuleDaylightHooks.hasOpenSunburnColumn(server, pos);
        }
        return original.call(level, pos);
    }
}
