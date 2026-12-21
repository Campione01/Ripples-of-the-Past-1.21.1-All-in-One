package rotp.core.api.entity;

import java.lang.ref.WeakReference;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

import org.jetbrains.annotations.ApiStatus;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import rotp.core.core.JojoMod;

/** Supplement to EntitySectionStorage for tracked bodies reaching outside their section's query margins. */
@ApiStatus.Internal
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class OversizedTargets {
	private OversizedTargets() {}

	// The integrated server and client share this map. A value must not retain its own level through an entity.
	private static final Map<Level, List<WeakReference<Entity>>> BY_LEVEL =
			Collections.synchronizedMap(new WeakHashMap<>());

	public interface Tracking {
		void jojo_ripples$setTargetTracked(boolean tracked);
		void jojo_ripples$refreshTargetBounds();
	}

	// A raw position update can move the storage section without replacing the box.
	@SubscribeEvent
	public static void onSectionChange(EntityEvent.EnteringSection event) {
		((Tracking) event.getEntity()).jojo_ripples$refreshTargetBounds();
	}

	@SubscribeEvent
	public static void onLevelUnload(LevelEvent.Unload event) {
		BY_LEVEL.remove(event.getLevel());
	}

	public static boolean update(Entity entity, boolean tracked, boolean indexed) {
		boolean needed = tracked && outsideSearchMargins(entity) && !entity.isMultipartEntity();
		if (needed != indexed) {
			if (needed) {
				BY_LEVEL.computeIfAbsent(entity.level(), level -> new CopyOnWriteArrayList<>())
						.add(new WeakReference<>(entity));
			}
			else {
				var entries = BY_LEVEL.get(entity.level());
				if (entries != null) entries.removeIf(ref -> ref.refersTo(entity) || ref.refersTo(null));
			}
		}
		return needed;
	}

	private static boolean outsideSearchMargins(Entity entity) {
		// The vanilla query expands 2 horizontally, 4 down and 0 up. Invert those distances
		// around the section containing the anchor to get the volume it always covers.
		int x = entity.getBlockX() & ~15;
		int y = entity.getBlockY() & ~15;
		int z = entity.getBlockZ() & ~15;
		AABB box = entity.getBoundingBox();
		return box.minX < x - 2 || box.maxX > x + 18
				|| box.minZ < z - 2 || box.maxZ > z + 18
				|| box.minY < y || box.maxY > y + 20;
	}

	static void collect(Level level, AABB box, Consumer<Entity> add) {
		var entries = BY_LEVEL.get(level);
		if (entries == null) return;
		for (var ref : entries) {
			Entity target = ref.get();
			if (target != null && target.level() == level && target.getBoundingBox().intersects(box)) {
				add.accept(target);
			}
		}
	}
}
