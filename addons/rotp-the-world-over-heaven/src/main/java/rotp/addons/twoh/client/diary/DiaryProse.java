package rotp.addons.twoh.client.diary;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.diary.DiaryNotes.Stage;
import rotp.addons.twoh.client.diary.ProseLayout.Run;

/**
 * The diary's eight pages as plain records (owner, 2026-12-03, diary v5): one record a paragraph, a label and its value
 * ("Souls: 12."), what the reader has done in dark ink, what he has not in faint ink; the manga's notes as they are.
 * Over Heaven: 1 the way, 2 the sinners, 3 and 4 the phrases, each with how it is had while not done, 5 the souls
 * needed and the one fact the second page lacks, 6 the owner, 7 and 8 the ten notes. Whitesnake: 1 the path, 2 the
 * bone's sinners, 3 the three steps, 4 the words, then 5 to 8 as above. A record that has a voice line carries its note.
 * Pure: the {@link Reading} holds every fact already in words, and {@link Lang} turns a key into text.
 */
final class DiaryProse {
    static final String V4 = "gui.rotp_twoh.diary.v4.";
    static final int PAGES = 8;

    /** The text of a language key; the screen's is the game's, the checks' a lang file. */
    interface Lang {
        String t(String key, Object... args);

        boolean has(String key);
    }

    /** A kind of sinner: its words from the core's keys, its souls had and needed. */
    record Kind(String id, String name, String crime, String where, int have, int need) {}

    /** One of the phrases: its number, its words, its advancement's name, done or not, and how it is had (or null). */
    record Phrase(int number, String words, String title, boolean done, @Nullable String how) {}

    /**
     * What the pages say of their reader, in words. Over Heaven from the server's snapshot (the World at his side, the
     * friend, the phrases, the courage) and from the diary (its souls, its star, its owner) and the shared place code;
     * Whitesnake from Way to Heaven's own state (his Stand, the first bone he carries, his resolve, his height).
     * {@code noteMet} is indexed 1 to 10. {@code stands} names the Whitesnake line's three Stands in order;
     * {@code dimension} is the place's world, null for the Overworld.
     */
    record Reading(DiaryPath path, boolean ascended, boolean world, @Nullable String friend, int friendRange, int souls,
            int total, boolean soulsComplete, List<Phrase> phrases, boolean courage, boolean needsPlace, int placeX,
            int placeZ, @Nullable String dimension, boolean atPlace, long blocksLeft, boolean needsMoon,
            boolean newMoonNight, int nightsLeft, boolean night, boolean skyOpen, boolean star, List<Kind> kinds,
            int wildcard, @Nullable String owner, boolean wayToHeaven, Stage stage, boolean hasBone, int resolve,
            int resolveNeeded, long height, int singularityY, List<String> stands, String phrasesAbility,
            String singularityAbility, boolean[] noteMet) {
        boolean noteMet(int n) {
            return n >= 1 && n < noteMet.length && noteMet[n];
        }

        int phrasesDone() {
            return (int) phrases.stream().filter(Phrase::done).count();
        }
    }

    private DiaryProse() {}

    /** An advancement's hint: the server's own words win; the diary's older line stands in when it sends none. */
    @Nullable
    static String how(@Nullable String serverHint, @Nullable String diaryWords) {
        return serverHint != null && !serverHint.isBlank() ? serverHint : diaryWords;
    }

    /** Page {@code page} (1 to 8) of the reader's path, as paragraphs of runs. */
    static List<List<Run>> page(int page, Reading r, Lang l) {
        boolean ws = r.path() == DiaryPath.WHITESNAKE;
        return switch (page) {
            case 1 -> ws ? wsWay(r, l) : ohWay(r, l);
            case 2 -> kinds(r, l, ws);
            case 3 -> ws ? wsSteps(r, l) : phrases(r, l, true);
            case 4 -> ws ? wsWords(r, l) : phrases(r, l, false);
            case 5 -> lore(r, l);
            case 6 -> owner(r, l, ws);
            case 7 -> notes(r, l, 1);
            case 8 -> notes(r, l, 6);
            default -> List.of();
        };
    }

