package rotp.addons.twoh.client.overwrite.quick;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.line.LineOffer;
import rotp.addons.twoh.client.overwrite.line.LinePress;

import net.minecraft.network.chat.Component;

/**
 * Everything he can write without opening anything, in one row. The strip in front of him and the second ring of the skill
 * wheel are two views of this one thing: they show its entries, its prices and its words, and hand it what he chose. As
 * with the lines ({@code TruthLines}), a view that knows a price, a condition or a reason of its own is a fault.
 * <p>
 * The order is that of the sources: the hit just taken, the editor beside the target, slots 1 to 8, the projectiles he holds
 * still. An entry is there only while it can be chosen: an empty slot is none, the hit goes when its time is over, and the
 * projectiles come and go with him holding any. Its {@link #seats} stay.
 * <p>
 * Client thread only. It has no state of its own but the list it last put together, so both views use the same one.
 */
public final class QuickRow {
    private final List<QuickSource> sources;
    private final List<QuickSeat> seats;
    private final Map<String, QuickSource> sourceOf = new HashMap<>();
    private List<List<QuickEntry>> parts = List.of();
    private List<QuickEntry> entries = List.of();

    /** @throws IllegalArgumentException when two seats have the same id or the same number */
    public QuickRow(List<QuickSource> sources) {
        this.sources = List.copyOf(sources);
        seats = this.sources.stream().flatMap(source -> source.seats().stream()).toList();
        Set<Integer> numbers = new HashSet<>();
        for (QuickSource source : this.sources) {
            for (QuickSeat seat : source.seats()) {
                if (sourceOf.put(seat.id(), source) != null || seat.number() != 0 && !numbers.add(seat.number())) {
                    throw new IllegalArgumentException("Two quick writes have the seat " + seat);
                }
            }
        }
    }

    /** Every seat, taken or not, in the order of the row. */
    public List<QuickSeat> seats() {
        return seats;
    }

    /** The entries that are there now, in their order; the same list object until something about one of them changes. */
    public List<QuickEntry> entries() {
        List<List<QuickEntry>> now = sources.stream().map(QuickSource::entries).toList();
        boolean same = parts.size() == now.size();
        for (int i = 0; same && i < now.size(); i++) {
            same = now.get(i) == parts.get(i);
        }
        if (!same) {
            parts = now;
            List<QuickEntry> all = new ArrayList<>();
            now.forEach(all::addAll);
            entries = List.copyOf(all);
        }
        return entries;
    }

    /** The entry with this id, or null when there is none now. */
    @Nullable
    public QuickEntry entry(String id) {
        QuickSource source = sourceOf.get(id);
        return source == null ? null : in(source, id);
    }

    /**
     * The entry a view begins on: what he has chosen for the key. When that is a slot he has emptied since, the first one
     * that does not run out by itself; {@code ""} without any.
     */
    public String start() {
        for (QuickSource source : sources) {
            String start = source.start();
            if (start != null && in(source, start) != null) {
                return start;
            }
        }
        return entries().stream().filter(entry -> !entry.runsOut()).findFirst().map(QuickEntry::id).orElse("");
    }

    /** See {@link QuickSource#target}; null for an entry that is gone. */
    @Nullable
    public Component target(String id) {
        QuickSource source = of(id);
        return source == null ? null : source.target(id);
    }

    /** See {@link QuickSource#offer}; refused without words for an entry that is gone. */
    public LineOffer offer(String id) {
        QuickSource source = of(id);
        return source == null ? LineOffer.refused(null) : source.offer(id);
    }

    /** See {@link QuickSource#cast}; refused without words for an entry that is gone. */
    public LinePress cast(String id) {
        QuickSource source = of(id);
        return source == null ? LinePress.refused(null) : source.cast(id);
    }

    /** See {@link QuickSource#pick}; refused without words for an entry that is gone. */
    public LinePress pick(String id) {
        QuickSource source = of(id);
        return source == null ? LinePress.refused(null) : source.pick(id);
    }

    /** See {@link QuickSource#tick}. */
    public void tick() {
        sources.forEach(QuickSource::tick);
    }

    /** See {@link QuickSource#rest}. */
    public void rest() {
        sources.forEach(QuickSource::rest);
    }

    /** The source of an entry that is there now. */
    @Nullable
    private QuickSource of(String id) {
        return entry(id) == null ? null : sourceOf.get(id);
    }

    @Nullable
    private static QuickEntry in(QuickSource source, String id) {
        for (QuickEntry entry : source.entries()) {
            if (entry.id().equals(id)) {
                return entry;
            }
        }
        return null;
    }
}
