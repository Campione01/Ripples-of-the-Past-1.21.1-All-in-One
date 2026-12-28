package rotp.addons.twoh.overwrite.conversion;

import java.util.Locale;

import net.minecraft.network.chat.Component;

/**
 * What a change of form does not do by itself and he can ask for. A switch is off until he clicks it. {@link FormTable} says
 * which ones a change has. Both sides.
 */
public enum FormSwitch {
    /** Only the picture changes: a being goes on as itself, an item stays the item it is. */
    LOOKS_ONLY,
    /** A being walks about as the block, which by itself would stand there. */
    WALKS,
    /** A portal stands where it was made, which by itself walks with its bearer. */
    STILL;

    /** What a page calls it. */
    public Component label() {
        return Component.translatable("gui.rotp_twoh.form.switch." + name().toLowerCase(Locale.ROOT));
    }
}
