package rotp.addons.twoh.client.overwrite.page;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.StringSplitter;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

/**
 * Line breaks for the Truth Page's tooltips (pass H1-D5, 2026-12-03). The game's splitter breaks at the last blank of
 * a line, so Chinese, whose only blanks are those round a number, leaves half-empty lines; here a line breaks
 * between any two characters of CJK text, and only keeps whole what must stay whole: letters, digits and what binds
 * them ("16", "3×3×3", "minecraft:iron_ingot", "100,002"); a closing mark stays with what comes before it and an
 * opening mark with what comes after, so no line begins with "，" or "）" or ends with "「". Blanks at a break are
 * dropped; a "\n" breaks the line. Public: the time-flow tab builds its tooltips here too.
 */
public final class PageText {
    /** A page tooltip's line width, as before. */
    public static final int TIP_WIDTH = 170;
    static final String CLOSING = "，。、；：！？」』）〉》】…,.;:!?)]}’”";
    static final String OPENING = "「『（〈《【([{‘“";
    private static final String BINDERS = ".,:_/'%#+-×−";

    private PageText() {}

    /** Characters that stay together: letters and digits of the alphabets, and what binds them. */
    static boolean whole(int cp) {
        return cp < 0x2E80 && Character.isLetterOrDigit(cp) || BINDERS.indexOf(cp) >= 0;
    }

    private static boolean closing(int cp) {
        return CLOSING.indexOf(cp) >= 0;
    }

    private static boolean opening(int cp) {
        return OPENING.indexOf(cp) >= 0;
    }

    /**
     * The lines of {@code text} at {@code width}, as [start, end) spans of its chars; {@code advance[i]} is the width of
     * the char at i (0 for the second half of a surrogate pair). A group wider than a line is broken between its chars.
     * Pure.
     */
    public static List<int[]> spans(String text, float[] advance, int width) {
        List<int[]> out = new ArrayList<>();
        if (text.isEmpty()) {
            return out;
        }
        int start = 0;
        while (true) {
            int nl = text.indexOf('\n', start);
            int end = nl < 0 ? text.length() : nl;
            paragraph(text, advance, start, end, width, out);
            if (nl < 0) {
                return out;
            }
            start = nl + 1;
        }
    }

    private static float width(float[] advance, int from, int to) {
        float w = 0;
        for (int i = from; i < to; i++) {
            w += advance[i];
        }
        return w;
    }

    /** The groups of one paragraph that may not break inside: [start, end, blank before (1) or not (0)]. */
    private static List<int[]> groups(String text, int from, int to) {
        List<int[]> tokens = new ArrayList<>();
        int i = from;
        while (i < to) {
            int cp = text.codePointAt(i);
            int j = i + Character.charCount(cp);
            if (Character.isWhitespace(cp)) {
                while (j < to && Character.isWhitespace(text.codePointAt(j))) {
                    j += Character.charCount(text.codePointAt(j));
                }
                tokens.add(new int[] {i, j, 1});
            }
            else if (whole(cp)) {
                while (j < to && whole(text.codePointAt(j))) {
                    j += Character.charCount(text.codePointAt(j));
                }
                tokens.add(new int[] {i, j, 0});
            }
            else {
                // a run of one dash or ellipsis mark is one token ("——", "……")
                while (j < to && text.codePointAt(j) == cp && (cp == 0x2026 || cp == 0x2014)) {
                    j += Character.charCount(cp);
                }
                tokens.add(new int[] {i, j, 0});
            }
            i = j;
        }
        List<int[]> out = new ArrayList<>();
        boolean blank = false;
        boolean glueNext = false;
        for (int[] t : tokens) {
            if (t[2] == 1) {
                blank = true;
                glueNext = false;
                continue;
            }
            int cp = text.codePointAt(t[0]);
            boolean allClosing = text.substring(t[0], t[1]).codePoints().allMatch(PageText::closing);
            if (!out.isEmpty()
                    && (glueNext || !blank && allClosing || unitAfterNumber(text, out.get(out.size() - 1), t))) {
                out.get(out.size() - 1)[1] = t[1];
            }
            else {
                out.add(new int[] {t[0], t[1], blank ? 1 : 0});
            }
            glueNext = opening(cp) && t[1] - t[0] == Character.charCount(cp);
            blank = false;
        }
        return out;
    }

