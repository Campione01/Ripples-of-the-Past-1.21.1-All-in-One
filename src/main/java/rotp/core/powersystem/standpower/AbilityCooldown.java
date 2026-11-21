package rotp.core.powersystem.standpower;

record AbilityCooldown(int remainingTicks, int totalTicks, int serverTailTicks) {
	static AbilityCooldown restore(int remainingTicks, int totalTicks, int serverTailTicks) {
		int remaining = Math.max(remainingTicks, 0);
		return new AbilityCooldown(remaining, Math.max(totalTicks, remaining),
				Math.max(0, Math.min(serverTailTicks, remaining)));
	}

	static AbilityCooldown startWithServerTail(int baseTicks, int tailTicks) {
		int base = Math.max(baseTicks, 0);
		int tail = Math.max(0, Math.min(tailTicks, Integer.MAX_VALUE - base));
		int total = base + tail;
		return new AbilityCooldown(total, total, tail);
	}

	boolean isServerTail() {
		return serverTailTicks > 0 && remainingTicks == serverTailTicks;
	}

	AbilityCooldown tick(int baseSteps) {
		if (isServerTail()) {
			return new AbilityCooldown(remainingTicks - 1, totalTicks, serverTailTicks - 1);
		}
		// A rate-adjusted step that reaches the end of the base cannot spend any of the tail.
		return baseSteps == 0 ? this
				: new AbilityCooldown(Math.max(remainingTicks - baseSteps, serverTailTicks), totalTicks, serverTailTicks);
	}
}
