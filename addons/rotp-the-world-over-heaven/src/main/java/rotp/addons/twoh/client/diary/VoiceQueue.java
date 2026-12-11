package rotp.addons.twoh.client.diary;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

import javax.annotation.Nullable;

/**
 * The diary's queue of notes (VOICE-CONTRACT rows 37, 46, 47): a page's own notes and the server's progress cues, one
 * after the other. The first note queued while the diary says nothing cuts in; anything queued while it speaks waits
 * its turn. A page turn or the book closing drops the page's notes only: a cue is for the player, not for the page.
 */
final class VoiceQueue {
    /** One note; {@code cutIn} when it was queued first, with the diary silent. */
    record Entry(int note, boolean cue, boolean cutIn) {}

    private final Deque<Entry> queue = new ArrayDeque<>();

    void page(List<Integer> notes, boolean speaking) {
        add(notes, false, speaking);
    }

    void cue(List<Integer> notes, boolean speaking) {
        add(notes, true, speaking);
    }

    private void add(List<Integer> notes, boolean cue, boolean speaking) {
        boolean first = queue.isEmpty() && !speaking;
        for (int note : notes) {
            if (note >= 1 && note <= DiaryNotes.NOTES) {
                queue.addLast(new Entry(note, cue, first));
                first = false;
            }
        }
    }

    @Nullable
    Entry peek() {
        return queue.peekFirst();
    }

    boolean cutsIn() {
        Entry head = queue.peekFirst();
        return head != null && head.cutIn();
    }

    /** The first entry started playing. */
    void started() {
        queue.pollFirst();
    }

    /** A page turn, the book closing, or a sentence played: the page's notes go, the cues stay. */
    void dropPage() {
        queue.removeIf(e -> !e.cue());
    }

    boolean isEmpty() {
        return queue.isEmpty();
    }

    void clear() {
        queue.clear();
    }
}
