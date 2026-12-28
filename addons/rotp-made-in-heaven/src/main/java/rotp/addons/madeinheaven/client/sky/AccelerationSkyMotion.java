package rotp.addons.madeinheaven.client.sky;

import javax.annotation.Nullable;

import rotp.core.api.client.render.ClientSkyMotion;
import rotp.core.api.client.render.ClientSkyMotions;
import rotp.core.api.client.render.ClientSkyRenderers;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;

/**
 * The accelerating sky's motion (DESIGN B.1 S0) on the core's sky motion: the clouds race up to forty times vanilla's
 * speed as the acceleration grows, and where the core draws vanilla's sky (this module's own sky cannot) the stars
 * leave short fading trails along the sky's turn at the day's real rate (AccelerationSkyRules). The clouds keep where
 * they raced to once the acceleration ends, so they never jump back; that offset goes only where nobody sees it, with a
 * new level or under a sky drawn in place of vanilla's (the cinematic's). The core draws none of it under a shader
 * pack or a replaced sky.
 */
@OnlyIn(Dist.CLIENT)
public final class AccelerationSkyMotion {
    private static final ClientSkyMotion MOTION = new ClientSkyMotion() {
        @Override
        public double cloudTimeOffsetTicks(float partialTick) {
            ClientLevel current = level;
            if (current == null) {
                return cloudTicks;
            }
            double now = AccelerationSkyRules.gameTime(current.getGameTime(), partialTick);
            if (!Double.isNaN(frameAt)) {
                cloudTicks = AccelerationSkyRules.cloudTicks(cloudTicks, AccelerationSkyRules.cloudSpeed(strength),
                        now - frameAt);
            }
            frameAt = now;
            return cloudTicks;
        }

        @Override
        public float starTrailDegrees(float partialTick) {
            return AccelerationSkyRules.starTrailDegrees((float) SkyClock.rate(), strength);
        }
    };
    private static double cloudTicks;
    private static double frameAt = Double.NaN;
    private static float strength;
    @Nullable private static ClientLevel level;

    private AccelerationSkyMotion() {}

    /** At client construction, with the core's sky motion (FEATURE_CLIENT_SKY_MOTION_V1). */
    public static void register() {
        ClientSkyMotions.register(MadeInHeavenAddon.id("acceleration_sky"), AccelerationSky.PRIORITY,
                query -> motion(query.level()));
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> forget());
        NeoForge.EVENT_BUS.addListener(LevelEvent.Unload.class, event -> {
            if (event.getLevel() == level) {
                forget();
            }
        });
    }

    /** The level is gone (logout, or another level replaced it): nothing of it is kept. */
    static void forget() {
        level = null;
        cloudTicks = 0.0D;
        frameAt = Double.NaN;
        strength = 0.0F;
    }

    @Nullable
    private static ClientSkyMotion motion(ClientLevel current) {
        if (current != level || ClientSkyRenderers.suppressesClouds(current)) {
            level = current;
            cloudTicks = 0.0D;
            frameAt = Double.NaN;
        }
        strength = AccelerationSky.strength(current);
        if (strength <= 0.0F && cloudTicks == 0.0D) {
            return null;
        }
        return MOTION;
    }
}
