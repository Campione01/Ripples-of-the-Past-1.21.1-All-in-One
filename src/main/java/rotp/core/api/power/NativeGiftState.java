package rotp.core.api.power;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import org.jetbrains.annotations.ApiStatus;

import net.minecraft.resources.ResourceLocation;

/** What {@link NativeGifts} has put on one being, and what has been lent to it. Server, never saved: what is there gives it anew. */
@ApiStatus.Internal
public final class NativeGiftState {
	/** Not known yet: whatever modifier lies on the being is put right. */
	static final int UNKNOWN = -1;

	final int[] applied = new int[NativeGift.values().length];
	private final int[] withheldTicks = new int[NativeGift.values().length];
	int healingTicks;
	private final Map<Loan, Lent> loans = new HashMap<>();

	private record Loan(ResourceLocation source, NativeGift gift) {}

	private static final class Lent {
		private final int level;
		private int ticksLeft;

		private Lent(int level, int ticksLeft) {
			this.level = level;
			this.ticksLeft = ticksLeft;
		}
	}

	void lend(ResourceLocation source, NativeGift gift, int level, int ticks) {
		loans.put(new Loan(source, gift), new Lent(level, ticks));
	}

	boolean takeBack(ResourceLocation source) {
		return loans.keySet().removeIf(loan -> loan.source().equals(source));
	}

	void withhold(NativeGift gift, int ticks) {
		withheldTicks[gift.ordinal()] = Math.max(withheldTicks[gift.ordinal()], ticks);
	}

	boolean isWithheld(NativeGift gift) {
		return withheldTicks[gift.ordinal()] > 0;
	}

	void tick() {
		for (int i = 0; i < withheldTicks.length; i++) {
			withheldTicks[i] = Math.max(withheldTicks[i] - 1, 0);
		}
		for (Iterator<Lent> iterator = loans.values().iterator(); iterator.hasNext();) {
			if (--iterator.next().ticksLeft <= 0) {
				iterator.remove();
			}
		}
	}

	int lentLevel(NativeGift gift) {
		int highest = 0;
		for (Map.Entry<Loan, Lent> loan : loans.entrySet()) {
			if (loan.getKey().gift() == gift) {
				highest = Math.max(highest, loan.getValue().level);
			}
		}
		return highest;
	}
}
