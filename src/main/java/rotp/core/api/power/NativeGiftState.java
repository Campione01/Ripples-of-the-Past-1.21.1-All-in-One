package rotp.core.api.power;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import org.jetbrains.annotations.ApiStatus;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;

/** What {@link NativeGifts} has put on one being, and what has been lent to it. Server, never saved: what is there gives it anew. */
@ApiStatus.Internal
public final class NativeGiftState {
	/** Not known yet: whatever modifier lies on the being is put right. */
	static final int UNKNOWN = -1;

	final int[] applied = new int[NativeGift.values().length];
	private final int[] withheldTicks = new int[NativeGift.values().length];
	int healingTicks;
	/** 0 when it was not cut ({@link OldSaveEffects}). */
	float healthBeforeLoadingCutIt;
	private final Map<Loan, Lent> loans = new HashMap<>();
	private final Map<ModifierLoan, Lent> modifierLoans = new HashMap<>();

	private record Loan(ResourceLocation source, NativeGift gift) {}

	/** What an effect does to the attributes, lent without the effect. */
	record ModifierLoan(ResourceLocation source, Holder<MobEffect> effect) {}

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

	/** Whether the modifiers have to be put on: they are not there yet, or at another level. */
	boolean lendModifiers(ModifierLoan loan, int level, int ticks) {
		Lent before = modifierLoans.put(loan, new Lent(level, ticks));
		return before == null || before.level != level;
	}

	/** Takes over what another being is lent, for the time that is left there; names the modifiers to be put on, with their level. */
	Map<ModifierLoan, Integer> copyLoans(NativeGiftState other) {
		other.loans.forEach((loan, lent) -> loans.put(loan, new Lent(lent.level, lent.ticksLeft)));
		other.modifierLoans.forEach((loan, lent) -> modifierLoans.put(loan, new Lent(lent.level, lent.ticksLeft)));
		return other.lentModifiers();
	}

	/** The modifiers that are lent at this moment, with their level. */
	Map<ModifierLoan, Integer> lentModifiers() {
		Map<ModifierLoan, Integer> levels = new HashMap<>();
		modifierLoans.forEach((loan, lent) -> levels.put(loan, lent.level));
		return levels;
	}

	/** Nothing is known to lie on the being any more; what is lent and what is withheld stay. */
	void forgetApplied() {
		Arrays.fill(applied, UNKNOWN);
	}

	int lentLevel(Holder<MobEffect> effect) {
		int highest = 0;
		for (Map.Entry<ModifierLoan, Lent> loan : modifierLoans.entrySet()) {
			if (loan.getKey().effect().value() == effect.value()) {
				highest = Math.max(highest, loan.getValue().level);
			}
		}
		return highest;
	}

	/** Forgets the modifiers this source has lent and names them, to be taken off. */
	List<ModifierLoan> takeBackModifiers(ResourceLocation source) {
		List<ModifierLoan> taken = modifierLoans.keySet().stream().filter(loan -> loan.source().equals(source)).toList();
		taken.forEach(modifierLoans::remove);
		return taken;
	}

	/** One tick for the modifiers; names those that have run out, to be taken off. */
	List<ModifierLoan> tickModifiers() {
		if (modifierLoans.isEmpty()) {
			return List.of();
		}
		List<ModifierLoan> over = new ArrayList<>();
		modifierLoans.forEach((loan, lent) -> {
			if (--lent.ticksLeft <= 0) {
				over.add(loan);
			}
		});
		over.forEach(modifierLoans::remove);
		return over;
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
