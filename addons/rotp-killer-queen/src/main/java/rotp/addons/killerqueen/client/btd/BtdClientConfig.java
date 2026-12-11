package rotp.addons.killerqueen.client.btd;

import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;

/** Client settings for how Bites the Dust looks on this client (DESIGN-btd.md 4.5). */
public final class BtdClientConfig {
    public enum Cinematic {
        /** The whole sequence of the one who remembers. */
        FULL,
        /** The same, pressed into two seconds. */
        SHORT,
        /** A ten-tick white cut. */
        OFF
    }

    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.EnumValue<Cinematic> CINEMATIC;
    public static final ModConfigSpec.BooleanValue PREVIEW_COMMAND;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.comment("How Bites the Dust looks on this client.")
                .push("bitesTheDustLook");
        CINEMATIC = builder
                .comment("The rewind sequence of the one who remembers: "
                        + "FULL, SHORT (two seconds) or OFF (a white cut).")
                .defineEnum("cinematic", Cinematic.FULL);
        PREVIEW_COMMAND = builder
                .comment("Allow the client command /rotp_zkq_btd preview, "
                        + "which plays the looks on this client only.")
                .define("previewCommand", false);
        builder.pop();
        SPEC = builder.build();
    }

    private BtdClientConfig() {}

    /** Called once from the mod's constructor on the client. */
    public static void register(ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, SPEC);
    }

    public static Cinematic cinematic() {
        return SPEC.isLoaded() ? CINEMATIC.get() : Cinematic.FULL;
    }

    public static boolean previewCommand() {
        return SPEC.isLoaded() && PREVIEW_COMMAND.get();
    }
}
