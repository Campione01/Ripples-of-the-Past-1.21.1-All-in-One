package rotp.addons.twoh.client.overwrite.line;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * When a press on a line may go out: at once when its price is known, else as soon as it is; and not again until the
 * server has answered or {@link #PATIENCE_TICKS} have passed, so that nothing is paid for twice. The rule is here once,
 * for every source.
 * <p>
 * It sends nothing itself: a {@link LinePress.Kind#SENT} is the source's word to send now. {@code now} is any count of
 * client ticks that does not stand still while time is stopped.
 */
public final class LineGate {
    /** How long a press waits for its price, and a written line for its answer. */
    public static final int PATIENCE_TICKS = 40;

    /** A press that waits for the price of its way. */
    public record Waiting(String line, String way) {}

    private record Held(String way, boolean undo, boolean sent, long since) {}

    private final Map<String, Held> held = new HashMap<>();

    /** A press on a line, with the offer it was made on. */
    public LinePress press(String line, LineWay way, LineOffer offer, long now) {
        if (busy(line, now) != null) {
            return LinePress.BUSY;
        }
        return take(line, way.id(), way.undo(), offer, now, now);
    }

    /** The presses that still wait; the source asks their offers each tick and hands them to {@link #settle}. */
    public List<Waiting> waiting(long now) {
        List<Waiting> out = new ArrayList<>();
        for (String line : List.copyOf(held.keySet())) {
            Held h = busy(line, now);
            if (h != null && !h.sent()) {
                out.add(new Waiting(line, h.way()));
            }
        }
        return out;
    }

    /**
     * A waiting press with its offer now: sent when the price has come, still waiting while it has not, and given up for
     * any other offer (the line is free again, and the offer has the words).
     */
    public LinePress settle(Waiting waiting, LineOffer offer, long now) {
        Held h = busy(waiting.line(), now);
        if (h == null || h.sent() || !h.way().equals(waiting.way())) {
            return LinePress.refused(null);
        }
        return take(waiting.line(), h.way(), h.undo(), offer, h.since(), now);
    }

    private LinePress take(String line, String way, boolean undo, LineOffer offer, long pressedAt, long now) {
        switch (offer.state()) {
            case READY -> {
                held.put(line, new Held(way, undo, true, now));
                return LinePress.SENT;
            }
            case ASKING -> {
                held.put(line, new Held(way, undo, false, pressedAt));
                return LinePress.WAITING;
            }
            default -> {
                held.remove(line);
                return LinePress.refused(offer.reason());
            }
        }
    }

    /** The server answered for this line: it can be pressed again. */
    public void answered(String line) {
        held.remove(line);
    }

    /** He left the line: a press that still waits is taken back, one that was sent is not. Returns whether one was. */
    public boolean withdraw(String line) {
        Held h = held.get(line);
        if (h == null || h.sent()) {
            return false;
        }
        held.remove(line);
        return true;
    }

    public LineRun run(String line, long now) {
        Held h = busy(line, now);
        return h == null ? LineRun.IDLE : !h.sent() ? LineRun.WAITING : h.undo() ? LineRun.UNDOING : LineRun.WRITING;
    }

    private Held busy(String line, long now) {
        Held h = held.get(line);
        if (h != null && (now < h.since() || now - h.since() >= PATIENCE_TICKS)) {
            held.remove(line);
            return null;
        }
        return h;
    }
}
