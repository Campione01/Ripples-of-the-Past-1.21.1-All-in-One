package rotp.addons.madeinheaven;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class MadeInHeavenClientConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue
            ENABLE_NEW_TIME_SYSTEM_ICONS;
    public static final ModConfigSpec.BooleanValue SKIP_UNIVERSE_CINEMATIC;
    public static final ModConfigSpec.BooleanValue UNIVERSE_CINEMATIC_PLATES;
    public static final ModConfigSpec.BooleanValue FLIGHT_CHUNK_SKIP;

    static {
        ModConfigSpec.Builder builder =
                new ModConfigSpec.Builder();
        builder.push("Client config");
        ENABLE_NEW_TIME_SYSTEM_ICONS = builder
                .translation(
                        "rotp_mih.config.client.enableNewTSIcons")
                .comment(
                        "Use the donor's new clock icons for "
                                + "time acceleration and clear.")
                .define("enableNewTSIcons", true);
        SKIP_UNIVERSE_CINEMATIC = builder
                .translation("rotp_mih.config.client.skipUniverseCinematic")
                .comment("Do not show the universe's end and birth; the server's reset runs the same either way.")
                .define("skipUniverseCinematic", false);
        UNIVERSE_CINEMATIC_PLATES = builder
                .translation("rotp_mih.config.client.universeCinematicPlates")
                .comment("Break the ground into plates that fall into the black hole and form the new world. "
                        + "Off: only the sky, the light and the void, which costs far less.")
                .define("universeCinematicPlates", true);
        FLIGHT_CHUNK_SKIP = builder
                .translation("rotp_mih.config.client.flightChunkSkip")
                .comment("Skip loading chunks along high-speed Made in Heaven flights above the build limit.")
                .define("flightChunkSkip", false);
        builder.pop();
        SPEC = builder.build();
    }

    private MadeInHeavenClientConfig() {}
}
