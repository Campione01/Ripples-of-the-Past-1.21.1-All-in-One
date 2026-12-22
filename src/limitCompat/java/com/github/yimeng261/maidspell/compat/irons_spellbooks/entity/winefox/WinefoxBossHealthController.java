package com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.winefox;

import net.minecraft.util.Mth;

/** Test-only call shapes: the cap, the hit interval and the guard against repeated high damage. */
public final class WinefoxBossHealthController {
	private static final int INTERVAL = 6;
	private static final int GUARD = 40;

	private WinefoxBossHealthController() {}

	public enum Cause { DAMAGE, EXTERNAL_UNKNOWN }

	public static void withCause(MagicalWinefoxBossEntity boss, Cause cause, Runnable action) {
		Cause outer = boss.cause;
		boss.cause = cause;
		try {
			action.run();
		}
		finally {
			boss.cause = outer;
		}
	}

	public static void write(MagicalWinefoxBossEntity boss, float requested) {
		Cause cause = boss.cause;
		float previous = boss.record;
		float health = Float.isFinite(requested) ? Mth.clamp(requested, 0, MagicalWinefoxBossEntity.MAX) : MagicalWinefoxBossEntity.MAX;
		if (health < previous) {
			if (cause == Cause.EXTERNAL_UNKNOWN
					&& (boss.state != MagicalWinefoxBossEntity.State.COMBAT || boss.isTransitioning())) return;
			if (isWithinHitInterval(boss)) return;
			float booked = Math.min(previous - health, MagicalWinefoxBossEntity.MAX * 0.08F);
			if (boss.lastHit != Integer.MIN_VALUE && boss.tickCount - boss.lastHit < GUARD) booked *= 0.5F;
			health = Math.max(0, previous - booked);
		}
		restore(boss, health, previous, cause);
	}

	public static boolean wouldBlockHitInterval(MagicalWinefoxBossEntity boss) { return isWithinHitInterval(boss); }

	private static boolean isWithinHitInterval(MagicalWinefoxBossEntity boss) {
		return boss.lastHit != Integer.MIN_VALUE && boss.tickCount - boss.lastHit < INTERVAL;
	}

	private static void restore(MagicalWinefoxBossEntity boss, float health, float previous, Cause cause) {
		boss.record = health;
		if (health < previous) boss.lastHit = boss.tickCount;
	}
}
