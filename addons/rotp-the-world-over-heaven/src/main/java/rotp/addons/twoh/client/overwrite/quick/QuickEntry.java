package rotp.addons.twoh.client.overwrite.quick;

import java.util.Objects;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * One thing he can write without opening anything. Immutable: its source makes a new one when something about it changes.
 *
 * @param id   its {@link QuickSeat}. What takes the place of another keeps its id: a newer hit is still "hit"
 * @param says what it makes true, in one sentence as short as the name of an item ("That arrow never hit you"); of whom,
 *             when that is clear, but no caption, no figures and no time left
 * @param icon its picture, a texture of 16 x 16 ({@code SelectionWheelRing.Entry.guiSprite} for a sprite of the GUI atlas)
 * @param left how much of its time is left, from 1 down to 0; {@link #LASTS} for what does not run out
 * @param lock why it cannot be written at all now; null when it can
 */
public record QuickEntry(String id, Component says, ResourceLocation icon, float left, @Nullable Component lock) {
    public static final float LASTS = -1;

    public QuickEntry {
        Objects.requireNonNull(id);
        Objects.requireNonNull(says);
        Objects.requireNonNull(icon);
    }

    public boolean runsOut() {
        return left >= 0;
    }
}
