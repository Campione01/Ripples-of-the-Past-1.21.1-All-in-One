package rotp.addons.twoh.client.overwrite.inplace;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import rotp.addons.twoh.client.overwrite.page.PageText;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

/** Breaks a sentence that is too long for its place: after a comma when two lines are enough, else at a word. Pure. */
final class SentenceBreak {
    private static final String COMMAS = "，、；,;";

    /** How wide words are, in GUI pixels. */
    interface Measure {
        float width(String text, Style style);

        default float width(Component text) {
            float[] sum = {0};
            text.visit((style, part) -> {
                sum[0] += width(part, style);
                return Optional.empty();
            }, Style.EMPTY);
            return sum[0];
        }
    }

    private SentenceBreak() {}

    static List<Component> lines(Component sentence, float width, Measure measure) {
        if (measure.width(sentence) <= width) {
            return List.of(sentence);
        }
        StringBuilder text = new StringBuilder();
        List<Style> styles = new ArrayList<>();
        List<Float> widths = new ArrayList<>();
        sentence.visit((style, part) -> {
            for (int i = 0; i < part.length(); i++) {
                boolean second = i > 0 && Character.isSurrogatePair(part.charAt(i - 1), part.charAt(i));
                boolean pair = i + 1 < part.length() && Character.isSurrogatePair(part.charAt(i), part.charAt(i + 1));
                styles.add(style);
                widths.add(second ? 0F : measure.width(part.substring(i, pair ? i + 2 : i + 1), style));
            }
            text.append(part);
            return Optional.empty();
        }, Style.EMPTY);
        float[] advance = new float[widths.size()];
        for (int i = 0; i < advance.length; i++) {
            advance[i] = widths.get(i);
        }
        String all = text.toString();
        List<int[]> spans = afterComma(all, advance, width);
        if (spans.isEmpty()) {
            spans = PageText.spans(all, advance, (int) width);
        }
        List<Component> out = new ArrayList<>();
        for (int[] span : spans) {
            out.add(piece(all, styles, span[0], span[1]));
        }
        return out;
    }

    private static List<int[]> afterComma(String text, float[] advance, float width) {
        float before = 0;
        float whole = 0;
        for (float each : advance) {
            whole += each;
        }
        List<int[]> best = List.of();
        for (int i = 0; i < advance.length - 1; i++) {
            before += advance[i];
            if (COMMAS.indexOf(text.charAt(i)) < 0 || before > width || whole - before > width) {
                continue;
            }
            int next = i + 1;
            while (next < advance.length && text.charAt(next) == ' ') {
                next++;
            }
            best = List.of(new int[] {0, i + 1}, new int[] {next, advance.length});
        }
        return best;
    }

    private static Component piece(String text, List<Style> styles, int from, int to) {
        MutableComponent out = Component.empty();
        int start = from;
        for (int i = from + 1; i <= to; i++) {
            if (i == to || !styles.get(i).equals(styles.get(start))) {
                out.append(Component.literal(text.substring(start, i)).setStyle(styles.get(start)));
                start = i;
            }
        }
        return out;
    }
}
