package rotp.addons.twoh.client.diary;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

/**
 * DIO's ten notes on each path (diary brief 3, VOICE-CONTRACT 3): which are the reader's own, which of them a page
 * plays by itself, and the mark each own note carries from what the client knows. Pure: the screen gathers the
 * {@link Facts} and draws the {@link Mark}.
 */
final class DiaryNotes {
    static final int NOTES = 10;
    static final int RESOLVE_NEEDED = 4;
    static final int SINGULARITY_Y = 125;
    static final int SINGULARITY_RANGE = 5;
    /** The phrases with words of their own (ADDENDUM-56 1.1); a longer server list numbers the rest. */
    static final int PHRASES = 14;

    /** The Whitesnake line's three Stands, in the order the path goes. */
    enum Stage { WHITESNAKE, CMOON, MADE_IN_HEAVEN, UNKNOWN }

    /** How an own note's mark line looks; OTHER is a note of the other path, PLAIN an own note without a mark. */
    enum Kind { OTHER, PLAIN, CHECK, SOULS, PLACE, MOON, FRIEND, PHRASES }

    /**
     * One note's mark: for CHECK the key and whether it is met; SOULS have / total; PLACE here (met), blocks left
     * ({@code a}) or another dimension ({@code a} = -1); MOON tonight (met), nights left ({@code a}), whether it is
     * night now ({@code b} = 1) and the sky open ({@code c} = 1). PLAIN may carry a line ({@code key}) or none.
     * FRIEND: met with the friend's {@code name}; PHRASES: done ({@code a}) of all ({@code b}).
     */
    record Mark(Kind kind, boolean met, @Nullable String key, long a, long b, long c, @Nullable String name) {
        Mark(Kind kind, boolean met, @Nullable String key, long a, long b, long c) {
            this(kind, met, key, a, b, c, null);
        }

        static Mark other() {
            return new Mark(Kind.OTHER, false, null, 0, 0, 0);
        }

        static Mark plain(@Nullable String key) {
            return new Mark(Kind.PLAIN, false, key, 0, 0, 0);
        }

        static Mark check(boolean met, String key) {
            return new Mark(Kind.CHECK, met, key, 0, 0, 0);
        }
    }

    /**
     * What the page knows about its reader. Over Heaven: the diary's souls and the ascension's conditions. Whitesnake:
     * his stage, the first bone in his inventory, and whether Way to Heaven is on this server at all. ADDENDUM-56: the
     * trusted friend's name (null: none near) and the phrases done of all.
     */
    record Facts(DiaryPath path, Stage stage, boolean wayToHeaven, int total, int diarySouls, boolean diaryComplete,
            boolean hasBone, int boneSouls, boolean needsPlace, boolean atPlace, long blocksLeft, boolean otherDimension,
            boolean needsMoon, boolean newMoonNight, int nightsLeft, boolean night, boolean skyOpen, boolean canAscend,
            boolean ascended, @Nullable String friendName, int phrasesDone, int phrasesTotal) {}

    private DiaryNotes() {}

    /** Blocks still to walk to enter the place (the server's radius), 0 inside it, -1 in another dimension. */
    static long blocksLeft(double distance, int radius) {
        if (Double.isInfinite(distance) || Double.isNaN(distance)) {
            return -1;
        }
        return Math.max(0, (long) Math.ceil(distance - radius));
    }

    /**
     * The reader's own notes: Over Heaven all ten since ADDENDUM-56 (the friend and the fourteen phrases are its
     * conditions too), Whitesnake all but 1.
     */
    static boolean own(DiaryPath path, int note) {
        return switch (path) {
            case OVER_HEAVEN -> note >= 1 && note <= NOTES;
            case WHITESNAKE -> note != 1;
            case NONE -> false;
        };
    }

