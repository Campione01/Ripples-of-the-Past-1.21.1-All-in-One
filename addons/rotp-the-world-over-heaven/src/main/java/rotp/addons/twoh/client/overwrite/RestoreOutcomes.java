package rotp.addons.twoh.client.overwrite;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

/**
 * Why his own Restore presses on My Overwrites restored nothing (R775 overwrite host). A write that was restored leaves
 * the list, and that is the answer. Why it was not (it had ended, a later change replaced it, something else stands
 * there, the target changed, it cannot be restored now, the undo waits or still goes on) the server says on the action
 * bar, which the open page covers; the page keeps it in words beside the list for a while.
 */
public final class RestoreOutcomes {
    /** How long an outcome stays beside the list (game ticks). */
    public static final int KEEP_TICKS = 200;
    /** An action-bar line answers a press only this soon after it (game ticks). */
    static final int ANSWER_TICKS = 100;
    static final String PREFIX = "gui.rotp_twoh.external.";
    private static final Set<String> HEARD = Set.of("conflict", "later", "no_room", "noted", "occupied", "protected",
            "running", "stand_taken", "unavailable");
    /** Lines of a write that leaves the list although nothing came back. */
    private static final Set<String> ENDED = Set.of("finished", "kept", "superseded");

    /** One press's outcome: the write, its name, the words' key. */
    public record Outcome(long id, Component name, String key, long at) {
        public Component text() {
            return Component.translatable(key);
        }

        private boolean gone() {
            return ENDED.contains(key.substring(PREFIX.length()));
        }
    }

    /** A press still waiting for its answer. */
    private record Press(Component name, long at) {
        boolean waiting(long now) {
            return now >= at && now - at <= ANSWER_TICKS;
        }
    }

    private record Answer(String key, long at) {}

    // Every unanswered press, oldest first: a restore is answered by the list alone, so a later press must not drop it.
    private static final Map<Long, Press> PRESSES = new LinkedHashMap<>();
    /** Lines heard since the list was last read, oldest first. */
    private static final ArrayDeque<Answer> ANSWERS = new ArrayDeque<>();
    private static final Map<Long, Outcome> OUTCOMES = new LinkedHashMap<>();

    private RestoreOutcomes() {}

    public static void pressed(long id, Component name, long now) {
        PRESSES.remove(id);
        PRESSES.put(id, new Press(name, now));
        OUTCOMES.remove(id);
    }

    /** A line from the server; true when a press is waiting for it. */
    public static boolean heard(Component message, long now) {
        if (!(message.getContents() instanceof TranslatableContents words) || !words.getKey().startsWith(PREFIX)) {
            return false;
        }
        String line = words.getKey().substring(PREFIX.length());
        if (!HEARD.contains(line) && !ENDED.contains(line)
                || PRESSES.values().stream().noneMatch(press -> press.waiting(now))) {
            return false;
        }
        ANSWERS.add(new Answer(words.getKey(), now));
        return true;
    }

    /**
     * His list as the server sends it now. The lines heard since go, in order, to the presses still waiting: the line of
     * a write that ended to one no longer on the list, any other line to one still on it. A pressed write that left the
     * list without such a line was restored, and nothing is told of it.
     */
    public static void ledger(Collection<Long> ids, long now) {
        // no answer came: a write that leaves the list later went for another reason
        PRESSES.values().removeIf(press -> !press.waiting(now));
        for (var answers = ANSWERS.iterator(); answers.hasNext(); ) {
            Answer answer = answers.next();
            boolean ended = ENDED.contains(answer.key().substring(PREFIX.length()));
            var oldest = PRESSES.entrySet().stream().filter(entry -> ids.contains(entry.getKey()) != ended
                    && entry.getValue().at() <= answer.at() && entry.getValue().waiting(answer.at())).findFirst().orElse(null);
            if (oldest != null) {
                OUTCOMES.put(oldest.getKey(), new Outcome(oldest.getKey(), oldest.getValue().name(), answer.key(),
                        answer.at()));
                PRESSES.remove(oldest.getKey());
            }
            // the list without the row comes after the line
            if (oldest != null || !ended || now < answer.at() || now - answer.at() > ANSWER_TICKS) {
                answers.remove();
            }
        }
        PRESSES.keySet().removeIf(id -> !ids.contains(id));
        OUTCOMES.values().removeIf(o -> now < o.at() || now - o.at() > KEEP_TICKS);
    }

    /** The outcome beside a write still on the list, while it is fresh. */
    @Nullable
    public static Outcome of(long id) {
        Outcome o = OUTCOMES.get(id);
        return o != null && !o.gone() ? o : null;
    }

    /** Why nothing came back of writes that lately left the list, newest last. */
    public static List<Outcome> gone() {
        return OUTCOMES.values().stream().filter(Outcome::gone).toList();
    }

    public static void reset() {
        PRESSES.clear();
        ANSWERS.clear();
        OUTCOMES.clear();
    }
}
