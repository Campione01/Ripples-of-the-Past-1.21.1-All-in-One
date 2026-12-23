package rotp.core.mixin.history;

import java.util.function.Consumer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;

/** Entities in memory that the level does not show (their chunk is not accessible) are reached through the sections. */
@Mixin(PersistentEntitySectionManager.class)
public interface PersistentEntitySectionManagerHistoryAccessor<T extends EntityAccess> {
	@Accessor("sectionStorage")
	EntitySectionStorage<T> jojo_ripples$sectionStorage();

	/** Hands a chunk's entities to the disk now; false while they are still being read from there. */
	@Invoker("storeChunkSections")
	boolean jojo_ripples$storeChunkSections(long chunk, Consumer<T> stored);
}
