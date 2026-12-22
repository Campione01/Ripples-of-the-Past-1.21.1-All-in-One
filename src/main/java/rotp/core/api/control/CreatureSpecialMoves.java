package rotp.core.api.control;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Mob;

final class CreatureSpecialMoves {
	/** The one asked first is at the front. */
	private static final List<Entry> ENTRIES = new CopyOnWriteArrayList<>();

	private record Entry(ResourceLocation id, Predicate<Mob> bodies, CreatureSpecialMove move) {}

	private CreatureSpecialMoves() {}

	static synchronized void register(ResourceLocation id, Predicate<Mob> bodies, CreatureSpecialMove move) {
		if (ENTRIES.stream().anyMatch(entry -> entry.id.equals(id))) {
			throw new IllegalStateException("A creature move is already registered as " + id);
		}
		ENTRIES.addFirst(new Entry(id, bodies, move));
	}

	@Nullable
	static CreatureSpecialMove of(Mob body) {
		for (Entry entry : ENTRIES) {
			if (entry.bodies.test(body)) {
				return entry.move;
			}
		}
		return null;
	}
}
