package rotp.core.subsystems.history.image;

import java.util.UUID;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.core.core.JojoMod;
import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;

/**
 * Entities to and from their saved form, as the world-history service keeps them.
 */
public final class EntityImages {
	private static final Logger LOGGER = LogUtils.getLogger();

	/** Entity types the service never samples, restores or removes. */
	public static final TagKey<EntityType<?>> EXEMPT = TagKey.create(Registries.ENTITY_TYPE, JojoMod.resLoc("history_exempt"));

	/**
	 * In an entity's persistent data: the rewind that created this copy. A copy of the same entity that was left in an
	 * unloaded chunk carries another number or none, which is how it is told apart when its chunk loads.
	 */
	public static final String STAMP = "jojo_ripples:history_epoch";
	private static final String PERSISTENT = "NeoForgeData";

	private EntityImages() {}

	/**
	 * Whether the service handles the entity as saved data. Players have their own path; a Stand is a manifestation
	 * of its user and is summoned again, never loaded.
	 */
	public static boolean concerns(Entity entity) {
		return !(entity instanceof Player) && !(entity instanceof StandEntity) && !entity.getType().is(EXEMPT);
	}

	/** The entity's saved data with its type id and without its passengers; null for a type the game does not save. */
	@Nullable
	public static CompoundTag save(Entity entity) {
		try {
			return saveOrThrow(entity);
		}
		catch (RuntimeException exception) {
			LOGGER.warn("World history: {} could not be saved and is left out", entity.getEncodeId(), exception);
			return null;
		}
	}

	/** {@link #save} for a caller who asks so often that a log line for each failure would be too many. */
	@Nullable
	public static CompoundTag saveOrThrow(Entity entity) {
		String id = entity.getEncodeId();
		if (id == null) {
			return null;
		}
		CompoundTag tag = new CompoundTag();
		tag.putString("id", id);
		entity.saveWithoutId(tag);
		tag.remove("Passengers");
		return tag;
	}

	/** A player's saved data without what a rewind leaves alone: the mount (an entity of its own) and the recipes. */
	public static CompoundTag savePlayer(ServerPlayer player) {
		CompoundTag tag = player.saveWithoutId(new CompoundTag());
		tag.remove("RootVehicle");
		tag.remove("recipeBook");
		return tag;
	}

	public static EntityImage image(Entity entity, CompoundTag saved) {
		Entity vehicle = entity.getVehicle();
		return new EntityImage(TagBytes.of(saved), entity.level().dimension(), vehicle != null ? vehicle.getUUID() : null,
				entity.chunkPosition().toLong());
	}

	@Nullable
	public static EntityImage image(Entity entity) {
		CompoundTag saved = entity instanceof ServerPlayer player ? savePlayer(player) : save(entity);
		return saved != null ? image(entity, saved) : null;
	}

	/** The stamp in saved data, or -1. */
	public static long stampOf(CompoundTag saved) {
		if (saved.contains(PERSISTENT, Tag.TAG_COMPOUND)) {
			CompoundTag persistent = saved.getCompound(PERSISTENT);
			if (persistent.contains(STAMP, Tag.TAG_LONG)) {
				return persistent.getLong(STAMP);
			}
		}
		return -1L;
	}

	/** Whether saved data and an image are the same entity state. The stamp is not part of the state. */
	public static boolean same(EntityImage image, EntityImage current, CompoundTag currentSaved) {
		if (!image.dimension().equals(current.dimension())) {
			return false;
		}
		if (image.data().sameBytes(current.data())) {
			return true;
		}
		CompoundTag marked = image.data().decode();
		boolean markedStamped = stampOf(marked) >= 0L;
		boolean currentStamped = stampOf(currentSaved) >= 0L;
		if (!markedStamped && !currentStamped) {
			return marked.equals(currentSaved);
		}
		return withoutStamp(marked).equals(withoutStamp(currentSaved.copy()));
	}

	private static CompoundTag withoutStamp(CompoundTag saved) {
		if (saved.contains(PERSISTENT, Tag.TAG_COMPOUND)) {
			CompoundTag persistent = saved.getCompound(PERSISTENT);
			persistent.remove(STAMP);
			if (persistent.isEmpty()) {
				saved.remove(PERSISTENT);
			}
		}
		return saved;
	}

	/**
	 * A new entity from an image, not yet in its level; null if its level or type is gone.
	 *
	 * @param epoch the rewind that creates it, stamped on it; below zero to leave the image's own stamp
	 */
	@Nullable
	public static Entity create(EntityImage image, MinecraftServer server, long epoch, @Nullable EntityImage current,
			@Nullable TagBytes lastKeptAttachments) {
		ServerLevel level = server.getLevel(image.dimension());
		if (level == null) {
			return null;
		}
		CompoundTag saved = image.data().decode();
		if (epoch >= 0L) {
			CompoundTag present = current != null ? current.data().decode() : null;
			StandProofHistory.restoreSlots(saved, present != null ? present : new CompoundTag(), level.registryAccess());
			AttachmentHistory.keepEntityData(saved, present, lastKeptAttachments);
		}
		Entity entity = EntityType.loadEntityRecursive(saved, level, loaded -> loaded);
		if (entity != null && epoch >= 0L) {
			entity.getPersistentData().putLong(STAMP, epoch);
		}
		return entity;
	}

	@Nullable
	public static UUID uuidOf(CompoundTag saved) {
		return saved.hasUUID("UUID") ? saved.getUUID("UUID") : null;
	}
}
