package rotp.addons.tusk.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.ToIntFunction;

import rotp.addons.tusk.TuskAddon;
import rotp.core.client.ui.utils.CjkWrap;

/** What the ACT wheel writes under a locked ACT: one line per unmet condition, Resolve first, and their style. */
public final class ActLockReasons {
    public static final int TITLE_COLOR = 0xA8A8A8;
    public static final int REASON_COLOR = 0xFF6060;
    public static final int REASON_GAP = 3;
    public static final int MAX_WIDTH = 220;
    /** The marks a Chinese clause ends with, where a reason's line may end before it is full. */
    static final String CLAUSE_ENDS = "，；：、";
    private static final String OPEN = "「『（([{<";
    private static final String CLOSE = "」』）)]}>";

    private ActLockReasons() {}

    /** A lang key and its arguments. */
    public record Reason(String key, List<Object> args) {}

    /**
     * @param act 0 to 3; ACT n needs Resolve level n - 1, and its evolution step has its own key
     * @param spin whether Spin is installed; without it ACT 4's step asks for no lesson and no Steel Ball
     */
    public static List<Reason> of(int act, boolean meetsResolve, boolean gateLocked, boolean spin) {
        List<Reason> reasons = new ArrayList<>(2);
        if (!meetsResolve) {
            reasons.add(new Reason("gui.rotp_t.act_wheel.requires_resolve", List.of(act)));
        }
        if (gateLocked) {
            String step = "gui.rotp_t.act_wheel.requires_act" + (act + 1);
            reasons.add(new Reason(act == TuskAddon.ACT_4 && !spin ? step + "_no_spin" : step, List.of()));
        }
        return reasons;
    }

    public static int wrapWidth(int screenWidth) {
        return Math.max(1, Math.min(screenWidth - 16, MAX_WIDTH));
    }

    /**
     * The lines of one reason, {@code split} wrapping a piece of it at the width: the text wrapped whole, or, where
     * that takes no more lines, with a line ending at a clause when the next clause does not fit after it (ACT 4's step
     * ends its first line after the lesson's clause, not inside the words for a tamed horse).
     */
    public static <T> List<T> lines(String text, int wrap, ToIntFunction<String> width,
            BiFunction<String, Integer, List<T>> split) {
        List<T> filled = fill(text, wrap, width, split);
        List<String> runs = clauseRuns(text, wrap, width);
        if (runs.size() == 1) {
            return filled;
        }
        List<T> byClause = new ArrayList<>();
        for (String run : runs) {
            byClause.addAll(fill(run, wrap, width, split));
        }
        return byClause.size() <= filled.size() ? byClause : filled;
    }

    // Keep CjkWrap's word, ordinal and punctuation rules. A complete term occupies one ideograph's
    // position in the break calculation, with its real width. Only the original text is rendered.
    private static <T> List<T> fill(String text, int wrap, ToIntFunction<String> width,
            BiFunction<String, Integer, List<T>> split) {
        if (text.chars().noneMatch(c -> OPEN.indexOf(c) >= 0) || width.applyAsInt(text) <= wrap) {
            return split.apply(text, wrap);
        }
        List<String> units = new ArrayList<>();
        for (int i = 0; i < text.length();) {
            int end = termEnd(text, i);
            if (end == i) end = text.offsetByCodePoints(i, 1);
            units.add(text.substring(i, end));
            i = end;
        }
        int[] points = units.stream().mapToInt(unit -> unit.codePointCount(0, unit.length()) == 1
                ? unit.codePointAt(0) : '字').toArray();
        List<T> lines = new ArrayList<>();
        for (int[] range : CjkWrap.lines(points, i -> width.applyAsInt(units.get(i)), wrap)) {
            String line = String.join("", units.subList(range[0], range[1]));
            // Like a single glyph, a term wider than the available room takes a line of its own.
            lines.addAll(split.apply(line, Math.max(wrap, width.applyAsInt(line))));
        }
        return lines;
    }

    private static int termEnd(String text, int start) {
        char open = text.charAt(start);
        int pair = OPEN.indexOf(open);
        if (pair < 0) return start;
        int depth = 1;
        for (int i = start + 1; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == open) depth++;
            if (c == CLOSE.charAt(pair) && --depth == 0) return i + 1;
        }
        return start;
    }

    // whole clauses packed while they fit; a clause wider than the line is a run of its own
    static List<String> clauseRuns(String text, int wrap, ToIntFunction<String> width) {
        List<String> clauses = new ArrayList<>();
        int start = 0;
        for (int i = 0; i < text.length(); i++) {
            int end = termEnd(text, i);
            if (end > i) {
                i = end - 1;
            } else if (CLAUSE_ENDS.indexOf(text.charAt(i)) >= 0) {
                clauses.add(text.substring(start, i + 1));
                start = i + 1;
            }
        }
        if (start < text.length()) {
            clauses.add(text.substring(start));
        }
        List<String> runs = new ArrayList<>();
        StringBuilder run = new StringBuilder();
        for (String clause : clauses) {
            if (run.length() > 0 && width.applyAsInt(run + clause) > wrap) {
                runs.add(run.toString());
                run.setLength(0);
            }
            run.append(clause);
        }
        if (run.length() > 0) {
            runs.add(run.toString());
        }
        return runs;
    }
}
