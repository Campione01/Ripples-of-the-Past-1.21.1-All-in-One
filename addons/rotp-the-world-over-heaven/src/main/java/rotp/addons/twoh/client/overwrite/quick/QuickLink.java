package rotp.addons.twoh.client.overwrite.quick;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.line.LinePress;
import rotp.addons.twoh.client.overwrite.line.LineTarget;

import net.minecraft.core.BlockPos;

/**
 * The press of Reality Overwrite as the quick writes need it: an entry does what the key does, on the very thing the key
 * would meet. Client thread only.
 */
public interface QuickLink {
    /** What a press would meet now; null when nothing is in reach. Asked a few times a tick while a view is open. */
    @Nullable
    LineTarget aimed();

    /** The block he stands in; null while there is no world. Asked once a tick while a view is open. */
    @Nullable
    BlockPos standing();

    /** The slot he has chosen for the key, from 0; {@code TouchPress.NO_SLOT} for the rewriting on the spot. */
    int chosen();

    /** The press with no slot chosen: the words come up beside what he aims at, or fold when they stand there already. */
    LinePress touch();

    /** The press with this slot, counted from 0, whatever slot the key writes otherwise. */
    LinePress write(int slot);

    /**
     * Asks the server what each of his slots costs on what he aims at. Its answer goes to {@link QuickWrites#answered} with
     * the same number. Called as a view opens, and at most four times a second while it is open.
     */
    void ask(int number);
}
