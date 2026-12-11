package rotp.addons.twoh.client.mixin.env;

import org.spongepowered.asm.mixin.Mixin;

import net.minecraft.client.multiplayer.ClientLevel;
import rotp.addons.twoh.client.env.EnvClient;
import rotp.addons.twoh.client.env.EnvSky;

/**
 * The client level's own time defaults (LevelAccessor.dayTime, LevelTimeAccess.getTimeOfDay) follow the camera's time
 * while a time rule is near (ADDENDUM-52 section 3): the sun, moon, stars, sunrise colour and sky darkening of vanilla
 * read getTimeOfDay with the partial tick, so a switch slides smoothly between ticks.
 */
@Mixin(ClientLevel.class)
abstract class ClientLevelEnvMixin {
    public long dayTime() {
        ClientLevel level = (ClientLevel) (Object) this;
        return EnvClient.timeOn(level) ? EnvClient.dayTime(level) : level.getLevelData().getDayTime();
    }

    public float getTimeOfDay(float partialTick) {
        ClientLevel level = (ClientLevel) (Object) this;
        if (EnvClient.timeOn(level)) {
            return (float) EnvSky.timeOfDay(EnvClient.dayTimeOfDay(level, partialTick));
        }
        return level.dimensionType().timeOfDay(dayTime());
    }
}
