package rotp.addons.twoh.mixin.worldrules;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.twoh.worldrules.WorldRuleEnvironment;

@Mixin(Entity.class)
public abstract class TwohEntityWeatherMixin {
    @Inject(method = "isInRain", at = @At("HEAD"), cancellable = true)
    private void twoh$useEntityWeather(CallbackInfoReturnable<Boolean> result) {
        Entity entity = (Entity) (Object) this;
        if (entity.level() instanceof ServerLevel level) {
            WorldRuleEnvironment.Weather weather = WorldRuleEnvironment.weather(level, entity.blockPosition(), entity);
            if (weather != null) {
                result.setReturnValue(weather.isRain());
            }
        }
    }
}
