package rotp.core.subsystems.history.session;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.subsystems.history.copy.EntityCopies;
import rotp.core.subsystems.history.image.EntityImage;
import rotp.core.subsystems.history.image.TagBytes;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

/**
 * What a whole-world session knows about entities: the image of each one that existed at the mark, and which have
 * been created or destroyed since. Keyed by UUID, so an entity is followed through chunk unloads and levels.
 */
public final class EntityLedger {
	/** Above zero while a new chunk's generated entities join their level. Server thread only. */
	public static int generated;

	/** What a created entry is counted as against the memory cap. */
	public static final int BYTES_PER_CREATED = 64;
	/** What a last place is counted as against the memory cap. */
	public static final int BYTES_PER_PLACE = 72;

	/** A chunk of a level. */
	public record Place(ResourceKey<Level> dimension, long chunk, long stamp) {}

	/** Beside an image whose data is not enough to bring its entity back: the entity itself. */
	public static final class Living {
		private Entity object;
		private final boolean needed;
		private final boolean neverSaved;
		private boolean killed;

		public Living(Entity object, CompoundTag copy) {
			this.object = object;
			this.needed = EntityCopies.needsObject(copy);
			this.neverSaved = EntityCopies.isNeverSaved(copy);
		}

		/** The same entity came back as another object: from its chunk, from another level, or made by a rewind. */
		public void isNow(Entity joined) {
			object = joined;
		}

		/** @param byDeath and not because its maker or itself ended it */
		void left(boolean byDeath) {
			killed = byDeath;
		}

		/**
		 * The object to put back when the entity was destroyed since; null where a new one does better, and for an entity
		 * the game never saves that was not killed: whoever made it took it away.
		 */
		@Nullable
		public Entity destroyedObject(ResourceKey<Level> dimension) {
			Entity.RemovalReason reason = object.getRemovalReason();
			return needed && (!neverSaved || killed) && reason != null && reason.shouldDestroy()
					&& object.level().dimension().equals(dimension) ? object : null;
		}

		/**
		 * Whether the entity, still in memory, takes the image's state back itself. A dying one does so only if there is
		 * no other way: what its type keeps of the dying is in no data.
		 */
		public boolean takesBackItself(Entity now, ResourceKey<Level> dimension) {
			return now.level().dimension().equals(dimension)
					&& (needed || !(now instanceof LivingEntity creature) || !creature.isDeadOrDying());
		}

		public boolean isNeverSaved() {
			return neverSaved;
		}
	}

	public final Map<UUID, EntityImage> marked = new HashMap<>();
	/** Created after the mark and not destroyed since: in a level, or stored with an unloaded chunk. */
	public final Set<UUID> created = new HashSet<>();
	/** In {@link #marked} and destroyed since. */
	public final Set<UUID> destroyed = new HashSet<>();
	/** By the id it goes on with, the one in {@link #marked} that a creature turned into another kind had then. */
	public final Map<UUID, UUID> turned = new HashMap<>();
	/**
	 * In {@link #marked} and gone out of sight with an unloaded chunk. Keep its stored copy if it matched
	 * the mark or is an item proof against Stands itself.
	 */
	public final Set<UUID> storedAsMarked = new HashSet<>();
	/**
	 * Where a followed entity went out of memory, or was destroyed under a range. A later square may need to
	 * identify the stored copy even when the session replacing it reaches the whole world.
	 */
	public final Map<UUID, Place> lastPlace = new HashMap<>();
	/** At this mark already on disk, and invalidated since without ever loading. */
	public final Map<UUID, Long> displaced = new HashMap<>();
	/** Current values of kept attachments for marked entities that are no longer in memory. */
	public final Map<UUID, TagBytes> keptAttachments = new HashMap<>();
	/** Only for the entities in {@link #marked} whose saved data is not enough. In memory alone. */
	public final Map<UUID, Living> living = new HashMap<>();
	/** In no other set here, and has left a level for another one that it joins next. Kept only by a session of a square. */
	final Set<UUID> betweenLevels = new HashSet<>();

	/** All ids one creature has had since the mark, with the one it had then; its own alone if it never turned. */
	public Set<UUID> idsOf(UUID being) {
		UUID atMark = turned.getOrDefault(being, being);
		Set<UUID> ids = new HashSet<>();
		ids.add(atMark);
		turned.forEach((body, former) -> {
			if (former.equals(atMark)) ids.add(body);
		});
		return ids;
	}

	public void clear() {
		marked.clear();
		created.clear();
		destroyed.clear();
		turned.clear();
		storedAsMarked.clear();
		lastPlace.clear();
		displaced.clear();
		keptAttachments.clear();
		living.clear();
		betweenLevels.clear();
	}
}
