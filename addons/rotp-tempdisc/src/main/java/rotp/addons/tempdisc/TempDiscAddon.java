package rotp.addons.tempdisc;

import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.ModConfigSpec;

@Mod(TempDiscAddon.MOD_ID)
public final class TempDiscAddon {
    public static final String MOD_ID = "rotp_tempdisc";
    public static final ModConfigSpec.IntValue DURATION_SECONDS;
    public static final ModConfigSpec.IntValue COOLDOWN_SECONDS;
    private static final ModConfigSpec SPEC;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        DURATION_SECONDS = builder.comment("How long a borrowed Stand lasts, in seconds.")
                .defineInRange("durationSeconds", 300, 1, 36000);
        COOLDOWN_SECONDS = builder.comment("Seconds before another Stand disc can be used after restoration.")
                .defineInRange("cooldownSeconds", 60, 0, 36000);
        SPEC = builder.build();
    }

    public TempDiscAddon(ModContainer container) {
        container.registerConfig(ModConfig.Type.COMMON, SPEC);
        if (FMLEnvironment.dist.isClient()) {
            ClientConfigScreen.register(container);
        }
    }

    // Its own class so that only the physical client loads the config GUI classes.
    private static final class ClientConfigScreen {
        private ClientConfigScreen() {}

        static void register(ModContainer container) {
            container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
        }
    }
}
