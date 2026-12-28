package rotp.addons.twoh.mixin.worldrules;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.twoh.worldrules.WorldRuleDaylightHooks;
import rotp.addons.twoh.worldrules.WorldRuleEnvironment;
import rotp.addons.twoh.worldrules.WorldRuleEnvironment.Weather;
import rotp.core.impl.powers.vampirism.SunWeakness;

@Mixin(value = SunWeakness.class, remap = false)
abstract class TwohCoreSunburnMixin {
    // Override natural daylight only. A projected LIGHT field cannot darken a zone or exempt its author.
    private static final String ENTITY_SUNNY =
            "isSunny(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/LivingEntity;)Z";

    @ModifyExpressionValue(method = ENTITY_SUNNY, at = @At(value = "INVOKE",
            target = "Lrotp/core/impl/powers/vampirism/SunWeakness;isSunny(Lnet/minecraft/world/level/Level;)Z"))
    private static boolean twoh$localUltravioletDaytime(boolean vanilla,
                                                        @Local(argsOnly = true) LivingEntity entity,
                                                        @Local(argsOnly = true) Level originalLevel,
                                                        @Share("sunDarken") LocalRef<Integer> sunDarken) {
        if (!(originalLevel instanceof ServerLevel level) || entity.level() != level) return vanilla;
        Long time = WorldRuleEnvironment.localTimeForSunburn(entity);
        if (time == null) return vanilla;
        Weather weather = WorldRuleEnvironment.weather(level, entity.blockPosition(), entity);
        int darken = WorldRuleDaylightHooks.skyDarken(level, time, weather);
        sunDarken.set(darken);
        return (level.dimensionType().hasSkyLight() || WorldRuleDaylightHooks.hasVirtualSun(level))
                && !level.dimensionType().hasCeiling()
                && WorldRuleDaylightHooks.isDay(darken)
                && (weather == null ? !level.isRaining() && !level.isThundering() : !weather.isRain());
    }

    @ModifyExpressionValue(method = ENTITY_SUNNY, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;getLightLevelDependentMagicValue()F"))
    private static float twoh$localUltravioletBrightness(float vanilla, @Local(argsOnly = true) LivingEntity entity,
                                                        @Share("sunDarken") LocalRef<Integer> sunDarken) {
        Integer darken = sunDarken.get();
        return darken == null ? vanilla : WorldRuleDaylightHooks.sunburnBrightness(entity, darken, vanilla);
    }

    @WrapOperation(method = ENTITY_SUNNY, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;canSeeSky(Lnet/minecraft/core/BlockPos;)Z"))
    private static boolean twoh$localUltravioletExposure(Level level, BlockPos pos, Operation<Boolean> original,
                                                         @Share("sunDarken") LocalRef<Integer> sunDarken) {
        if (sunDarken.get() != null && level instanceof ServerLevel server && WorldRuleDaylightHooks.hasRealmSky(server)) {
            // Check the roof against the arena's local sun before the queued light update.
            return WorldRuleDaylightHooks.hasOpenSunburnColumn(server, pos);
        }
        return original.call(level, pos);
    }
}
