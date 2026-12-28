package rotp.core.subsystems.history.image;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

import net.minecraft.nbt.CompoundTag;

/**
 * Saved data that names an item nobody holds: one that is elsewhere, was somewhere, or may come. Whoever counts what is in
 * saved data goes through it by {@link #heldIn}. Others add to it by {@link rotp.core.api.history.WorldCopies#nameShownItems}.
 */
public final class ShownItems {
	private static final Predicate<CompoundTag> ALWAYS = holder -> true;
	/** Names of entries and ids of types, each with what the data must be that the entry stands in or that has the id. */
	private static final Map<String, Predicate<CompoundTag>> NAMES = new ConcurrentHashMap<>();

	static {
		// a trader's offers
		add("Offers", ALWAYS);
		// the bow an arrow came from: every projectile saves whether it has left its shooter
		add("weapon", holder -> holder.contains("HasBeenShot"));
		// the prize a vault shows, and the key it takes; what it is about to give out lies in the server data
		List.of("shared_data", "config").forEach(name -> add(name, holder -> holder.contains("server_data")));
		// what a spawner will make, with all it will have
		List.of("SpawnData", "SpawnPotentials", "spawn_data", "spawn_potentials").forEach(name -> add(name, ALWAYS));
		add("minecraft:item_display", ALWAYS);
		// the arrow somebody has the virus from
		add("StandArrowItem", ALWAYS);
		// what fell out of the blocks a rock was made of, and out of those that are about to be whole again
		List.of("RockBlocks", "FixBlocks").forEach(name -> add(name, ALWAYS));
	}

	private ShownItems() {}

	/** On any thread. */
	public static void add(String name, Predicate<CompoundTag> inside) {
		if (name.isBlank()) {
			throw new IllegalArgumentException("The name of an entry or type is blank");
		}
		NAMES.merge(name, inside, Predicate::or);
	}

	public static void add(String name) {
		add(name, ALWAYS);
	}

	/** The names of the entries in which something can be held: none for a being or a block that only shows items. */
	public static List<String> heldIn(CompoundTag saved) {
		if (isPicture(saved)) {
			return List.of();
		}
		List<String> names = new ArrayList<>(saved.getAllKeys());
		names.removeIf(name -> isShown(name, saved));
		return names;
	}

	/** Whether it is the data of a being or a block that only shows items. */
	static boolean isPicture(CompoundTag saved) {
		return isShown(saved.getString("id"), saved);
	}

	private static boolean isShown(String name, CompoundTag holder) {
		Predicate<CompoundTag> inside = NAMES.get(name);
		return inside != null && inside.test(holder);
	}
}
