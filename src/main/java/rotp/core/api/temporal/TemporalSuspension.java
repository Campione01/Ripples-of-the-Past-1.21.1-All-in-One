package rotp.core.api.temporal;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/** One fully charged activation, independent of the native active segments it owns. */
public final class TemporalSuspension {
    private static final AtomicLong SESSION_IDS = new AtomicLong();

    public enum Phase { OPENING, ACTIVE, SUSPENDED, ENDING, IDLE }

    public enum Action { BASE, TEMP_CANCEL, SWIFT, FINAL_CANCEL }

    public record Settings(int maxSuspensions, int openerTicks, List<Integer> holdWindowTicks,
            List<Integer> extraCooldownTicks) {
        public Settings {
            holdWindowTicks = List.copyOf(holdWindowTicks);
            extraCooldownTicks = List.copyOf(extraCooldownTicks);
            if (maxSuspensions < 0 || openerTicks < 0 || maxSuspensions > holdWindowTicks.size()
                    || maxSuspensions > extraCooldownTicks.size()
                    || holdWindowTicks.stream().anyMatch(window -> window <= 0)
                    || extraCooldownTicks.stream().anyMatch(extra -> extra < 0)) {
                throw new IllegalArgumentException("Invalid temporal suspension settings");
            }
        }
    }

    public record Snapshot(long sessionId, int revision, int segmentOrdinal, Phase phase, long serverGameTick,
            int holdWindowTotalTicks, int holdTicksRemaining, int storedDurationTicks, int activeDurationTicksRemaining,
            int suspensionsUsed, int maxSuspensions, Action normalAction, Action variationAction,
            int openerTotalTicks, int openerTicksRemaining) {
        public int openerElapsedTicks() {
            return openerTotalTicks - openerTicksRemaining;
        }

        public boolean isOpeningLocked(Action action) {
            return phase == Phase.OPENING && action == Action.TEMP_CANCEL;
        }
    }

    private final long sessionId = SESSION_IDS.incrementAndGet();
    private final Settings settings;
    private final long openingDeadline;
    private int revision = 1;
    private int segmentOrdinal = 1;
    private int suspensionsUsed;
    private int usedTicks;
    private int storedDurationTicks;
    private int surchargeTicks;
    private long holdDeadline;
    private boolean suspended;
    private boolean ending;
    private boolean finished;

    public TemporalSuspension(Settings settings, long startedAt) {
        this.settings = settings;
        openingDeadline = startedAt + settings.openerTicks();
    }

    public Phase phase(long now) {
        if (finished) return Phase.IDLE;
        if (ending) return Phase.ENDING;
        if (suspended) return Phase.SUSPENDED;
        if (segmentOrdinal == 1 && now < openingDeadline) return Phase.OPENING;
        return Phase.ACTIVE;
    }

    public boolean canSuspend(long now) {
        return phase(now) == Phase.ACTIVE && suspensionsUsed < settings.maxSuspensions();
    }

    public boolean suspend(long now, int used, int remaining) {
        if (remaining <= 0 || !canSuspend(now)) {
            return false;
        }
        usedTicks = addTicks(usedTicks, Math.max(used, 0));
        storedDurationTicks = remaining;
        holdDeadline = now + settings.holdWindowTicks().get(suspensionsUsed);
        surchargeTicks = addTicks(surchargeTicks, settings.extraCooldownTicks().get(suspensionsUsed));
        suspensionsUsed++;
        revision++;
        suspended = true;
        return true;
    }

    /** Preserve the remaining hold for one world tick without changing the stored segment or its revision. */
    public boolean holdPausedTick() {
        if (!suspended || finished) return false;
        holdDeadline++;
        return true;
    }

    public boolean canResume(long now) {
        return suspended && !finished && now < holdDeadline;
    }

    public boolean resume(long now) {
        if (!canResume(now)) {
            return false;
        }
        suspended = false;
        storedDurationTicks = 0;
        segmentOrdinal++;
        revision++;
        return true;
    }

    public boolean expired(long now) {
        return suspended && !finished && now >= holdDeadline;
    }

    public boolean beginEnding() {
        if (finished || ending || suspended) {
            return false;
        }
        ending = true;
        revision++;
        return true;
    }

    public boolean finish(int currentSegmentUsed) {
        if (finished) {
            return false;
        }
        if (!suspended) {
            usedTicks = addTicks(usedTicks, Math.max(currentSegmentUsed, 0));
        }
        suspended = false;
        storedDurationTicks = 0;
        finished = true;
        revision++;
        return true;
    }

    public int usedTicks() {
        return usedTicks;
    }

    public int segmentOrdinal() {
        return segmentOrdinal;
    }

    public int storedDurationTicks() {
        return storedDurationTicks;
    }

    public int surchargeTicks() {
        return surchargeTicks;
    }

    public Snapshot snapshot(long now, int activeRemaining) {
        Phase phase = phase(now);
        Action normal = switch (phase) {
            case IDLE -> Action.BASE;
            case SUSPENDED -> Action.SWIFT;
            case OPENING, ACTIVE, ENDING -> Action.FINAL_CANCEL;
        };
        Action variation = switch (phase) {
            case IDLE -> Action.BASE;
            case OPENING, ACTIVE -> suspensionsUsed < settings.maxSuspensions() ? Action.TEMP_CANCEL : Action.FINAL_CANCEL;
            case SUSPENDED, ENDING -> Action.FINAL_CANCEL;
        };
        int holdTotal = suspended ? settings.holdWindowTicks().get(suspensionsUsed - 1) : 0;
        int holdLeft = suspended ? (int) Math.max(0L, holdDeadline - now) : 0;
        int openerLeft = phase == Phase.OPENING ? (int) (openingDeadline - now) : 0;
        int visibleRevision = revision + (settings.openerTicks() > 0 && now >= openingDeadline ? 1 : 0);
        return new Snapshot(sessionId, visibleRevision, segmentOrdinal, phase, now, holdTotal, holdLeft, storedDurationTicks,
                phase == Phase.SUSPENDED || phase == Phase.IDLE ? 0 : Math.max(activeRemaining, 0),
                suspensionsUsed, settings.maxSuspensions(), normal, variation, settings.openerTicks(), openerLeft);
    }

    /** Applies the suspension surcharge after all native ability cooldown scaling. */
    public static int settledCooldown(int tunedTicks, int surchargeTicks, boolean enabled) {
        return enabled ? addTicks(Math.max(tunedTicks, 0), Math.max(surchargeTicks, 0)) : 0;
    }

    private static int addTicks(int first, int second) {
        return (int) Math.min((long) first + second, Integer.MAX_VALUE);
    }
}
