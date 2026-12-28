package rotp.addons.novemberrain.client;

import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;
import rotp.addons.novemberrain.rainfx.RainFxScope;

/** How November Rain's zone rain is drawn on this client. */
public final class NovemberRainClientConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.EnumValue<RainFxScope.Setting> SHADER_RAIN;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        SHADER_RAIN = builder
                .comment("Under a shader pack: AUTO picks by what the pack does with rain in clear weather, "
                        + "STREAKS draws the rain through the pack's own weather, OWN draws November Rain's own rain.")
                .defineEnum("novemberRainShaderRain", RainFxScope.Setting.AUTO);
        SPEC = builder.build();
    }

    private NovemberRainClientConfig() {}

    /** Called once from the mod's constructor on the client. */
    public static void register(ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, SPEC);
    }

    public static RainFxScope.Setting shaderRain() {
        return SPEC.isLoaded() ? SHADER_RAIN.get() : RainFxScope.Setting.AUTO;
    }
}
