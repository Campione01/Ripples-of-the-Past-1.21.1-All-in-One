package rotp.core.subsystems.history.session;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import rotp.core.subsystems.history.image.EntityImage;
import rotp.core.subsystems.history.image.TagBytes;

import net.minecraft.resources.ResourceKey;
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
	public record Place(ResourceKey<Level> dimension, long chunk) {}

	public final Map<UUID, EntityImage> marked = new HashMap<>();
	/** Created after the mark and not destroyed since: in a level, or stored with an unloaded chunk. */
	public final Set<UUID> created = new HashSet<>();
	/** In {@link #marked} and destroyed since. */
	public final Set<UUID> destroyed = new HashSet<>();
	/**
	 * In {@link #marked} and gone out of sight with an unloaded chunk. Keep its stored copy if it matched
	 * the mark or contains a protected item.
	 */
	public final Set<UUID> storedAsMarked = new HashSet<>();
	/**
	 * Where a followed entity was when it went out of memory or was destroyed; gone again when it comes back. Kept
	 * only by a session whose rewind has a range: it is how the rewind tells whether an entity it cannot see is its
	 * business.
	 */
	public final Map<UUID, Place> lastPlace = new HashMap<>();
	/** Current values of kept attachments for marked entities that are no longer in memory. */
	public final Map<UUID, TagBytes> keptAttachments = new HashMap<>();

	public void clear() {
		marked.clear();
		created.clear();
		destroyed.clear();
		storedAsMarked.clear();
		lastPlace.clear();
		keptAttachments.clear();
	}
}
