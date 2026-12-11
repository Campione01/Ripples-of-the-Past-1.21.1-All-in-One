package rotp.addons.twoh.client.diary;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.ToIntFunction;

/**
 * DIO's handwriting set on one page of the diary (owner, 2026-12-03, diary v5): paragraphs of runs, one record a
 * paragraph (a tally in its label's). A paragraph begins two characters in; every wrapped line starts at the margin,
 * never with a blank. Text breaks only between groups: a closing mark belongs to what comes before it, an opening mark to what
 * comes after it, and letters, digits, a dash or a name stay whole, so no line begins with a closing mark or ends with
 * an opening one; a closing mark may hang past the margin by one character's width. Lines sit a pixel up or down from
 * where a ruler would put them, the same way each time the page is shown; a long page draws its lines closer before it
 * runs past the paper. A tally is counted the way the page's language counts ({@link Tally}). Pure: the widths come
 * from a function (the game's font on screen, its width table in the checks).
 */
final class ProseLayout {
    /** How a piece is inked: a sentence met, one not yet met, or a word struck through. */
    enum Ink { DARK, FAINT, STRUCK }

    /** One run of a paragraph: words in one ink, or a tally of souls; {@code note} is the line a right click plays. */
    record Run(String text, Ink ink, int tally, int note) {
        static Run text(String text, boolean met, int note) {
            return new Run(text, met ? Ink.DARK : Ink.FAINT, 0, note);
        }

        static Run struck(String text, int note) {
            return new Run(text, Ink.STRUCK, 0, note);
        }

        static Run tally(int souls, boolean met, int note) {
            return new Run("", met ? Ink.DARK : Ink.FAINT, Math.max(0, souls), note);
        }
    }

    /** What lands on the page: text, or a tally of {@code tally} souls, its box from (x, y), {@code w} wide. */
    record Piece(int x, int y, int w, String text, Ink ink, int tally, int note) {}

    /** One line as laid: where its first ink lands, what it starts and ends with, where it ends; for the checks. */
    record Line(int y, int x, String first, String last, int end, boolean wrapped) {}

    record Laid(List<Piece> pieces, List<Line> lines, int bottom, boolean fits) {}

    /** The writing area of a page, in its units. */
    static final int LEFT = 14;
    static final int RIGHT = 186;
    static final int TOP = 16;
    static final int BOTTOM = 288;
    /** How far a closing mark may hang past the margin: one CJK mark, never two. */
    static final int HANG = 10;
    static final int TEXT_H = 9;
    static final String CLOSING = "，。、；：！？」』）〉》…,.;:!?)]’”";
    static final String OPENING = "「『（〈《([‘“";
    /** Line advance base and paragraph advance: by hand first, then closer until the page holds it all. */
    private static final int[][] SPACING = {{12, 16}, {11, 14}, {10, 12}, {9, 11}, {9, 10}, {9, 9}};

    private ProseLayout() {}

    static boolean closing(int cp) {
        return CLOSING.indexOf(cp) >= 0;
    }

    static boolean opening(int cp) {
        return OPENING.indexOf(cp) >= 0;
    }

    /** Characters that stay together: letters and digits of the alphabets, and what binds them (. , ' - − — ·). */
    static boolean whole(int cp) {
        return cp < 0x2E80 && Character.isLetterOrDigit(cp) || ".,'-\u2212\u2014\u00B7%".indexOf(cp) >= 0;
    }

    /** The inked width of a tally in bars: whole groups 19 apart, each 14 wide with its cross; single strokes 3 apart. */
    static int tallyWidth(int n) {
        return Tally.BARS.width(n);
    }

    /** One token of a paragraph: a word, a character, a blank, or a tally; with its run's ink and line. */
    private record Atom(String text, Ink ink, int tally, int note) {
        boolean blank() {
            return tally == 0 && text.isBlank();
        }

        boolean allClosing() {
            return tally == 0 && !text.isEmpty() && text.codePoints().allMatch(ProseLayout::closing);
        }

        boolean allOpening() {
            return tally == 0 && !text.isEmpty() && text.codePoints().allMatch(ProseLayout::opening);
        }
    }

