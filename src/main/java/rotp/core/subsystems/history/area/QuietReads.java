package rotp.core.subsystems.history.area;

import java.util.function.LongConsumer;
import java.util.function.LongPredicate;

import it.unimi.dsi.fastutil.HashCommon;
import it.unimi.dsi.fastutil.longs.LongSet;

/**
 * Reads what blocks around a player hold although they have reported nothing: one that ticks may hold something else all
 * the same, as a furnace burns without a word. They take turns, and where reading them makes the beats slow, they wait
 * longer for theirs.
 */
final class QuietReads {
	/** About how many that tick are read in a beat, and how many that do not. */
	private static final int MACHINES_READ = 64;
	private static final int STORES_READ = 16;
	/** After so long no more of them are read in a beat. */
	private static final long MOST_NANOS = Trail.SLOW_NANOS;
	/** A beat to which they add no more than this is not slow because of them. */
	private static final long SMALL_PART_NANOS = MOST_NANOS / 4;
	private static final int LONGEST_WAIT = 16;

	/** How many blocks hold something and tick, and how many hold something and do not, as counted in the last beat. */
	private int machines;
	private int stores;
	private int beat;
	/** How many times as long as usual each waits for its turn. */
	private int wait = 1;
	private int machineTurns;
	private int storeTurns;
	private long nanos;

	void begin() {
		beat++;
		machineTurns = 1 + machines * wait / MACHINES_READ;
		storeTurns = 1 + stores * wait / STORES_READ;
		machines = 0;
		stores = 0;
		nanos = 0L;
	}

	/** Reads those whose turn it is, as long as there is time. */
	void read(LongSet known, LongPredicate ticks, LongConsumer read) {
		long start = System.nanoTime();
		long before = nanos;
		for (long pos : known.toLongArray()) {
			if (isTurnOf(pos, ticks.test(pos) ? machineTurns : storeTurns)) {
				if (nanos > MOST_NANOS) {
					return;
				}
				read.accept(pos);
				nanos = before + System.nanoTime() - start;
			}
		}
	}

	private boolean isTurnOf(long pos, int turns) {
		return Long.remainderUnsigned(HashCommon.mix(pos), turns) == beat % turns;
	}

	void count(int machines, int stores) {
		this.machines += machines;
		this.stores += stores;
	}

	/** @param beatNanos how long the beat took, with everything else in it */
	void end(long beatNanos) {
		if (beatNanos > Trail.SLOW_NANOS && nanos > SMALL_PART_NANOS) {
			wait = Math.min(wait * 2, LONGEST_WAIT);
		}
		else if (beatNanos + nanos < Trail.SLOW_NANOS) {
			wait = Math.max(wait / 2, 1);
		}
	}
}