    /**
     * A measure word or unit right after a number (so many pieces, blocks, seconds): the Han character (a token of its
     * own), with or without a blank between, stays on the number's line; the next one may break again.
     */
    private static boolean unitAfterNumber(String text, int[] before, int[] token) {
        return Character.isDigit(text.codePointBefore(before[1]))
                && Character.UnicodeScript.of(text.codePointAt(token[0])) == Character.UnicodeScript.HAN;
    }

    private static void paragraph(String text, float[] advance, int from, int to, int width, List<int[]> out) {
        List<int[]> groups = groups(text, from, to);
        if (groups.isEmpty()) {
            out.add(new int[] {from, from});
            return;
        }
        int lineStart = -1;
        int lineEnd = -1;
        float lineW = 0;
        for (int[] g : groups) {
            float gw = width(advance, g[0], g[1]);
            if (lineStart >= 0) {
                float gap = g[2] == 1 ? width(advance, lineEnd, g[0]) : 0;
                if (lineW + gap + gw <= width) {
                    lineEnd = g[1];
                    lineW += gap + gw;
                    continue;
                }
                out.add(new int[] {lineStart, lineEnd});
                lineStart = -1;
            }
            if (gw <= width) {
                lineStart = g[0];
                lineEnd = g[1];
                lineW = gw;
                continue;
            }
            // one group wider than a line (a long id): broken between its chars, the rest starts the next line
            int s = g[0];
            float w = 0;
            for (int i = g[0]; i < g[1]; i++) {
                if (w + advance[i] > width && i > s && !Character.isLowSurrogate(text.charAt(i))) {
                    out.add(new int[] {s, i});
                    s = i;
                    w = 0;
                }
                w += advance[i];
            }
            lineStart = s;
            lineEnd = g[1];
            lineW = w;
        }
        if (lineStart >= 0) {
            out.add(new int[] {lineStart, lineEnd});
        }
    }

    // ---------------------------------------------------------------------------------------------- with the font
    /** The text's styled pieces in order: each char's style and width, read once. */
    private record Styled(String text, Style[] styles, float[] advance) {}

    private static Styled styled(FormattedText text) {
        StringBuilder all = new StringBuilder();
        List<Style> styles = new ArrayList<>();
        StringSplitter splitter = Minecraft.getInstance().font.getSplitter();
        List<Float> widths = new ArrayList<>();
        text.visit((style, part) -> {
            for (int i = 0; i < part.length(); i++) {
                char c = part.charAt(i);
                styles.add(style);
                if (Character.isLowSurrogate(c) && i > 0) {
                    widths.add(0F);
                }
                else {
                    int end = Character.isHighSurrogate(c) && i + 1 < part.length() ? i + 2 : i + 1;
                    widths.add(splitter.stringWidth(FormattedText.of(part.substring(i, end), style)));
                }
            }
            all.append(part);
            return java.util.Optional.empty();
        }, Style.EMPTY);
        float[] advance = new float[widths.size()];
        for (int i = 0; i < advance.length; i++) {
            advance[i] = widths.get(i);
        }
        return new Styled(all.toString(), styles.toArray(new Style[0]), advance);
    }

    /** The text broken into lines of {@code width}, each keeping its pieces' styles. */
    public static List<FormattedCharSequence> split(FormattedText text, int width) {
        Styled s = styled(text);
        List<FormattedCharSequence> out = new ArrayList<>();
        for (int[] span : spans(s.text(), s.advance(), width)) {
            List<FormattedCharSequence> pieces = new ArrayList<>();
            int i = span[0];
            while (i < span[1]) {
                int j = i + 1;
                while (j < span[1] && s.styles()[j].equals(s.styles()[i])) {
                    j++;
                }
                pieces.add(FormattedCharSequence.forward(s.text().substring(i, j), s.styles()[i]));
                i = j;
            }
            out.add(FormattedCharSequence.composite(pieces));
        }
        return out;
    }

    /** A page tooltip: its first line in black (the name), the others in dark grey, each wrapped at the tooltip width. */
    public static List<FormattedCharSequence> tip(List<? extends Component> lines) {
        List<FormattedCharSequence> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            out.addAll(split(lines.get(i).copy().withStyle(i == 0 ? ChatFormatting.BLACK : ChatFormatting.DARK_GRAY),
                    TIP_WIDTH));
        }
        return out;
    }

    public static List<FormattedCharSequence> tip(Component... lines) {
        return tip(List.of(lines));
    }
}
