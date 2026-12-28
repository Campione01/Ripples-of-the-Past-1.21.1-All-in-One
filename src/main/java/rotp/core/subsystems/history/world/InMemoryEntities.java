package rotp.core.subsystems.history.world;

import java.util.UUID;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import rotp.core.mixin.history.PersistentEntitySectionManagerHistoryAccessor;
import rotp.core.mixin.history.ServerLevelHistoryAccessor;

import net.minecraft.server.MinecraftServer;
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

	/** The entity with this UUID, in whatever level it is; null if none is in memory. */
	@Nullable
	public static Entity find(MinecraftServer server, UUID uuid) {
		Entity[] found = new Entity[1];
		for (ServerLevel level : server.getAllLevels()) {
			// most of those asked for are gone
			if (((ServerLevelHistoryAccessor) level).jojo_ripples$entityManager().isLoaded(uuid)) {
				forEach(level, entity -> {
					if (!entity.isRemoved() && entity.getUUID().equals(uuid)) {
						found[0] = entity;
					}
				});
			}
		}
		return found[0];
	}

	public static int count(ServerLevel level) {
		int[] count = new int[1];
		forEach(level, entity -> count[0]++);
		return count[0];
	}
}
