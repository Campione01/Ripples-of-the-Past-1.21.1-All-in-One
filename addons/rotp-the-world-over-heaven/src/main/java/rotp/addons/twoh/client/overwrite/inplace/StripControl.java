package rotp.addons.twoh.client.overwrite.inplace;

import java.util.List;
import java.util.function.Supplier;

import rotp.addons.twoh.client.overwrite.line.LinePress;
import rotp.addons.twoh.client.overwrite.quick.QuickEntry;
import rotp.addons.twoh.client.overwrite.quick.QuickRow;
import rotp.addons.twoh.client.overwrite.quick.QuickSeat;

/**
 * What scrolling, the number keys, the right button and letting go do to the strip of quick writes. It is open for as long
 * as its key is held: letting go writes the chosen one if he has gone to one himself meanwhile. However long he only looked,
 * nothing is written, for what is chosen as it opens is what the key writes by itself. Nor is anything written by whatever
 * else ends it. It knows nothing of keys or events; what says whether it took something is true for as long as it is open.
 */
final class StripControl {
    /** One that has come in the place of the chosen one is written only after this: until then he still means the other. */
    static final int UNREAD_TICKS = 10;

    private final Supplier<QuickRow> rows;
    private boolean open;
    private String chosen = "";
    /** Where in the row the chosen one is. */
    private int place;
    /** He has gone to an entry since it opened. */
    private boolean moved;
    /** Ticks until letting go writes the one that has come in the place of his; 0 once he has gone to another. */
    private int unread;

    StripControl(Supplier<QuickRow> rows) {
        this.rows = rows;
    }

    private QuickRow row() {
        return rows.get();
    }

    boolean isOpen() {
        return open;
    }

    /** The id of the chosen entry; "" only while there is none at all. */
    String chosen() {
        return chosen;
    }

    /** Its key is held. Returns whether it opened: not when there is nothing in it, or when it is open already. */
    boolean open() {
        if (open) {
            return false;
        }
        row().tick();
        if (row().entries().isEmpty()) {
            row().rest();
            return false;
        }
        open = true;
        choose(row().start());
        moved = false;
        return true;
    }

    /** One notch: up is the one to the left, as on the hotbar, and the ends meet. */
    boolean scroll(boolean up) {
        List<QuickEntry> entries = row().entries();
        if (open && !entries.isEmpty()) {
            keepUp();
            choose(entries.get(Math.floorMod(place + (up ? -1 : 1), entries.size())).id());
            moved = true;
        }
        return open;
    }

    /** A number key: goes to the entry that has it. One without an entry is taken too, so that no hotbar slot changes. */
    boolean digit(int number) {
        if (open) {
            for (QuickSeat seat : row().seats()) {
                if (seat.number() == number && row().entry(seat.id()) != null) {
                    choose(seat.id());
                    moved = true;
                }
            }
        }
        return open;
    }

    /** Ends it, and letting go then does nothing. Returns whether it was open. */
    boolean close() {
        if (!open) {
            return false;
        }
        open = false;
        chosen = "";
        row().rest();
        return true;
    }

    /** Its key was let go: writes the one he has gone to, and closes. If he cannot have read which one that is, it writes nothing. */
    LinePress release() {
        if (!open) {
            return LinePress.refused(null);
        }
        keepUp();
        LinePress press = !moved || unread > 0 ? LinePress.refused(null) : row().cast(chosen);
        close();
        return press;
    }

    void tick() {
        if (open) {
            unread = Math.max(0, unread - 1);
            row().tick();
            keepUp();
        }
    }

    private void choose(String id) {
        chosen = id;
        unread = 0;
        keepUp();
    }

    /** When the chosen one has run out, the next one stands in its place and is the chosen one. Before every picture of it. */
    void keepUp() {
        if (!open) {
            return;
        }
        List<QuickEntry> entries = row().entries();
        int at = index(entries);
        if (at >= 0) {
            place = at;
        }
        else {
            place = Math.clamp(place, 0, Math.max(0, entries.size() - 1));
            chosen = entries.isEmpty() ? "" : entries.get(place).id();
            unread = UNREAD_TICKS;
        }
    }

    private int index(List<QuickEntry> entries) {
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).id().equals(chosen)) {
                return i;
            }
        }
        return -1;
    }
}
