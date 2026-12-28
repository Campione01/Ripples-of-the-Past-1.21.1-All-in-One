package rotp.addons.anubis;

import java.util.Locale;

import net.minecraft.network.chat.Component;

/**
 * Every line the server says to a holder: only what they cannot see for themself. One constant for each, so that the language files
 * can be compared with this list.
 */
public enum AnubisLine {
    // drawing, sheathing, holding
    ONE_AT_A_TIME,
    ONLY_STEEL,
    /** On a stand that would lose the spirit. */
    WILL_NOT_HANG,

    // strokes
    /** Their stamina, or without a Stand what they have eaten, is used up; also when their guard falls for that reason. */
    NO_STRENGTH,
    /** The stroke out of the scabbard is asked for again before the blade has come to rest: nothing shows them that in there. */
    STILL_TREMBLES,

    // moving into another sword
    DOES_NOT_OBEY,

    // the Stand's hand
    STAND_CANNOT_HOLD,
    STAND_HANDS_FULL,

    // the will
    /** The first pull of an ordinary hand at the hilt. */
    STUCK,
    /** They want to throw it away or turn to something else. */
    CLINGS,
    BODY_DISOBEYS;

    public String key() {
        return "message." + AnubisAddon.MOD_ID + "." + name().toLowerCase(Locale.ROOT);
    }

    public Component text(Object... with) {
        return Component.translatable(key(), with);
    }
}
