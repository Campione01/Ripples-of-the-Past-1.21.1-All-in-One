package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

/**
 * Small print that is there only while the language files have words for it: hovers, second lines, item tooltips. A text
 * that leaves the language files leaves the screen, and neither its key nor a gap stays in its place. Goes by the
 * language of the side that asks.
 */
public final class OptionalText {
    private OptionalText() {}

    /** Whether the line has words: not null, not blank, and no key that has neither an entry nor a fallback. */
    public static boolean says(@Nullable Component line) {
        return line != null && !line.getString().isBlank() && (!(line.getContents() instanceof TranslatableContents text)
                || text.getFallback() != null || Language.getInstance().has(text.getKey()));
    }

    /** Those of the lines that have words, in their order; the list is the caller's to change. A null among them is none. */
    public static List<Component> said(Collection<? extends Component> lines) {
        List<Component> out = new ArrayList<>();
        lines.forEach(line -> add(out, line));
        return out;
    }

    /** Adds the line when it has words. */
    public static void add(List<Component> lines, @Nullable Component line) {
        if (says(line)) {
            lines.add(line);
        }
    }
}
