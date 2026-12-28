package rotp.core.api.sinner;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import rotp.core.api.sinner.SinnerQuotas.Kind;
import rotp.core.api.sinner.SinnerQuotas.Quotas;
import rotp.core.init.ModItemDataComponents;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

public final class SinnerSoulLedger {
	private SinnerSoulLedger() {}

	public enum Result {
		CREDITED_KIND, CREDITED_WILDCARD, KIND_FULL, NOT_SINNER, ALREADY_COMPLETE
	}

	public record Row(String id, int have, int need, String name, String crime, String where) {}

	/** Credits a kill to a vessel on the logical server. */
	public static Result credit(ItemStack vessel, LivingEntity victim) {
		Result result = preview(vessel, victim);
		if (result == Result.CREDITED_WILDCARD) {
			addWildcard(vessel, 1);
		}
		else if (result == Result.CREDITED_KIND) {
			Kind kind = SinnerQuotas.current().kindOf(victim.getType()).orElseThrow();
			setKind(vessel, kind.id(), have(read(vessel), kind) + 1);
		}
		return result;
	}

	/** What {@link #credit} would return for this kill, without changing the vessel. */
	public static Result preview(ItemStack vessel, LivingEntity victim) {
		Quotas quotas = SinnerQuotas.current();
		Kind kind = quotas.kindOf(victim.getType()).orElse(null);
		if (kind == null) {
			return Result.NOT_SINNER;
		}
		SinnerSouls souls = read(vessel);
		if (effective(quotas, souls) >= quotas.total()) {
			return Result.ALREADY_COMPLETE;
		}
		if (kind.wildcard()) {
			return Result.CREDITED_WILDCARD;
		}
		return have(souls, kind) >= kind.count() ? Result.KIND_FULL : Result.CREDITED_KIND;
	}

	public static int effective(ItemStack vessel) {
		return effective(SinnerQuotas.current(), read(vessel));
	}

	public static boolean isComplete(ItemStack vessel) {
		Quotas quotas = SinnerQuotas.current();
		return effective(quotas, read(vessel)) >= quotas.total();
	}

	private static int effective(Quotas quotas, SinnerSouls souls) {
		long sum = Math.max(0, souls.wildcard());
		for (Kind kind : quotas.kinds()) {
			if (!kind.wildcard()) {
				sum += have(souls, kind);
			}
		}
		return (int) Math.min(sum, quotas.total());
	}

	public static List<Row> describe(ItemStack vessel) {
		Quotas quotas = SinnerQuotas.current();
		SinnerSouls souls = read(vessel);
		List<Row> rows = new ArrayList<>();
		for (Kind kind : quotas.kinds()) {
			if (!kind.wildcard()) {
				rows.add(row(kind, have(souls, kind), kind.count()));
			}
		}
		rows.add(row(quotas.wildcardKind(), Math.clamp(souls.wildcard(), 0, quotas.total()), quotas.total()));
		return List.copyOf(rows);
	}

	/** Adds wildcard progress on the logical server, bounded by the total quota. */
	public static void addWildcard(ItemStack vessel, int amount) {
		SinnerSouls souls = read(vessel);
		int count = (int) Math.clamp((long) souls.wildcard() + amount, 0, SinnerQuotas.current().total());
		write(vessel, new SinnerSouls(souls.kinds(), count));
	}

	/** Sets a kind's progress on the logical server. Returns false for an unknown kind. */
	public static boolean setKind(ItemStack vessel, String id, int amount) {
		Quotas quotas = SinnerQuotas.current();
		Kind kind = quotas.kind(id).orElse(null);
		if (kind == null) {
			return false;
		}
		SinnerSouls souls = read(vessel);
		if (kind.wildcard()) {
			write(vessel, new SinnerSouls(souls.kinds(), Math.clamp(amount, 0, quotas.total())));
		}
		else {
			Map<String, Integer> counts = new HashMap<>(souls.kinds());
			counts.put(id, Math.clamp(amount, 0, kind.count()));
			write(vessel, new SinnerSouls(counts, souls.wildcard()));
		}
		return true;
	}

	public static void migrateLegacyCount(ItemStack vessel, int legacy) {
		addWildcard(vessel, Math.clamp(legacy, 0, SinnerQuotas.current().total()));
	}

	private static int have(SinnerSouls souls, Kind kind) {
		return Math.clamp(souls.kinds().getOrDefault(kind.id(), 0), 0, kind.count());
	}

	private static Row row(Kind kind, int have, int need) {
		return new Row(kind.id(), have, need, kind.name(), kind.crime(), kind.where());
	}

	private static SinnerSouls read(ItemStack vessel) {
		return vessel.getOrDefault(ModItemDataComponents.SINNER_SOULS.get(), SinnerSouls.EMPTY);
	}

	private static void write(ItemStack vessel, SinnerSouls souls) {
		vessel.set(ModItemDataComponents.SINNER_SOULS.get(), souls);
	}
}
