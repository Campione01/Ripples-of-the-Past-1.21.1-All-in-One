package rotp.addons.twoh.client.overwrite.line;

import java.util.Objects;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;

/**
 * What came of a press. A view tells a new answer from the one it has shown by its serial and shows it once; there is no
 * time in it, since the world's own clock may be standing still.
 *
 * @param serial higher than that of every earlier answer of the same source
 * @param done   whether the target really changed; only then may a view show the writing
 * @param undone it was the way back that was pressed
 * @param words  what to say of it: always for a refusal, null when the new words of the line say enough
 * @param before what the line said when it was pressed; empty where there was nothing to tell
 */
public record LineAnswer(int serial, boolean done, boolean undone, @Nullable Component words, Component before) {
    public LineAnswer {
        Objects.requireNonNull(before);
        if (!done) {
            Objects.requireNonNull(words, "a refusal says why");
        }
    }
}
