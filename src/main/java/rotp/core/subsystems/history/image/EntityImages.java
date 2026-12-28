package rotp.core.subsystems.history.image;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.core.JojoMod;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.history.copy.EntityCopies;

import net.minecraft.core.HolderLookup;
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
import net.minecraft.world.item.ItemStack;

/**
 * Entities to and from their saved form, as the world-history service keeps them.
 */
public final class EntityImages {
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

	/**
	 * The entity's saved data with its type id and without its passengers, see {@link EntityCopies#take}; null for one
	 * that is left to whoever made it.
	 */
	@Nullable
	public static CompoundTag save(Entity entity) {
		return EntityCopies.take(entity);
	}

	/**
	 * A player's saved data with their {@link LooseStacks}, those in the hands of their Stand too, and without what a rewind
	 * leaves alone: the mount (an entity of its own) and the recipes.
	 */
	public static CompoundTag savePlayer(ServerPlayer player) {
		CompoundTag tag = player.saveWithoutId(new CompoundTag());
		tag.remove("RootVehicle");
		tag.remove("recipeBook");
		LooseStacks.write(player, tag);
		LooseStacks.writeHeldByStand(player, tag);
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

	/** The stamp an entity carries, or -1. */
	public static long stampOf(Entity entity) {
		CompoundTag persistent = entity.getPersistentData();
		return persistent.contains(STAMP, Tag.TAG_LONG) ? persistent.getLong(STAMP) : -1L;
	}

	/** Writes the number of the rewind that made an entity on it; below zero it carries none. */
	public static void stamp(Entity entity, long epoch) {
		if (epoch >= 0L) {
			entity.getPersistentData().putLong(STAMP, epoch);
		}
		else {
			entity.getPersistentData().remove(STAMP);
		}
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
		return create(image, server, epoch, current, lastKeptAttachments, new ArrayList<>());
	}

	/** @param over gets the items that belong to the entity and have no place in it */
	@Nullable
	public static Entity create(EntityImage image, MinecraftServer server, long epoch, @Nullable EntityImage current,
			@Nullable TagBytes lastKeptAttachments, List<ItemStack> over) {
		ServerLevel level = server.getLevel(image.dimension());
		if (level == null) {
			return null;
		}
		CompoundTag present = current != null && epoch >= 0L ? current.data().decode() : null;
		CompoundTag saved = epoch >= 0L ? dataToReturn(image, present, lastKeptAttachments, level.registryAccess(), over)
				: image.data().decode();
		EntityCopies.Made made = EntityCopies.make(saved, level, epoch >= 0L);
		if (made == null) {
			return null;
		}
		Entity entity = made.being();
		over.addAll(made.over());
		if (present != null) {
			over.addAll(EntityCopies.handOn(entity, StandProofHistory.withoutPlace(present, level.registryAccess())));
		}
		if (epoch >= 0L) {
			stamp(entity, epoch);
		}
		return entity;
	}

	/**
	 * An image's data with what no rewind takes from the entity as it is now: items proof against Stands, kept attachments.
	 *
	 * @param over gets the items that have no place in it then
	 */
	public static CompoundTag dataToReturn(EntityImage image, @Nullable CompoundTag present,
			@Nullable TagBytes lastKeptAttachments, HolderLookup.Provider registries, List<ItemStack> over) {
		CompoundTag saved = image.data().decode();
		StandProofHistory.turnBack(saved, present != null ? present : new CompoundTag(), registries, over);
		AttachmentHistory.keepEntityData(saved, present, lastKeptAttachments);
		return saved;
	}

	/** {@link #dataToReturn} for a player, who has no menu open and no Stand out then. */
	public static CompoundTag playerToReturn(EntityImage image, @Nullable CompoundTag present,
			HolderLookup.Provider registries, List<ItemStack> over) {
		CompoundTag saved = image.data().decode();
		LooseStacks.loosenHands(saved);
		turnPlayerBack(saved, present, registries, over);
		return saved;
	}

	/** @param saved an image's data without the hands of the player's Stand; becomes the data to write */
	public static void turnPlayerBack(CompoundTag saved, @Nullable CompoundTag present, HolderLookup.Provider registries,
			List<ItemStack> over) {
		over.addAll(LooseStacks.intoInventory(saved, registries));
		StandProofHistory.turnBack(saved, present != null ? present : new CompoundTag(), registries, over);
		AttachmentHistory.keepPlayerData(saved, present);
	}

	@Nullable
	public static UUID uuidOf(CompoundTag saved) {
		return saved.hasUUID(Entity.UUID_TAG) ? saved.getUUID(Entity.UUID_TAG) : null;
	}
}
