package rotp.addons.twoh.realm;

import rotp.addons.twoh.TwohRealm.CopySettings;

/** Shared by all Reality Copy work on one server tick. Waiting on the cast or on chunks consumes no slice. */
final class RealmCopyBudget {
    private int remainingCells;
    private long remainingNanos;

    RealmCopyBudget(CopySettings settings) {
        remainingCells = settings.blocksPerTick();
        remainingNanos = (long) (settings.millisPerTick() * 1_000_000);
    }

    Slice slice(int remainingJobs) {
        if (remainingCells <= 0 || remainingNanos <= 0) return null;
        long now = System.nanoTime();
        return new Slice(Math.ceilDiv(remainingCells, remainingJobs), now,
                now + Math.ceilDiv(remainingNanos, remainingJobs));
    }

    void charge(Slice slice, int cells) {
        remainingCells -= cells;
        remainingNanos -= System.nanoTime() - slice.started();
    }

    record Slice(int cells, long started, long deadline) {}
}
