package rotp.addons.twoh.client.overwrite.line;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;

/**
 * What is special about one target and what can be rewritten of it, fact by fact. The words beside the target are the view of
 * all of it, the book's list of a past is one of that part: both move the same drafts and press the same writes.
 *
 * <h2>Names, not sentences</h2>
 * A fact is told in a few characters ({@link TruthLine#says}), and only where this one has something that others of its kind
 * have not and that cannot be seen on it. What can be rewritten is a list of short names: every {@link LineWay} has its row
 * there ({@link LinePlace}), and the class that row goes under where there are too many for one list. What it makes true is
 * said by {@link LineWay#says}. Only the past is told in sentences. Everything is in the player's language when it leaves the
 * source; a view adds no word to it and explains nothing.
 *
 * <h2>Who knows what</h2>
 * <b>A source</b> implements this interface and knows every rule: which facts the target has, which operations fit it,
 * the draft of each and how far it may go, what the server asks for it, whether he can pay, which part of the Saint's
 * Corpse is still missing, what a press sends, and the words for all of it.
 * <br>
 * <b>A view</b> knows none of that. It shows the words it is given in the order it is given them, passes on what the
 * player does, and decides only where things stand, how much of them at once, and how they look. A view that compares a
 * price with the souls, holds a value to a limit, or makes up a reason is a fault: the rule would then exist twice.
 *
 * <h2>What a view asks</h2>
 * <ul>
 * <li>what is told now: {@link TruthLine#isTold}, {@link TruthLine#says};</li>
 * <li>whether he rewrote it, and what was true before: {@link TruthLine#rewritten}, {@link TruthLine#before}; which word of
 * that is another one now: {@link LineWords#turned};</li>
 * <li>what can be rewritten: {@link LineWay#place}, and what each comes to: the words of its first control;</li>
 * <li>what it costs, or why it cannot be written: {@link #offer}, {@link LineWay#lock}.</li>
 * </ul>
 *
 * <h2>What feeds it on the Truth Page's side</h2>
 * <ul>
 * <li>lines and ways: the page's operation list (OwRows, PageOps), each operation at the fact it changes; an option of
 * {@code OwModel.OpDef} or a part of the operation's own selection becomes a {@link LineControl};</li>
 * <li>{@link LineControl.Amount}: {@code OwModel.Magnitude} after SliderRange, or a scale of its own (BodySize,
 * IndividualTime): the view only sees a place between two ends;</li>
 * <li>{@link LineOffer}: OwQuotes' answer for the very selection a press would send: none yet is
 * {@link LineOffer.State#ASKING}, a refusal keeps the server's words, a missing part of the corpse is
 * {@link LineOffer.State#LOCKED};</li>
 * <li>undo ways: {@code OwModel.StateRecord}; a record without a price goes back freely, one that cannot go back now is
 * locked and says why;</li>
 * <li>{@link LineAnswer}: WriteReceipts' line for this row and operation, or RestoreOutcomes' outcome for an undo.</li>
 * </ul>
 *
 * <h2>Life</h2>
 * Client thread only. A source is made for one target when its page session opens and serves one view. The view calls
 * {@link #tick} once each client tick while it is open and {@link #close} once when it is not shown any more. The target may
 * turn into something else under way: {@link #target} and {@link #lines} then speak of the new one, and a view keeps to the
 * ids it still finds.
 * <p>
 * Ids of lines, ways, places and controls are plain strings that stay the same as long as the thing they name does. Lines
 * keep their order while the target is open; {@link TruthLine#EXISTENCE} is always the first. No method throws for an id
 * that is gone: it changes nothing and says so.
 */
public interface TruthLines {

    /** Whether the target can still be reached, as far as the lines are concerned. */
    enum Presence {
        HERE,
        /** Too far to be written, near enough to be looked at: the offers say why nothing can be written. */
        FAR,
        /** Left behind: lines that stand beside the target close, the book may stay. */
        LEFT,
        /** It does not exist any more. */
        GONE
    }

    /** What the lines are about; the same object while it stays the same thing. */
    LineTarget target();

    Presence presence();

    /** Why a target is not {@link Presence#HERE}; null while it is. */
    @Nullable
    Component presenceWords();

    /**
     * False while the facts are not there yet: a view shows the lines whole or not at all. The server's answers come in after
     * them: a way it refuses goes then, and a fact that it alone knows takes its place among the others.
     */
    boolean settled();

    /** The lines in their order; the same list object until something about one of them changes. */
    List<TruthLine> lines();

    /**
     * What a way of a line costs as it is set now, or why it cannot be written; for the draft, ask with
     * {@link TruthLine#chosen}. Asking is what makes the server name a price, so ask only for what is on the screen. Never
     * null.
     */
    LineOffer offer(String line, String way);

    /**
     * What a {@link LineControl.Picker} offers for a search ({@code ""} for all), in the order to show it; the same list
     * object while the question and the answer stay the same. Empty for any other control. Things that lie in something have
     * a {@link LineEntry#GAP} for each empty place before and between them, {@link LineControl.Window#COLUMNS} places in a row.
     */
    List<LineEntry> entries(String line, String way, String control, String search);

    /**
     * Puts the draft of a line on one of its ways; {@code ""} leaves the line: its draft starts again, and a press that
     * still waits for its price is taken back. A way that is locked can be drafted too: its offer then says what is missing.
     * Returns whether anything changed.
     */
    boolean choose(String line, String way);

    /**
     * Turns one control of a way, and puts the draft on that way; a locked option can be drafted as a locked way can. A
     * {@linkplain LineControl.Switch#shared shared} switch of another way than the drafted one is only turned: the draft stays
     * where it is. A step past an end or a line that is being written changes nothing. Returns whether anything changed.
     */
    boolean change(String line, String way, String control, LineChange change);

    /**
     * Writes the line as this way is set now. A press before the price is known waits for it; a line that is waiting or
     * being written takes no second one. What came of it arrives as the line's {@link TruthLine#answer}; a write that he
     * stopped, or that goes on by itself, only leaves the line free again.
     */
    LinePress write(String line, String way);

    /** Once each client tick while a view is open: keeps the session alive and sends what was waiting. */
    void tick();

    /**
     * The line of the target that led on to a thing in it, whose {@link #lines} these are now; null while they are those of
     * the target itself. The source is back at the target by itself as soon as he cannot write on that thing any more.
     */
    @Nullable
    default String door() {
        return null;
    }

    /**
     * One step back from such a thing: {@link #lines} are those of the target itself again. Returns false where there is no
     * such step: then the view closes.
     */
    default boolean stepOut() {
        return false;
    }

    /** The view is closed: ends the session. A second call does nothing. */
    void close();

    /** The line with this id, or null when the target has none (any more). */
    @Nullable
    default TruthLine line(String id) {
        for (TruthLine line : lines()) {
            if (line.id().equals(id)) {
                return line;
            }
        }
        return null;
    }
}
