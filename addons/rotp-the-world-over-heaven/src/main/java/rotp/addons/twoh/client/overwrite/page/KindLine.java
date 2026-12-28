package rotp.addons.twoh.client.overwrite.page;

import java.util.function.BooleanSupplier;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwCodes.Kind;
import rotp.addons.twoh.client.overwrite.OwQuotes;

/**
 * Whether the head of an operation's detail says what kind of write it is. A state says there that it stays until it is
 * restored, so one that ends by itself does not say it; a process always says that it goes on costing, and what happens
 * once, as most do, says nothing. An instance is for one write of another mod, whose time only the server knows. Client
 * thread.
 */
final class KindLine {
    /** Whether the write ends by itself; null until the server has answered or it turned out that it is not asked. */
    @Nullable
    private Boolean ends;

    static boolean shown(Kind kind, boolean ends) {
        return kind == Kind.PROCESS || kind == Kind.STATE && !ends;
    }

    static boolean timed(@Nullable OwQuotes.Answer answer) {
        return answer != null && answer.priced() && answer.detail() != null && answer.detail().durationTicks() > 0;
    }

    boolean shown(Kind kind) {
        return shown(kind, ends == null || ends);
    }

    /** How much of a head {@code w} wide its name may take: half where the line stands beside it, else all. */
    static int nameRoom(Kind kind, boolean ends, int w) {
        return shown(kind, ends) ? w / 2 : w;
    }

    /** Half as well while it is not known yet whether the write ends, so that the name can only grow with the answer. */
    int nameRoom(Kind kind, int w) {
        return nameRoom(kind, ends != null && ends, w);
    }

    /**
     * What is known now. Without a new answer the last one goes on holding, so that the line does not come and go while
     * the price is asked for again.
     *
     * @param asked   whether the server is asked about this write at all
     * @param answer  its answer, null while there is none
     * @param written whether he has just written this very choice: a refusal to write it once more says nothing of its time
     */
    void told(boolean asked, @Nullable OwQuotes.Answer answer, BooleanSupplier written) {
        if (!asked) {
            ends = false;
        }
        else if (answer != null && (answer.priced() || !written.getAsBoolean())) {
            ends = timed(answer);
        }
    }
}
