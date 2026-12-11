package rotp.addons.kingcrimson.epitaph.clip;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import net.minecraft.util.RandomSource;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipEvents.ClipEvent;

public final class EpitaphClipChooser {
    /** The first node of a fate when the prediction has none: nothing but a clip's own length bounds it then. */
    public static final int NO_NODE = Integer.MAX_VALUE;

    private EpitaphClipChooser() {}

    public static EpitaphClip choose(List<ClipEvent> events, int lived, int decidedAt, RandomSource random) {
        return choose(events, lived, decidedAt, firstFated(events), random);
    }

    /**
     * The clip of a prediction whose script of fate comes due from this tick of the future (firstNode, NO_NODE for none):
     * no clip of it may still be playing when the first of the nodes comes due, whichever node the clip is about.
     */
    public static EpitaphClip choose(List<ClipEvent> events, int lived, int decidedAt, int firstNode, RandomSource random) {
        List<ClipEvent> ranked = new ArrayList<>(events);
        for (int i = ranked.size() - 1; i > 0; i--) {
            java.util.Collections.swap(ranked, i, random.nextInt(i + 1));
        }
        ranked.sort(Comparator.comparingInt(ClipEvent::score).reversed());
        for (ClipEvent event : ranked) {
            if (event.score() <= 0) {
                break;
            }
            int shortest = shortest(event);
            int longest = longest(event, decidedAt, firstNode);
            if (shortest > longest) {
                continue;
            }
            int length = shortest + random.nextInt(longest - shortest + 1);
            int start = bestStart(events, event, lived, decidedAt, length, random);
            if (start < 0 && length != shortest) {
                length = shortest;
                start = bestStart(events, event, lived, decidedAt, length, random);
            }
            if (start >= 0) {
                return new EpitaphClip(start, length, event.hit());
            }
        }
        return EpitaphClip.NONE;
    }

    /** The event a clip was cut around: of those at its moment and whole inside it, the best; null for no clip. */
    @javax.annotation.Nullable
    public static ClipEvent chosen(List<ClipEvent> events, EpitaphClip clip) {
        ClipEvent best = null;
        for (ClipEvent event : events) {
            if (event.hit() == clip.peak() && event.containedBy(clip.start(), clip.start() + clip.length())
                    && (best == null || event.score() > best.score())) {
                best = event;
            }
        }
        return clip.equals(EpitaphClip.NONE) ? null : best;
    }

    /**
     * Whether a clip can be cut around this event at a decision at that moment: its cause and its effect whole, within the
     * longest clip, and the clip ending at least its own length and the gap before the moment it shows (its shortest
     * length is the one that fits best).
     */
    public static boolean placeable(ClipEvent event, int lived, int decidedAt) {
        return placeable(event, lived, decidedAt, NO_NODE);
    }

    /** The same for a prediction whose script of fate comes due from this tick of the future (see choose). */
    public static boolean placeable(ClipEvent event, int lived, int decidedAt, int firstNode) {
        int shortest = shortest(event);
        return event.score() > 0 && shortest <= longest(event, decidedAt, firstNode)
                && firstStart(event, decidedAt, shortest) <= lastStart(event, lived, shortest);
    }

    /**
     * The longest clip that may be cut around this event at a decision at that moment. A node of fate is shown for him to
     * answer it: the clip must have been played to its end (EpitaphClipView.playedAfter) a reaction ahead of the node, so a
     * longer clip is not cut however well it would fit. That node is the first of the script, not the clip's own: the nodes
     * come due at their own ticks, and the best of them to show (the death) can come long after one that is nearer (an
     * injury). Anything else the room made, with no node of fate to come, may be as long as a clip is.
     */
    public static int longest(ClipEvent event, int decidedAt, int firstNode) {
        int node = Math.min(firstNode, event.fated() ? event.hit() : NO_NODE);
        return Math.min(EpitaphClip.MAX_TICKS, EpitaphClipView.longestPlayedWithin(node - decidedAt - EpitaphClip.REACTION_TICKS));
    }

    // the first node of fate the room lived: what a prediction made by hand, with no script of its own to give, is held to
    private static int firstFated(List<ClipEvent> events) {
        int first = NO_NODE;
        for (ClipEvent event : events) {
            if (event.fated()) {
                first = Math.min(first, event.hit());
            }
        }
        return first;
    }

    // a clip holds its event's whole cause and effect
    private static int shortest(ClipEvent event) {
        return Math.max(EpitaphClip.MIN_TICKS, event.effectEnd() - event.causeStart() + 1);
    }

    // the earliest start of a clip of this length around its event: its effect inside it, and the clip over its own length
    // and the gap before the moment it shows
    private static int firstStart(ClipEvent peak, int decidedAt, int length) {
        return Math.max(peak.effectEnd() + 1 - length, decidedAt + length + EpitaphClip.GAP_TICKS);
    }

    // the latest: its cause inside it, and the whole clip lived by the room
    private static int lastStart(ClipEvent peak, int lived, int length) {
        return Math.min(peak.causeStart(), lived - length);
    }

    private static int bestStart(List<ClipEvent> events, ClipEvent peak, int lived, int decidedAt, int length, RandomSource random) {
        int first = firstStart(peak, decidedAt, length);
        int last = lastStart(peak, lived, length);
        int best = Integer.MIN_VALUE;
        int start = -1;
        int ties = 0;
        for (int at = first; at <= last; at++) {
            int worth = 0;
            for (ClipEvent event : events) {
                if (event.hit() >= at && event.hit() < at + length) {
                    worth += event.containedBy(at, at + length) ? event.score() : -event.score();
                }
            }
            if (worth > best) {
                best = worth;
                start = at;
                ties = 1;
            } else if (worth == best && random.nextInt(++ties) == 0) {
                start = at;
            }
        }
        return start;
    }
}
