package rotp.addons.anubis.client.fx;

import net.neoforged.fml.ModLoadingContext;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;

/** What everybody chooses for their own eyes. */
public final class LookSettings {
    static final String KEY = "rotp_anubis.config.client.spiritLook";

    private static final ModConfigSpec.EnumValue<SpiritLook> SPIRIT_LOOK;
    private static final ModConfigSpec SPEC;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        SPIRIT_LOOK = builder.translation(KEY)
                .comment("How the sword, the spirit in it and their light look to you.",
                        "MANGA: violet cloth, gold and golden eyes, as the manga has it. ANIME: the sword and the darker jackal of the anime.")
                .defineEnum("spiritLook", SpiritLook.MANGA);
        SPEC = builder.build();
    }

    private LookSettings() {}

    /** While the mod is built. */
    static void register() {
        ModLoadingContext.get().getActiveContainer().registerConfig(ModConfig.Type.CLIENT, SPEC);
    }

    public static SpiritLook spirit() {
        return SPEC.isLoaded() ? SPIRIT_LOOK.get() : SpiritLook.MANGA;
    }
}