    /** Words and characters, each blank on its own; a run of the same mark is one token ("——", "……"). */
    static List<String> tokens(String text) {
        List<String> out = new ArrayList<>();
        int i = 0;
        while (i < text.length()) {
            int cp = text.codePointAt(i);
            int j = i + Character.charCount(cp);
            if (whole(cp)) {
                while (j < text.length() && whole(text.codePointAt(j))) {
                    j += Character.charCount(text.codePointAt(j));
                }
            }
            else if (!Character.isWhitespace(cp)) {
                while (j < text.length() && text.codePointAt(j) == cp && (cp == '\u2026' || cp == '\u2014')) {
                    j += Character.charCount(cp);
                }
            }
            out.add(text.substring(i, j));
            i = j;
        }
        return out;
    }

    /**
     * Whether a blank goes between two runs of a paragraph: a sentence or a clause of an alphabet ends (. ? ! , ; :
     * and any closing quote) and the next begins with a letter straight after it (final acceptance G6: "beside me.A
     * friend"; diary v5: "west,and wait", notes 8 and 9 in one paragraph). The Chinese ends its sentences and clauses
     * with full-width marks and never takes the blank; a run that brings its own blank keeps just that one.
     */
    static boolean sentenceGap(String before, String next) {
        int end = before.length();
        while (end > 0 && "\"')’”".indexOf(before.charAt(end - 1)) >= 0) {
            end--;
        }
        if (end == 0 || ".?!,;:".indexOf(before.charAt(end - 1)) < 0 || next.isEmpty()) {
            return false;
        }
        int first = next.codePointAt(0);
        return first < 0x2E80 && Character.isLetter(first);
    }

    /** The paragraph's atoms grouped where it may not break: openings to the next, closings to the one before. */
    private static List<List<Atom>> groups(List<Run> runs) {
        List<Atom> atoms = new ArrayList<>();
        String before = "";
        for (Run run : runs) {
            if (run.tally() > 0) {
                atoms.add(new Atom("", run.ink(), run.tally(), run.note()));
                before = "";
            }
            else if (!run.text().isEmpty()) {
                if (sentenceGap(before, run.text())) {
                    atoms.add(new Atom(" ", run.ink(), 0, run.note()));
                }
                for (String t : tokens(run.text())) {
                    atoms.add(new Atom(t, run.ink(), 0, run.note()));
                }
                before = run.text();
            }
        }
        List<List<Atom>> out = new ArrayList<>();
        List<Atom> open = new ArrayList<>();
        for (Atom a : atoms) {
            if (a.blank()) {
                if (!open.isEmpty()) {
                    out.add(open);
                    open = new ArrayList<>();
                }
                out.add(List.of(a));
            }
            else if (a.allClosing() && open.isEmpty() && !out.isEmpty() && !out.get(out.size() - 1).get(0).blank()) {
                out.get(out.size() - 1).add(a);
            }
            else {
                open.add(a);
                if (!a.allOpening()) {
                    out.add(open);
                    open = new ArrayList<>();
                }
            }
        }
        if (!open.isEmpty()) {
            out.add(open);
        }
        return out;
    }

    /** A page whose tallies are bars. */
    static Laid layout(List<List<Run>> paragraphs, ToIntFunction<String> width, long seed) {
        return layout(paragraphs, width, Tally.BARS, seed);
    }

    /** The page: by hand if it fits, else with its lines drawn closer; {@code fits} false only when nothing does. */
    static Laid layout(List<List<Run>> paragraphs, ToIntFunction<String> width, Tally tally, long seed) {
        Laid laid = null;
        for (int[] spacing : SPACING) {
            laid = lay(paragraphs, width, tally, seed, spacing[0], spacing[1], spacing == SPACING[0]);
            if (laid.fits()) {
                return laid;
            }
        }
        return laid;
    }

    private static final class Pen {
        final List<Piece> pieces = new ArrayList<>();
        final List<Line> lines = new ArrayList<>();
        final ToIntFunction<String> width;
        final Tally tally;
        final Random rng;
        final int advance;
        final boolean byHand;
        int x;
        int y;
        int lineStart;
        boolean wrapped;
        String first;
        String last;
        int firstX;

        Pen(ToIntFunction<String> width, Tally tally, long seed, int advance, boolean byHand) {
            this.width = width;
            this.tally = tally;
            this.rng = new Random(seed);
            this.advance = advance;
            this.byHand = byHand;
        }

        void startLine(int startX, boolean isWrap) {
            closeLine();
            x = startX;
            lineStart = startX;
            wrapped = isWrap;
            first = null;
            last = null;
        }

