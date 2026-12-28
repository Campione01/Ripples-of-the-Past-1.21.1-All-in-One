package rotp.addons.twoh.client.overwrite.page;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import rotp.addons.twoh.client.overwrite.OwModel.MarkRow;

/**
 * The rows ticked on the Marks list, for its batch actions (owner, 2026-11-26; the design lane lists which actions
 * batch): tick one, tick all, invert. Rows are the server's row numbers, so a new snapshot keeps only those still
 * listed. A batch that clears marks passes over favourites.
 */
public final class MarkSelection {
    private final Set<Integer> ticked = new LinkedHashSet<>();

    public boolean isTicked(int row) {
        return ticked.contains(row);
    }

    public boolean isEmpty() {
        return ticked.isEmpty();
    }

    public int size() {
        return ticked.size();
    }

    public void toggle(int row) {
        if (!ticked.remove(row)) {
            ticked.add(row);
        }
    }

    /** "Select all" leaves favourites out (frontend brief 17.4); a favourite is ticked only by hand. */
    public void tickAll(List<MarkRow> rows) {
        for (MarkRow r : rows) {
            if (!r.favourite()) {
                ticked.add(r.row());
            }
        }
    }

    /** "Invert" flips the other rows; a favourite keeps whatever the player gave it by hand. */
    public void invert(List<MarkRow> rows) {
        for (MarkRow r : rows) {
            if (!r.favourite()) {
                toggle(r.row());
            }
        }
    }

    public void untick(int row) {
        ticked.remove(row);
    }

    public void clear() {
        ticked.clear();
    }

    /** After a new snapshot: rows no longer listed drop out, and those that have no box to untick them. */
    public void keepListed(List<MarkRow> rows) {
        Set<Integer> listed = new LinkedHashSet<>();
        for (MarkRow r : rows) {
            if (!r.erased() && !r.isTrace()) listed.add(r.row());
        }
        ticked.retainAll(listed);
    }

    /** The ticked rows in list order; {@code skipFavourites} for a batch that clears marks. */
    public List<MarkRow> targets(List<MarkRow> rows, boolean skipFavourites) {
        List<MarkRow> out = new ArrayList<>();
        for (MarkRow r : rows) {
            if (!r.erased() && !r.isTrace() && ticked.contains(r.row()) && !(skipFavourites && r.favourite())) {
                out.add(r);
            }
        }
        return out;
    }
}
