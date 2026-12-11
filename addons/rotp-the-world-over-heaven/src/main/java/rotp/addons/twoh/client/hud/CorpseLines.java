package rotp.addons.twoh.client.hud;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

/**
 * The Saint's Corpse on the action bar (pass H1-D11, 2026-12-03). The parts held come once a second (rotp-d4c samples
 * them every 20 ticks), so two parts taken a moment apart can land in two samples: changes that follow each other
 * within {@link #MERGE_MS} make one line, from the parts held before the first of them ("得到 2 個部位：心臟、雙腿",
 * in the parts' fixed order). A parts line keeps the bar for {@link #HOLD_MS} (vanilla's three seconds): the corpse's
 * pull ("你的聖人遺體被牽引向東（很近）", rotp-d4c's own line) waits and comes after it, and a pull already on the bar
 * comes back once the parts line had its time, so neither hides the other. Times are milliseconds, given by the caller.
 */
public final class CorpseLines {
    /** Changes at most this far apart join one line. */
    public static final long MERGE_MS = 1500;
    /** How long a parts line holds the bar before a pull may take it. */
    public static final long HOLD_MS = 3000;
    /** rotp-d4c's pull line (D4CCorpseGuidance). */
    static final String PULL_KEY = "message.rotp_d4c.corpse.guidance";
    private static final long NEVER = Long.MIN_VALUE / 4;

    private static int windowFrom;
    private static long lastChange = NEVER;
    private static long lastPartsLine = NEVER;
    @Nullable
    private static Component pull;
    private static long pullShownAt = NEVER;
    @Nullable
    private static Component pending;

    private CorpseLines() {}

    /**
     * A change of the parts held from {@code before} to {@code after} at {@code now}: the line for every change since
     * the window began, or null when they cancel out. The window runs on while changes keep coming within the merge time.
     */
    @Nullable
    public static CorpsePower.Change merge(int before, int after, long now) {
        if (now - lastChange > MERGE_MS) {
            windowFrom = before;
        }
        lastChange = now;
        CorpsePower.Change line = CorpsePower.change(windowFrom, after);
        if (line != null) {
            if (pull != null && pending == null && now - pullShownAt < HOLD_MS) {
                pending = pull;
            }
            lastPartsLine = now;
        }
        return line;
    }

    /**
     * An action-bar line from the server at {@code now}: true when it is the corpse's pull and a parts line still holds
     * the bar; it is then kept for {@link #due(long)} (the latest pull wins). Any other line passes.
     */
    public static boolean holdBack(Component line, long now) {
        if (!isPull(line)) {
            return false;
        }
        if (now - lastPartsLine < HOLD_MS) {
            pending = line;
            return true;
        }
        pull = line;
        pullShownAt = now;
        return false;
    }

    /** The pull held back, once the parts line had its time; null before that or when none waits. */
    @Nullable
    public static Component due(long now) {
        if (pending == null || now - lastPartsLine < HOLD_MS) {
            return null;
        }
        Component out = pending;
        pending = null;
        pull = out;
        pullShownAt = now;
        return out;
    }

    static boolean isPull(Component line) {
        return line.getContents() instanceof TranslatableContents t && PULL_KEY.equals(t.getKey());
    }

    public static void reset() {
        windowFrom = 0;
        lastChange = NEVER;
        lastPartsLine = NEVER;
        pull = null;
        pullShownAt = NEVER;
        pending = null;
    }
}
