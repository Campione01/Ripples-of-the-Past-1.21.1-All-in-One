package rotp.addons.anubis;

import java.util.Locale;

import net.minecraft.network.chat.Component;

/**
 * Every short line in the sword's own voice, for its holder alone. One constant for each, so that the language files can be
 * compared with this list.
 */
public enum AnubisVoice {
    /** They have drawn it for the first time. */
    MASTER_OF_THE_SWORD,
    /** It begins to pull at them. */
    THAT_ONE,
    /** It is about to take them. */
    LET_ME,
    /** They have torn themself free. */
    STUBBORN_BODY,
    /** It lets go of them by itself. */
    NEXT_TIME,
    /** Somebody has fallen by the blade. */
    ANOTHER_ONE,
    /** An attack it has learnt comes back for the first time; at most once for each draw. */
    SEEN_BEFORE,
    /** Whoever has caught its blade before tries to do so again. */
    ONLY_ONCE,
    /** It has gone under water. */
    WATER;

    public String key() {
        return "voice." + AnubisAddon.MOD_ID + "." + name().toLowerCase(Locale.ROOT);
    }

    public Component text() {
        return Component.translatable(key());
    }
}