    /** A sentence in its ink, its words tidied. */
    private static Run ink(String text, boolean met, int note) {
        return Run.text(tidy(text), met, note);
    }

    /**
     * The text without a blank beside a Chinese character (owner, 2026-11-27: no space in a Chinese paragraph): the
     * core's words put one around their numbers. A blank between two letters of an alphabet stays.
     */
    static String tidy(String text) {
        StringBuilder b = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == ' ' && (i > 0 && cjk(text.charAt(i - 1)) || i + 1 < text.length() && cjk(text.charAt(i + 1)))) {
                continue;
            }
            b.append(c);
        }
        return b.toString();
    }

    private static boolean cjk(char c) {
        return c >= 0x2E80;
    }

    private static List<Run> para(Run... runs) {
        return new ArrayList<>(List.of(runs));
    }

    private static String k(String key) {
        return V4 + key;
    }

    // ---------------------------------------------------------------------------------------------- Over Heaven
    private static List<List<Run>> ohWay(Reading r, Lang l) {
        List<List<Run>> out = new ArrayList<>();
        if (r.ascended()) {
            out.add(para(ink(l.t(k("oh.way")), true, 0)));
            out.add(para(ink(l.t(k("oh.ascended")), true, 10)));
            return out;
        }
        out.add(para(ink(l.t(k("oh.way")), true, 0)));
        out.add(para(ink(l.t(k(r.world() ? "oh.stand.met" : "oh.stand.not")), r.world(), 1)));
        boolean friend = r.friend() != null;
        out.add(para(ink(l.t(k("oh.friend.lead")), friend, 2), ink(friend ? l.t(k("oh.friend.met"), r.friend())
                : l.t(k("oh.friend.not"), r.friendRange()), friend, 2)));

        boolean souls = r.soulsComplete();
        int done = r.phrasesDone();
        int all = r.phrases().size();
        boolean phrases = all > 0 && done >= all;
        out.add(para(ink(l.t(k("oh.souls.lead"), r.total()), souls, 3), Run.tally(r.souls(), souls, 3),
                ink(souls ? l.t(k("oh.souls.met")) : l.t(k("oh.souls.not"), r.souls()), souls, 3)));
        out.add(para(ink(phrases ? l.t(k("oh.phrases.met"), all) : l.t(k("oh.phrases.not"), all, done), phrases, 4)));
        out.add(para(ink(l.t(k("oh.courage")), r.courage(), 5)));

        if (r.needsPlace()) {
            String lead = r.dimension() == null ? l.t(k("oh.place.lead"), r.placeX(), r.placeZ())
                    : l.t(k("oh.place.lead_dim"), r.placeX(), r.placeZ(), r.dimension());
            String where = r.atPlace() ? l.t(k("oh.place.here"))
                    : r.blocksLeft() < 0 ? l.t(k("oh.place.go")) : l.t(k("oh.place.left"), r.blocksLeft());
            out.add(para(ink(lead + where, r.atPlace(), 7)));
        }
        if (r.needsMoon()) {
            String lead = l.t(k(r.needsPlace() ? "oh.moon.lead" : "oh.moon.lead_first"));
            out.add(para(ink(lead + moon(r, l), r.newMoonNight(), 9)));
        }
        out.add(para(ink(l.t(k(r.star() ? "oh.star.met" : "oh.star.not")), r.star(), 0)));
        return out;
    }

    /** When the new moon comes: tonight, tonight once dark, tonight under the open sky, or in so many nights. */
    static String moon(Reading r, Lang l) {
        if (r.newMoonNight()) {
            return l.t(k("oh.moon.now"));
        }
        if (r.nightsLeft() > 0) {
            return l.t(k("oh.moon.nights"), r.nightsLeft());
        }
        return l.t(k(r.night() ? "oh.moon.sky" : "oh.moon.dusk"));
    }

    private static List<List<Run>> kinds(Reading r, Lang l, boolean ws) {
        List<List<Run>> out = new ArrayList<>();
        if (ws && !r.wayToHeaven()) {
            // without Way to Heaven the page says nothing of it (P-15): no word about what a server has installed
            return out;
        }
        if (ws && !r.hasBone()) {
            out.add(para(ink(l.t(k("ws.kinds.no_bone")), false, 3)));
            out.add(para(ink(l.t(k("ws.kinds.get_bone")), false, 0)));
            return out;
        }
        out.add(para(ink(ws ? l.t(k("ws.kinds.lead"), r.stands().get(0)) : l.t(k("kinds.lead")), true, 0)));
        for (Kind kind : r.kinds()) {
            boolean met = kind.have() >= kind.need();
            out.add(para(ink(l.t(k("kinds.row"), kind.name(), kind.crime(), kind.need()), met, 0),
                    Run.tally(Math.min(kind.have(), kind.need()), met, 0),
                    ink(l.t(k("kinds.row_end"), kind.where()), met, 0)));
        }
        if (r.wildcard() > 0) {
            out.add(para(ink(l.t(k("kinds.wild_have"), r.wildcard()), true, 0)));
        }
        return out;
    }

    /**
     * The phrases over pages 3 and 4 (P-15), the first half on 3 after the lead: one line each, its number, its words
     * and a mark once done; under a phrase not yet done, how it is had. No page of hints apart.
     */
    private static List<List<Run>> phrases(Reading r, Lang l, boolean first) {
        List<List<Run>> out = new ArrayList<>();
        List<Phrase> all = r.phrases();
        int split = (all.size() + 1) / 2;
        if (first) {
            out.add(para(ink(l.t(k("phrases.lead"), all.size()), true, 0)));
        }
        for (Phrase ph : first ? all.subList(0, split) : all.subList(split, all.size())) {
            String line = l.t(k("phrases.line"), ph.number(), ph.words());
            out.add(para(ink(ph.done() ? line + l.t(k("phrases.done")) : line, ph.done(), 0)));
            if (!ph.done() && ph.how() != null && !ph.how().isEmpty()) {
                out.add(para(ink(ph.how(), false, 0)));
            }
        }
        return out;
    }

    /** True when a text already ends a sentence: its last mark is a stop, a question, an exclamation or an ellipsis. */
    static boolean endsSentence(String text) {
        String t = text.strip();
        if (t.isEmpty()) {
            return false;
        }
        int cp = t.codePointBefore(t.length());
        return "。！？…!?.".indexOf(cp) >= 0;
    }

    private static List<List<Run>> lore(Reading r, Lang l) {
        List<List<Run>> out = new ArrayList<>();
        out.add(para(ink(l.t(k("lore"), r.total()), true, 0)));
        for (Kind kind : r.kinds()) {
            String key = k("tip." + kind.id());
            if (l.has(key)) {
                out.add(para(ink(l.t(key), true, 0)));
            }
        }
        return out;
    }

    private static List<List<Run>> owner(Reading r, Lang l, boolean ws) {
        List<List<Run>> out = new ArrayList<>();
        out.add(para(ink(r.owner() != null ? l.t(k("owner"), r.owner()) : l.t(k("owner.none")), true, 0)));
        if (ws) {
            out.add(para(ink(l.t(k("rule.ws"), r.stands().get(0)), true, 0)));
        }
        return out;
    }

    /**
     * Five of DIO's ten notes, as they are: each note its own record to play, except that a note ending mid-sentence
     * (8: the place) keeps the next (9: the new moon) in its paragraph.
     */
    private static List<List<Run>> notes(Reading r, Lang l, int first) {
        List<List<Run>> out = new ArrayList<>();
        List<Run> p = new ArrayList<>();
        for (int n = first; n < first + 5; n++) {
            String text = l.t("gui.rotp_twoh.diary.note." + n);
            boolean open = !endsSentence(text) && !text.isEmpty();
            if (open && !ProseLayout.closing(text.codePointBefore(text.length()))) {
                text = text + l.t(k("note_continue"));
            }
            p.add(ink(text, r.noteMet(n), n));
            if (!open) {
                out.add(p);
                p = new ArrayList<>();
            }
        }
        if (!p.isEmpty()) {
            out.add(p);
        }
        return out;
    }

    // ---------------------------------------------------------------------------------------------- Whitesnake
    private static List<List<Run>> wsWay(Reading r, Lang l) {
        List<List<Run>> out = new ArrayList<>();
        List<String> s = r.stands();
        if (!r.wayToHeaven()) {
            return out;
        }
        out.add(para(ink(l.t(k("ws.way"), s.get(0), s.get(1), s.get(2)), true, 2)));
        if (r.stage() == Stage.UNKNOWN) {
            out.add(para(ink(l.t(k("ws.unknown")), false, 0)));
            return out;
        }
        out.add(para(ink(l.t(k("ws.now"), s.get(r.stage().ordinal())), true, 0)));
        if (r.stage() == Stage.MADE_IN_HEAVEN) {
            out.add(para(ink(l.t(k("ws.heaven")), true, 10)));
            return out;
        }
        boolean cmoon = r.stage() == Stage.CMOON;
        boolean full = r.hasBone() && r.souls() >= r.total();
        List<Run> souls = new ArrayList<>();
        // at C-Moon the bone's work is done: the souls and the first rite are behind him
        boolean soulsMet = cmoon || full;
        souls.add(ink(l.t(k("ws.souls.lead"), r.total()), soulsMet, 3));
        if (r.hasBone() && !cmoon) {
            souls.add(Run.tally(Math.min(r.souls(), r.total()), soulsMet, 3));
        }
        souls.add(ink(cmoon || full ? l.t(k("ws.souls.met")) : r.hasBone() ? l.t(k("ws.souls.not"), r.souls())
                : l.t(k("ws.souls.no_bone")), soulsMet, 3));
        out.add(souls);
        boolean resolve = r.resolve() >= r.resolveNeeded();
        out.add(para(ink(resolve ? l.t(k("ws.resolve.met"), r.resolveNeeded())
                : l.t(k("ws.resolve.not"), r.resolveNeeded(), r.resolve()), resolve, 0)));
        out.add(para(ink(l.t(k("ws.rite"), r.phrasesAbility(), s.get(0), s.get(1)), cmoon, 4)));
        out.add(para(ink(l.t(k("ws.singularity"), r.singularityY(), r.singularityAbility(), s.get(1), s.get(2)),
                false, 7)));
        if (cmoon) {
            boolean there = Math.abs(r.height() - r.singularityY()) <= DiaryNotes.SINGULARITY_RANGE;
            out.add(para(ink(l.t(k("ws.height"), r.height()), there, 0)));
        }
        return out;
    }

    private static List<List<Run>> wsSteps(Reading r, Lang l) {
        List<String> s = r.stands();
        boolean cmoonOrLater = r.stage() == Stage.CMOON || r.stage() == Stage.MADE_IN_HEAVEN;
        boolean heaven = r.stage() == Stage.MADE_IN_HEAVEN;
        List<List<Run>> out = new ArrayList<>();
        out.add(para(ink(l.t(k("ws.step1"), s.get(0), r.total()), cmoonOrLater || r.hasBone()
                && r.souls() >= r.total(), 3)));
        out.add(para(ink(l.t(k("ws.step2"), r.resolveNeeded(), r.phrasesAbility(), s.get(0), s.get(1)), cmoonOrLater,
                4)));
        out.add(para(ink(l.t(k("ws.step3"), s.get(1), r.resolveNeeded(), r.singularityAbility(), r.singularityY(),
                s.get(2)), heaven, 7)));
        return out;
    }

    private static List<List<Run>> wsWords(Reading r, Lang l) {
        StringBuilder words = new StringBuilder();
        String join = l.t(k("ws.words_join"));
        for (int n = 1; n <= DiaryNotes.PHRASES; n++) {
            if (n > 1) {
                words.append(join);
            }
            words.append(l.t("gui.rotp_twoh.diary.phrase." + n));
        }
        List<List<Run>> out = new ArrayList<>();
        out.add(para(ink(l.t(k("ws.words"), r.phrasesAbility(), words), r.stage() == Stage.CMOON
                || r.stage() == Stage.MADE_IN_HEAVEN, 4)));
        return out;
    }

    /** A note met in the reader's terms: plain notes (nothing to do) dark, the other path's faint, the rest as marked. */
    static boolean noteMet(DiaryNotes.Mark mark) {
        return switch (mark.kind()) {
            case PLAIN -> true;
            case OTHER -> false;
            default -> mark.met();
        };
    }
}
