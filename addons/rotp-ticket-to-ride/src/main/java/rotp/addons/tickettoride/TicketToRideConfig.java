package rotp.addons.tickettoride;

import net.neoforged.neoforge.common.ModConfigSpec;

// COMMON like D4C's: both sides read it, so the client hides the same abilities the server refuses
public final class TicketToRideConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue LOVE_TRAIN_MANGA_MODE;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.comment("Love Train with D4C (rotp_d4c).").push("loveTrain");
        LOVE_TRAIN_MANGA_MODE = builder
                .comment("On, with D4C loaded and D4C's own manga mode on: Love Train works as in Steel Ball Run. It is "
                        + "D4C's, made by the Saint's Corpse inside an unconscious Ticket to Ride user (chapters 78-81), "
                        + "so Ticket to Ride's own Love Train, its sharing and its removal are hidden, and a vessel "
                        + "cannot leave. Off, or without D4C: Ticket to Ride keeps its own Love Train.")
                .define("mangaMode", true);
        builder.pop();
        SPEC = builder.build();
    }

    private TicketToRideConfig() {}

    /** As configured; true where no config is loaded (a contract run, a client in a menu). */
    public static boolean loveTrainMangaMode() {
        return !SPEC.isLoaded() || LOVE_TRAIN_MANGA_MODE.get();
    }
}