        void closeLine() {
            if (first != null) {
                lines.add(new Line(y, firstX, first, last, x, wrapped));
            }
            first = null;
        }

        void newLine() {
            closeLine();
            y += step(advance);
            startLine(LEFT, true);
        }

        /** A line a pixel up or down by hand: 4 in 5 on the ruler's step, the rest one either way. */
        int step(int base) {
            if (!byHand) {
                return base;
            }
            int r = rng.nextInt(10);
            return base + (r == 0 ? -1 : r == 9 ? 1 : 0);
        }

        void put(Atom a) {
            int w = a.tally() > 0 ? tally.width(a.tally()) : width.applyAsInt(a.text());
            String shown = a.tally() > 0 ? "\u5369" : a.text();
            if (a.tally() > 0) {
                if (x > lineStart) {
                    x += 1;
                }
                if (first == null) {
                    firstX = x;
                }
                pieces.add(new Piece(x, y, w, "", a.ink(), a.tally(), a.note()));
                x += w + 4;
            }
            else {
                if (first == null) {
                    firstX = x;
                }
                Piece prev = pieces.isEmpty() ? null : pieces.get(pieces.size() - 1);
                if (prev != null && prev.tally() == 0 && prev.y() == y && prev.ink() == a.ink() && prev.note() == a.note()
                        && prev.x() + prev.w() == x) {
                    pieces.set(pieces.size() - 1, new Piece(prev.x(), y, prev.w() + w, prev.text() + a.text(), a.ink(), 0,
                            a.note()));
                }
                else {
                    pieces.add(new Piece(x, y, w, a.text(), a.ink(), 0, a.note()));
                }
                x += w;
            }
            if (first == null) {
                first = shown;
            }
            last = shown;
        }

        int width(List<Atom> group, boolean withClosing) {
            int w = 0;
            int end = group.size();
            if (!withClosing) {
                while (end > 1 && group.get(end - 1).allClosing()) {
                    end--;
                }
            }
            for (int i = 0; i < end; i++) {
                Atom a = group.get(i);
                w += a.tally() > 0 ? tally.width(a.tally()) + 5 : width.applyAsInt(a.text());
            }
            return w;
        }
    }

    private static Laid lay(List<List<Run>> paragraphs, ToIntFunction<String> width, Tally tally, long seed,
            int advance, int paragraphAdvance, boolean byHand) {
        Pen pen = new Pen(width, tally, seed, advance, byHand);
        int indent = width.applyAsInt("\u3000\u3000");
        pen.y = TOP;
        boolean firstParagraph = true;
        for (List<Run> paragraph : paragraphs) {
            if (!firstParagraph) {
                pen.closeLine();
                pen.y += pen.step(paragraphAdvance);
            }
            firstParagraph = false;
            pen.startLine(LEFT + indent, false);
            for (List<Atom> group : groups(paragraph)) {
                if (group.get(0).blank()) {
                    int w = width.applyAsInt(group.get(0).text());
                    // a blank never starts a line, and one that would end past the margin breaks it instead
                    if (pen.x == pen.lineStart) {
                        continue;
                    }
                    if (pen.x + w > RIGHT) {
                        pen.newLine();
                        continue;
                    }
                    pen.x += w;
                    continue;
                }
                int all = pen.width(group, true);
                int main = pen.width(group, false);
                boolean fits = pen.x + all <= RIGHT || pen.x + main <= RIGHT && all - main <= HANG;
                if (!fits && pen.x > pen.lineStart) {
                    pen.newLine();
                }
                if (pen.x + main > RIGHT && pen.x == pen.lineStart) {
                    // a group wider than the whole line: character by character, the only place a word is cut
                    for (Atom a : group) {
                        for (String ch : a.text().codePoints().mapToObj(Character::toString).toList()) {
                            Atom one = new Atom(ch, a.ink(), 0, a.note());
                            if (pen.x + width.applyAsInt(ch) > RIGHT && pen.x > pen.lineStart && !one.allClosing()) {
                                pen.newLine();
                            }
                            pen.put(one);
                        }
                    }
                    continue;
                }
                for (Atom a : group) {
                    pen.put(a);
                }
            }
        }
        pen.closeLine();
        int bottom = pen.y + TEXT_H;
        return new Laid(pen.pieces, pen.lines, bottom, bottom <= BOTTOM);
    }
}
