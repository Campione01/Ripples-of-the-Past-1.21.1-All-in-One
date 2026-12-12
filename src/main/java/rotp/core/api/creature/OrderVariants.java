package rotp.core.api.creature;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * How an order picker shows variants ({@link CreatureOrderType.Builder#variantOf}): an order and its variants make one
 * entry under the parent's name, and a selector picks the member; each member keeps its own id, parameter and timing
 * when it is given. The Followers panels, the Order ability's panel and Gold Experience's birth slot all go through
 * here. No client classes, so a game test checks the rules.
 */
public final class OrderVariants {
	/** A time is picked in steps of this many ticks (5 seconds). */
	public static final int TICKS_STEP = 100;

	private OrderVariants() {}

	/**
	 * One picker entry: {@code id} names it (the parent, whose name it shows), {@code members} are the orders it holds in
	 * selector order, the parent first when it is among them.
	 */
	public record Entry(ResourceLocation id, List<ResourceLocation> members) {
		public Entry {
			members = List.copyOf(members);
			if (members.isEmpty()) {
				throw new IllegalArgumentException("An order picker entry needs a member");
			}
		}

		/** Whether it shows a variant selector (a parent with variants, or variants without their parent). */
		public boolean grouped() {
			return members.size() > 1 || !members.get(0).equals(id);
		}

		/** The member it starts on: the parent when present, else the first variant. */
		public ResourceLocation first() {
			return members.get(0);
		}
	}

	/** The entry an order goes under: its parent when that is a registered order, else its own. */
	public static ResourceLocation entryOf(ResourceLocation orderId) {
		CreatureOrderType type = CreatureOrders.type(orderId);
		ResourceLocation parent = type != null ? type.variantOf() : null;
		return parent != null && CreatureOrders.type(parent) != null ? parent : orderId;
	}

	/** The orders as picker entries, in the order the first member of each comes in; repeats count once. */
	public static List<Entry> group(Collection<ResourceLocation> orderIds) {
		Map<ResourceLocation, List<ResourceLocation>> entries = new LinkedHashMap<>();
		for (ResourceLocation id : orderIds) {
			List<ResourceLocation> members = entries.computeIfAbsent(entryOf(id), key -> new ArrayList<>());
			if (members.contains(id)) {
				continue;
			}
			// the parent leads its entry whatever the list's order
			if (id.equals(entryOf(id))) {
				members.add(0, id);
			}
			else {
				members.add(id);
			}
		}
		List<Entry> grouped = new ArrayList<>(entries.size());
		entries.forEach((id, members) -> grouped.add(new Entry(id, members)));
		return grouped;
	}

	/** The entries a picker can fill: each keeps the members it can fill, and one that keeps none is left out. */
	public static List<Entry> fillable(Collection<ResourceLocation> orderIds, Predicate<CreatureOrderType> canFill) {
		List<Entry> fillable = new ArrayList<>();
		for (Entry entry : group(orderIds)) {
			List<ResourceLocation> members = entry.members().stream().filter(id -> {
				CreatureOrderType type = CreatureOrders.type(id);
				return type != null && canFill.test(type);
			}).toList();
			if (!members.isEmpty()) {
				fillable.add(new Entry(entry.id(), members));
			}
		}
		return fillable;
	}

	/**
	 * Whether a Followers panel can supply the order's parameter: none, a target, a place (where its owner stands), a
	 * stance or a named mode, or a time when the panel knows the order's longest ({@code maxTicks} above 0).
	 */
	public static boolean panelCanFill(CreatureOrderType type, int maxTicks) {
		return panelCanFill(type, maxTicks, false);
	}

	@ApiStatus.Internal
	public static boolean panelCanFill(CreatureOrderType type, int maxTicks, boolean offersAimedPlaces) {
		return switch (type.param()) {
			case NONE, OPTIONAL_ENTITY, OPTIONAL_POSITION, ENTITY, POSITION -> true;
			case MODE -> type.id().equals(CoreOrders.STANCE.getId()) || !type.modes().isEmpty();
			case TICKS -> maxTicks > 0;
			case HIDING_PLACE -> offersAimedPlaces;
		};
	}

	/** The entries a lifeform may be born with (Gold Experience's birth slot): only members whose timing allows birth. */
	public static List<Entry> atBirth(Collection<ResourceLocation> orderIds) {
		return fillable(orderIds, type -> type.timing().atBirth());
	}

	/** The entry of these that holds this order, or null. */
	@Nullable
	public static Entry entryHolding(List<Entry> entries, ResourceLocation orderId) {
		for (Entry entry : entries) {
			if (entry.members().contains(orderId)) {
				return entry;
			}
		}
		return null;
	}

	/** The selector's short name of a member: {@code <namespace>.order.<path>.variant}. */
	public static String variantKey(CreatureOrderType type) {
		return type.translationKey() + ".variant";
	}

	/** The time a picker starts on: a third of the longest, in whole steps, at least one step (or the longest if shorter). */
	public static int defaultTicks(int maxTicks) {
		return Math.max(Math.min(TICKS_STEP, maxTicks), maxTicks / 3 / TICKS_STEP * TICKS_STEP);
	}

	/** The time at this share of a slider (0 to 1): whole steps from one step up to the longest. */
	public static int ticksAt(double share, int maxTicks) {
		int ticks = (int) Math.round(Mth.clamp(share, 0.0D, 1.0D) * maxTicks / TICKS_STEP) * TICKS_STEP;
		return Mth.clamp(ticks, Math.min(TICKS_STEP, maxTicks), maxTicks);
	}

	/** Where a time sits on a slider (0 to 1). */
	public static double shareOf(int ticks, int maxTicks) {
		return maxTicks <= 0 ? 0.0D : Mth.clamp((double) ticks / maxTicks, 0.0D, 1.0D);
	}
}
