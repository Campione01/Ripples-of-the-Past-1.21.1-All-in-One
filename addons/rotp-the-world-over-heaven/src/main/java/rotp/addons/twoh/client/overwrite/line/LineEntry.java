package rotp.addons.twoh.client.overwrite.line;

import java.util.Objects;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;

/**
 * One thing a {@link LineControl.Picker} offers.
 *
 * @param lock   why it cannot be picked, empty where that needs no words; null when it can
 * @param picked whether the control is set to it now
 */
public record LineEntry(String id, Component name, LineIcon icon, @Nullable Component lock, boolean picked) {
    /** An empty place, where the entries stand as the things lie: there is nothing to pick. */
    public static final LineEntry GAP = new LineEntry("", Component.empty(), LineIcon.NONE, null, false);

    public LineEntry {
        Objects.requireNonNull(id);
        Objects.requireNonNull(name);
        Objects.requireNonNull(icon);
    }

    public boolean isGap() {
        return id.isEmpty();
    }
}
