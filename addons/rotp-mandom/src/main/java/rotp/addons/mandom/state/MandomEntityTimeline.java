package rotp.addons.mandom.state;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import rotp.addons.mandom.MandomRollbackGate;

/**
 * One entity's samples: one for every tick, or only one for every change of what keeps still. For a Mandom user also the
 * clock of their own time, by which they go back.
 */
final class MandomEntityTimeline {
    private static final double OWN_TIME_EPSILON = 1.0E-6D;

    /** @param snapshot null from the tick on in which one that keeps still was gone */
    private record Sample(long tick, @Nullable MandomEntitySnapshot snapshot, double ownTime) {}

    private final UUID uuid;
    private final Deque<Sample> samples = new ArrayDeque<>();
    private long destroyedAt = Long.MIN_VALUE;
    // The entity's own clock, in its own ticks; only a Mandom user's runs at their own rate.
    private double ownClock;
    private long ownClockTick = Long.MIN_VALUE;
    private double ownRate = 1.0D;
    private boolean mandomUser;

    MandomEntityTimeline(UUID uuid) {
        this.uuid = uuid;
    }

    UUID uuid() {
        return uuid;
    }

    /** The newest sample; null if there is none, or if the entity is gone. */
    @Nullable
    MandomEntitySnapshot last() {
        return samples.isEmpty() || destroyedAt != Long.MIN_VALUE ? null : samples.getLast().snapshot();
    }

    void add(MandomEntitySnapshot snapshot, double rate, boolean user) {
        MandomEntitySnapshot last = last();
        if (snapshot == last) {
            return;
        }
        if (last != null && snapshot.isAsIn(last)) {
            // Only what it is compared by is new.
            Sample kept = samples.removeLast();
            samples.addLast(new Sample(kept.tick(), last.comparedBy(snapshot.farSample()), kept.ownTime()));
            return;
        }
        ownClock = ownNow(snapshot.tick());
        ownClockTick = snapshot.tick();
        ownRate = rate;
        mandomUser = user;
        MandomEntitySnapshot previous = samples.isEmpty() ? null : samples.getLast().snapshot();
        if (previous != null && (snapshot.farSample() == null || snapshot.farSample() != previous.farSample())) {
            shareChildren(snapshot, previous);
        }
        samples.addLast(new Sample(snapshot.tick(), snapshot, ownClock));
        destroyedAt = Long.MIN_VALUE;
    }

    // Detached saves are read-only. Share unchanged lists, inventory and attachment trees.
    private static void shareChildren(MandomEntitySnapshot snapshot, MandomEntitySnapshot previous) {
        for (String key : snapshot.tag().getAllKeys()) {
            Tag value = snapshot.tag().get(key);
            if ((value instanceof CompoundTag || value instanceof ListTag) && value.equals(previous.tag().get(key))) {
                snapshot.tag().put(key, previous.tag().get(key));
            }
        }
    }

    void markDestroyed(long tick) {
        MandomEntitySnapshot last = last();
        destroyedAt = tick;
        if (last != null && last.kind() == MandomEntitySnapshot.Kind.STILL) {
            samples.addLast(new Sample(tick, null, ownClock));
        }
    }

    boolean destroyedAfter(long tick) {
        return destroyedAt > tick;
    }

    /** The entity at the end of this tick; null if it was not there, or nobody looked at it then. */
    @Nullable
    MandomEntitySnapshot at(long tick) {
        MandomEntitySnapshot found = null;
        for (Sample sample : samples) {
            if (sample.tick() > tick) {
                break;
            }
            MandomEntitySnapshot then = sample.snapshot();
            found = then != null && (then.kind() == MandomEntitySnapshot.Kind.STILL || sample.tick() == tick) ? then : null;
        }
        return found;
    }

    // A cast before the next capture must use the same rate as capture for the interval just elapsed.
    double ownNow(long now) {
        return ownClockTick == Long.MIN_VALUE ? 0.0D : ownClock + (now - ownClockTick) * ownRate;
    }

    @Nullable
    MandomEntitySnapshot atOrBeforeOwn(double ownTime) {
        for (var it = samples.descendingIterator(); it.hasNext();) {
            Sample sample = it.next();
            if (sample.ownTime() <= ownTime + OWN_TIME_EPSILON) {
                return sample.snapshot();
            }
        }
        return null;
    }

    /**
     * Drops what no rewind can ask for any more.
     *
     * @param oldest the first tick that one still can
     * @return whether nothing is left
     */
    boolean prune(long now, long oldest) {
        if (destroyedAt != Long.MIN_VALUE && destroyedAt <= oldest) {
            samples.clear();
        }
        // Keep the last sample at or before the personal cutoff, even through a change of rate.
        double cutoff = mandomUser && destroyedAt == Long.MIN_VALUE
                ? ownNow(now) - MandomRollbackGate.REWIND_TICKS : Double.POSITIVE_INFINITY;
        while (!samples.isEmpty() && samples.getFirst().tick() < oldest) {
            Sample first = samples.removeFirst();
            Sample next = samples.peekFirst();
            boolean stillCounts = first.snapshot() != null && first.snapshot().kind() == MandomEntitySnapshot.Kind.STILL
                    && (next == null || next.tick() > oldest);
            if (stillCounts || first.ownTime() > cutoff || first.ownTime() <= cutoff && next != null && next.ownTime() > cutoff) {
                samples.addFirst(first);
                break;
            }
        }
        return samples.isEmpty();
    }
}
