package rotp.addons.madeinheaven.client;

import rotp.core.api.RotpAddonApi;
import rotp.core.api.client.time.ClientEntityClockRates;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.addons.madeinheaven.client.cinematic.CriticalPointClient;
import rotp.addons.madeinheaven.client.cinematic.UniverseCinematicClient;
import rotp.addons.madeinheaven.client.sky.AccelerationSky;
import rotp.addons.madeinheaven.client.sky.AccelerationSkyMotion;
import rotp.addons.madeinheaven.client.sky.ClimbRing;
import rotp.addons.madeinheaven.client.sky.NewUniverseStarField;
import rotp.addons.madeinheaven.state.TimeLagService;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

@Mod(value = MadeInHeavenAddon.MOD_ID, dist = Dist.CLIENT)
public final class MadeInHeavenClientMod {
    public MadeInHeavenClientMod(ModContainer modContainer) {
        modContainer.registerExtensionPoint(
                IConfigScreenFactory.class, ConfigurationScreen::new);
        // A1-CLOCK: idle animations keep the pace of the being's own time.
        ClientEntityClockRates.register(
                MadeInHeavenAddon.id("time_acceleration"),
                TimeLagService::clockRate);
        DopamineTint.register();
        UniverseCinematicClient.register();
        CriticalPointClient.register();
        AccelerationSky.register();
        ClimbRing.register();
        // Racing clouds and star trails need the core's sky motion; an older core keeps vanilla's.
        if (RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_CLIENT_SKY_MOTION_V1)) {
            AccelerationSkyMotion.register();
        }
        // The new universe's stars need the core's star-field hook; an older core keeps vanilla's.
        if (RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_CLIENT_STAR_FIELDS_V1)) {
            NewUniverseStarField.register();
        }
    }
}