    /** The notes a page shown for the first time plays by itself, in order: only the reader's own. */
    static List<Integer> autoPlay(DiaryPath path, int first, int last) {
        List<Integer> out = new ArrayList<>();
        for (int n = first; n <= last; n++) {
            if (own(path, n)) {
                out.add(n);
            }
        }
        return out;
    }

    static Mark mark(int note, Facts f) {
        if (!own(f.path(), note)) {
            return Mark.other();
        }
        return f.path() == DiaryPath.OVER_HEAVEN ? overHeaven(note, f) : whitesnake(note, f);
    }

    private static Mark overHeaven(int note, Facts f) {
        return switch (note) {
            case 1 -> Mark.check(true, "gui.rotp_twoh.diary.mark_stand");
            case 2 -> new Mark(Kind.FRIEND, f.friendName() != null, null, 0, 0, 0, f.friendName());
            case 3 -> new Mark(Kind.SOULS, f.diaryComplete(), null, f.diarySouls(), f.total(), 0);
            case 4 -> new Mark(Kind.PHRASES, f.phrasesTotal() > 0 && f.phrasesDone() >= f.phrasesTotal(), null,
                    f.phrasesDone(), f.phrasesTotal(), 0);
            // courage is shown at the rite itself: The World is recalled while the phrases are read (ADDENDUM-56)
            case 5, 6 -> f.ascended() ? Mark.check(true, "gui.rotp_twoh.diary.mark_courage")
                    : Mark.check(false, "gui.rotp_twoh.diary.mark_courage_rite");
            case 7, 8 -> !f.needsPlace() ? Mark.plain(null)
                    : new Mark(Kind.PLACE, f.atPlace(), null, f.otherDimension() ? -1 : f.blocksLeft(), 0, 0);
            case 9 -> !f.needsMoon() ? Mark.plain(null)
                    : new Mark(Kind.MOON, f.newMoonNight(), null, f.nightsLeft(), f.night() ? 1 : 0, f.skyOpen() ? 1 : 0);
            case 10 -> f.ascended() ? Mark.check(true, "gui.rotp_twoh.diary.mark_ascended")
                    : Mark.check(f.canAscend(), f.canAscend() ? "gui.rotp_twoh.diary.mark_ready"
                            : "gui.rotp_twoh.diary.mark_not_ready");
            default -> Mark.plain(null);
        };
    }

    private static Mark whitesnake(int note, Facts f) {
        if (!f.wayToHeaven()) {
            return Mark.plain(null);
        }
        boolean cmoonOrLater = f.stage() == Stage.CMOON || f.stage() == Stage.MADE_IN_HEAVEN;
        boolean heaven = f.stage() == Stage.MADE_IN_HEAVEN;
        return switch (note) {
            // he is the friend
            case 2 -> Mark.check(true, "gui.rotp_twoh.diary.mark_friend");
            case 3 -> f.hasBone() ? new Mark(Kind.SOULS, f.boneSouls() >= f.total(), null, f.boneSouls(), f.total(), 0)
                    : Mark.check(false, "gui.rotp_twoh.diary.mark_no_bone");
            case 4 -> Mark.check(cmoonOrLater, cmoonOrLater ? "gui.rotp_twoh.diary.mark_words"
                    : "gui.rotp_twoh.diary.mark_words_not");
            // courage rides along with the fourteen phrases (owner)
            case 5, 6 -> cmoonOrLater ? Mark.check(true, "gui.rotp_twoh.diary.mark_courage")
                    : Mark.check(false, "gui.rotp_twoh.diary.mark_courage_cmoon");
            case 7, 8 -> Mark.check(heaven, "gui.rotp_twoh.diary.mark_singularity");
            case 9 -> Mark.plain("gui.rotp_twoh.diary.mark_no_moon");
            case 10 -> Mark.check(heaven, heaven ? "gui.rotp_twoh.diary.mark_heaven"
                    : "gui.rotp_twoh.diary.mark_heaven_not");
            default -> Mark.plain(null);
        };
    }
}
