package rotp.addons.twoh.client.overwrite.quick;

import java.util.List;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.line.LineOffer;
import rotp.addons.twoh.client.overwrite.line.LinePress;

import net.minecraft.network.chat.Component;

/**
 * Something that has entries for the {@link QuickRow}: the hit just taken, the editor beside the target, his slots, the
 * projectiles he holds still. It knows every rule about its own: when they are there, what they cost, whether they can be
 * written, and what is sent. Client thread only; no method throws for an id that is gone.
 */
public interface QuickSource {
    /** The seats of all entries it can ever have, in their order; the same ones for as long as the game runs. */
    List<QuickSeat> seats();

    /** The entries that are there now, in the same order; the same list object until something about one of them changes. */
    List<QuickEntry> entries();

    /** The entry that stands for what the key of Reality Overwrite writes now; null when that is none of these. */
    @Nullable
    default String start() {
        return null;
    }

    /**
     * Whom or what this one would be written on now, by name: what is under the crosshair, he himself, the place he stands
     * in. Null when that is nothing, or when the sentence says it already.
     */
    @Nullable
    Component target(String id);

    /** What it costs there, or why it cannot be written, as far as it is known here; a view may ask for all in every frame. */
    LineOffer offer(String id);

    /** Writes it on what is under the crosshair now. It says what the press did; a source never does nothing in silence. */
    LinePress cast(String id);

    /**
     * Makes it what the key of Reality Overwrite writes from now on, for a view that chooses and does not write, as the skill
     * wheel does with every skill. What the key cannot hold is written at once.
     */
    default LinePress pick(String id) {
        return cast(id);
    }

    /** Once a tick while a view shows the row, first as it opens: the time to have the prices told for a new target. */
    default void tick() {}

    /** No view shows the row any more: what was told for the target of that moment is forgotten. */
    default void rest() {}
}
