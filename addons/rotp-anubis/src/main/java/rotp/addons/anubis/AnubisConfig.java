package rotp.addons.anubis;

import java.util.Locale;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.TranslatableEnum;

/** The server's settings. Every reader asks {@link #settings()} at the moment of use, so a change holds at once. */
public final class AnubisConfig {
    /** How far the spirit may go with a player it does not obey. Mobs are never spared. */
    public enum WillOverPlayers implements TranslatableEnum {
        /** It pulls at them, and for a few seconds at a time it takes them. */
        FULL,
        /** It pulls at them, no more. */
        PULL_ONLY,
        /** It only whispers. */
        OFF;

        public String key() {
            return AnubisAddon.MOD_ID + ".config.server.willOverPlayers." + name().toLowerCase(Locale.ROOT);
        }

        @Override
        public Component getTranslatedName() {
            return Component.translatable(key());
        }
    }

    /**
     * @param goesBackAfterHours real hours without anybody having it after which it can be found in the desert again; 0 for never
     * @param desertCreatureOneIn one in so many humanoid monsters of the desert carries it while it is still to be found; 0 for none
     */
    public record Settings(WillOverPlayers willOverPlayers, int goesBackAfterHours, int desertCreatureOneIn) {
        public static final Settings DEFAULTS = new Settings(WillOverPlayers.FULL, 24, 5000);
    }

    private static final int A_YEAR_IN_HOURS = 365 * 24;

    public static final ModConfigSpec SPEC;
    private static final ModConfigSpec.EnumValue<WillOverPlayers> WILL_OVER_PLAYERS;
    private static final ModConfigSpec.IntValue GOES_BACK_AFTER_HOURS;
    private static final ModConfigSpec.IntValue DESERT_CREATURE_ONE_IN;

    @Nullable
    private static volatile Settings override;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        WILL_OVER_PLAYERS = builder
                .translation("rotp_anubis.config.server.willOverPlayers")
                .comment("How far an untamed sword may go with the player who draws it.",
                        "FULL: it pulls at them and now and then takes them, for 6 seconds at most and then not for 12.",
                        "PULL_ONLY: it pulls at them but never takes them. OFF: it only whispers.")
                .defineEnum("willOverPlayers", Settings.DEFAULTS.willOverPlayers());
        GOES_BACK_AFTER_HOURS = builder
                .translation("rotp_anubis.config.server.goesBackAfterHours")
                .comment("Real hours without anybody having the sword after which Anubis can be found in the desert again.",
                        "The server must also have run for at least one of them. 0: never.")
                .defineInRange("goesBackAfterHours", Settings.DEFAULTS.goesBackAfterHours(), 0, A_YEAR_IN_HOURS);
        DESERT_CREATURE_ONE_IN = builder
                .translation("rotp_anubis.config.server.desertCreatureOneIn")
                .comment("With Stand-Bearing Creatures installed: one in so many humanoid monsters that spawn in a desert",
                        "carries Anubis, as long as nobody has found it. 0: none.")
                .defineInRange("desertCreatureOneIn", Settings.DEFAULTS.desertCreatureOneIn(), 0, Integer.MAX_VALUE);
        SPEC = builder.build();
    }

    private AnubisConfig() {}

    /** What holds now; the defaults as long as no world has loaded its settings. */
    public static Settings settings() {
        Settings forTest = override;
        if (forTest != null) {
            return forTest;
        }
        return SPEC.isLoaded() ? new Settings(WILL_OVER_PLAYERS.get(), GOES_BACK_AFTER_HOURS.get(), DESERT_CREATURE_ONE_IN.get())
                : Settings.DEFAULTS;
    }

    /** Game tests run under settings of their own; null goes back to the file. */
    public static void overrideForTest(@Nullable Settings settings) {
        override = settings;
    }
}
