package rotp.core.subsystems.soul;

import java.util.Arrays;

/**
 * Counts the particles an emitter has alive, from the tick each was emitted and its fixed lifetime, so that the count is
 * kept where they are emitted: particles may tick on other threads (AsyncParticles) and are never asked. A particle of
 * lifetime L emitted at tick T counts through T + L: vanilla removes it as its age passes L (Particle.tick), in the
 * particle tick where the one emitted in its place at T + L + 1 joins the engine, whether both were emitted as the
 * entities tick or at the client tick's end.
 */
public final class SoulParticleBudget {
	private static final int SLOTS = 64;

	private final int cap;
	private final int[] expiring = new int[SLOTS];
	private long prunedTo = Long.MIN_VALUE;
	private int live;

	public SoulParticleBudget(int cap) {
		this.cap = cap;
	}

	/** Whether another particle may be emitted at {@code tick}. */
	public boolean hasRoom(long tick) {
		prune(tick);
		return live < cap;
	}

	/** Counts a particle emitted at {@code tick} that lives {@code lifetime} ticks (1 to 62). */
	public void add(long tick, int lifetime) {
		prune(tick);
		if (lifetime <= 0) {
			return;
		}
		expiring[(int) ((tick + Math.min(lifetime, SLOTS - 2) + 1) & (SLOTS - 1))]++;
		live++;
	}

	public int live(long tick) {
		prune(tick);
		return live;
	}

	private void prune(long tick) {
		if (prunedTo == Long.MIN_VALUE || tick < prunedTo || tick - prunedTo >= SLOTS) {
			if (prunedTo != Long.MIN_VALUE && tick != prunedTo) {
				Arrays.fill(expiring, 0);
				live = 0;
			}
			prunedTo = tick;
			return;
		}
		while (prunedTo < tick) {
			prunedTo++;
			int slot = (int) (prunedTo & (SLOTS - 1));
			live -= expiring[slot];
			expiring[slot] = 0;
		}
	}
}
