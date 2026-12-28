package rotp.addons.anubis.taming;

import java.util.Locale;

import net.minecraft.network.chat.Component;
import rotp.addons.anubis.AnubisAddon;

/**
 * What the spirit says to whoever it gives in to, for them alone. One constant for each line, so that the language files can be
 * compared with this list.
 */
public enum TamingVoice {
    /** To a user of The World, as in the manga. */
    SWORN_TO_THE_WORLD,
    /** To everybody else it follows as soon as they draw it. */
    SUCH_STRENGTH,
    /** To the rival it meets for the first time; with the name of their Stand. */
    IT_CANNOT_BE,
    /** To the rival, when it gives in. */
    CANNOT_BEAT_YOU,
    /** They have won a round of their trial. */
    NOT_BAD,
    /** They have won the last one. */
    YOU_WIN;

    public String key() {
        return "voice." + AnubisAddon.MOD_ID + "." + name().toLowerCase(Locale.ROOT);
    }

    public Component text(Object... with) {
        return Component.translatable(key(), with);
    }
}
