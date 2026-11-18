package rotp.core.subsystems.history.world;

import java.util.function.Consumer;

import rotp.core.mixin.history.PersistentEntitySectionManagerHistoryAccessor;
import rotp.core.mixin.history.ServerLevelHistoryAccessor;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;

/**
 * Every entity a level holds in memory, the ones it does not show included: an entity whose chunk is not accessible
 * waits in its section until the chunk is stored, and its UUID is taken meanwhile.
 */
public final class InMemoryEntities {
	private InMemoryEntities() {}

	public static void forEach(ServerLevel level, Consumer<Entity> action) {
		PersistentEntitySectionManager<Entity> manager = ((ServerLevelHistoryAccessor) level).jojo_ripples$entityManager();
		@SuppressWarnings("unchecked")
		EntitySectionStorage<Entity> sections =
				((PersistentEntitySectionManagerHistoryAccessor<Entity>) manager).jojo_ripples$sectionStorage();
		for (long chunk : sections.getAllChunksWithExistingSections()) {
			sections.getExistingSectionsInChunk(chunk).forEach(section -> section.getEntities().forEach(action));
		}
	}

	/** The entities a level holds in memory in one chunk. */
	public static void forEachInChunk(ServerLevel level, long chunk, Consumer<Entity> action) {
		PersistentEntitySectionManager<Entity> manager = ((ServerLevelHistoryAccessor) level).jojo_ripples$entityManager();
		@SuppressWarnings("unchecked")
		EntitySectionStorage<Entity> sections =
				((PersistentEntitySectionManagerHistoryAccessor<Entity>) manager).jojo_ripples$sectionStorage();
		// copied first: the action may be the reason an entity leaves its section
		sections.getExistingSectionsInChunk(chunk).flatMap(section -> section.getEntities()).toList().forEach(action);
	}

	public static int count(ServerLevel level) {
		int[] count = new int[1];
		forEach(level, entity -> count[0]++);
		return count[0];
	}
}
