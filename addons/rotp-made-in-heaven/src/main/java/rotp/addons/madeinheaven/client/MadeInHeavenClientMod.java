package rotp.addons.madeinheaven.client;

import java.util.List;
import java.util.Set;

import com.electronwill.nightconfig.core.UnmodifiableConfig;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import rotp.core.api.RotpAddonApi;
import rotp.core.api.client.time.ClientEntityClockRates;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.addons.madeinheaven.MadeInHeavenServerConfig;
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
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.ConfigurationScreen.ConfigurationSectionScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

@Mod(value = MadeInHeavenAddon.MOD_ID, dist = Dist.CLIENT)
public final class MadeInHeavenClientMod {
    public MadeInHeavenClientMod(ModContainer modContainer) {
        modContainer.registerExtensionPoint(
                IConfigScreenFactory.class, (mod, parent) -> new ConfigurationScreen(mod, parent, SettingsScreen::new));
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

    private static final class SettingsScreen extends ConfigurationSectionScreen {
        private static final Set<String> LEGACY_SECTIONS = Set.of("catchUp", "dead", "reroll", "fate");

        SettingsScreen(Screen parent, ModConfig.Type type, ModConfig config, Component title) {
            super(parent, type, config, title, (context, key, element) ->
                    context.modSpec() == MadeInHeavenServerConfig.SPEC
                            && context.keylist().equals(List.of("timeAcceleration")) && key.equals("accelerationMode")
                            ? null : element);
        }

        @Override
        protected Element createSection(String key, UnmodifiableConfig subconfig, UnmodifiableConfig subsection) {
            if (context.modSpec() == MadeInHeavenServerConfig.SPEC && LEGACY_SECTIONS.contains(key)) {
                return null;
            }
            return super.createSection(key, subconfig, subsection);
        }
    }
}
