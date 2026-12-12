package rotp.addons.twoh.client.hud;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

/**
 * When the readout of other users' time powers he shrugs off speaks (P-17): only for an entry that was not in the last
 * snapshot, as one action-bar line for 1.5 s whose last half second fades. Pure, for the client smoke tests.
 */
final class TimeImmunityNotice {
    static final long SHOW_MS = 1500;
    static final long FADE_MS = 500;

    /** One entry: its glyph, its words' key, the shared rate (acceleration only, else null) and the owner's name. */
    record Line(String glyph, String key, @Nullable String rate, String owner) {
        /** The same power of the same user; a changed rate is not a new one. */
        boolean sameAs(Line other) {
            return key.equals(other.key) && owner.equals(other.owner);
        }
    }

    private TimeImmunityNotice() {}

    /** The entries of {@code now} that {@code before} did not have, in their order. */
    static List<Line> fresh(List<Line> before, List<Line> now) {
        List<Line> out = new ArrayList<>();
        for (Line line : now) {
            boolean known = false;
            for (Line old : before) {
                if (old.sameAs(line)) {
                    known = true;
                    break;
                }
            }
            if (!known) {
                out.add(line);
            }
        }
        return out;
    }

    /** The line's opacity {@code age} ms after it started: full, then fading, then gone (0). */
    static int alpha(long age) {
        if (age < 0 || age >= SHOW_MS) {
            return 0;
        }
        if (age < SHOW_MS - FADE_MS) {
            return 0xFF;
        }
        return Math.max(4, (int) (0xFF * (SHOW_MS - age) / FADE_MS));
    }
}
