package rotp.addons.twoh.client.overwrite.line;

import java.util.Optional;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

/**
 * The word of a label that is another one after a write, as the number behind a name is. A source marks it with
 * {@link #word}, a view reads it with {@link #turned}, and to anyone else the label is an ordinary text. Either side.
 */
public final class LineWords {
    private static final String MARK = "rotp_twoh.word";

    private LineWords() {}

    /** The word of a label that can be another one, to be put into it. */
    public static MutableComponent word(Component words) {
        return Component.empty().withStyle(style -> style.withInsertion(MARK)).append(words);
    }

    /** That word as it stands in the label, with the signs right at it ("×1"); all of the label where none is marked. */
    public static Component turned(Component label) {
        StringBuilder all = new StringBuilder();
        int[] word = {-1, -1};
        label.visit((style, text) -> {
            if (MARK.equals(style.getInsertion())) {
                word[0] = word[0] < 0 ? all.length() : word[0];
                word[1] = all.length() + text.length();
            }
            all.append(text);
            return Optional.empty();
        }, Style.EMPTY);
        if (word[0] < 0) {
            return label;
        }
        int end = all.indexOf(" ", word[1]);
        return Component.literal(all.substring(all.lastIndexOf(" ", word[0]) + 1, end < 0 ? all.length() : end));
    }
}
