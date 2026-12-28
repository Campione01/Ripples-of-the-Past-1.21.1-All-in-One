package rotp.addons.anubis.move;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.UUID;

import com.mojang.logging.LogUtils;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import rotp.addons.anubis.dwelling.Dwellings;

/**
 * Every time the spirit has gone from one sword into another since the server started, for whoever turns time back: the sword it
 * leaves is plain steel, and nothing else remembers it. In memory only, for no mark outlives the server. Server thread only.
 */
final class HostTrail {
    /** Hours of nothing but moving to and fro. The oldest is forgotten first. */
    private static final int MOST_REMEMBERED = 4096;
    private static final Logger LOGGER = LogUtils.getLogger();

    /**
     * Its stacks are not to be changed: take copies.
     *
     * @param number how many there were before it
     * @param from the sword the spirit has left, as it was then, plain
     * @param into the sword it has gone into, as it was then, plain
     * @param by the player who let it go over
     * @param undoes the number of the first move that turning time back has undone with this one; its own if this is no such thing
     */
    record Move(int number, ItemStack from, ItemStack into, UUID by, int undoes) {}

    private final Deque<Move> moves = new ArrayDeque<>();
    private int count;

    /** Where the trail ends now. It belongs to whatever remembers this moment. */
    int mark() {
        return count;
    }

    /** Somebody has let the spirit go over. */
    void moved(ItemStack from, ItemStack into, UUID by) {
        add(new Move(count, plain(from), plain(into), by, count));
    }

    /** Time has been turned back to before this move: the spirit lives in the sword again that it left with it. */
    void undone(Move first, ItemStack from) {
        add(new Move(count, plain(from), first.from(), first.by(), first.number()));
    }

    private void add(Move move) {
        moves.add(move);
        count++;
        if (moves.size() > MOST_REMEMBERED) {
            moves.removeFirst();
        }
    }

    private static ItemStack plain(ItemStack sword) {
        ItemStack plain = sword.copy();
        Dwellings.leave(plain);
        return plain;
    }

    /** What has happened since this mark, the oldest first, without the moves that have been undone since. */
    List<Move> since(int mark) {
        if (mark < count - moves.size()) {
            LOGGER.warn("Turning time back leaves the spirit in the sword it lives in now: where it was {} moves ago is forgotten", count - mark);
            return List.of();
        }
        List<Move> since = new ArrayList<>();
        for (Move move : moves) {
            if (move.undoes() >= mark && move.undoes() < move.number()) {
                since.removeIf(earlier -> earlier.number() >= move.undoes());
            } else if (move.number() >= mark) {
                since.add(move);
            }
        }
        return since;
    }

    void forgetAll() {
        moves.clear();
        count = 0;
    }
}
