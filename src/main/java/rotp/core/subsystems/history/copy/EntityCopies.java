package rotp.core.subsystems.history.copy;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ObjIntConsumer;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.core.mixin.history.AttachmentHolderHistoryAccessor;
import rotp.core.mixin.history.LivingEntityHistoryAccessor;
import rotp.core.subsystems.history.apply.AttachmentRestore;
import rotp.core.subsystems.history.image.StandProofHistory;
import rotp.core.subsystems.time.ForeignMotion;
import rotp.core.util.mod.LogOnce;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;

/**
 * Beings to and from the data the world history keeps of them. A copy is what the game would save, without riders. Only
 * when a type does not come back whole from that, cannot be saved, or is never saved, does the copy also hold what can be
 * seen from outside, and its holder keeps the object itself beside it. Players and Stands have their own ways. Server
 * thread.
 */
public final class EntityCopies {
	private static final Logger LOGGER = LogUtils.getLogger();

	/** In the parts: its type cannot read what it saves. */
	private static final String UNREADABLE = "unreadable";
	/** In the parts: the game never saves the type. Whoever made it holds the object, so no other can stand in for it. */
	private static final String NEVER_SAVED = "never_saved";
	private static final String NO_PHYSICS = "no_physics";
	private static final String ID = "id";
	private static final String PASSENGERS = "Passengers";
	static final String POSITION = "Pos";
	private static final String ATTACHMENTS = Entity.ATTACHMENTS_NBT_KEY;
	private static final String PERSISTENT = "NeoForgeData";

	private EntityCopies() {}

	/**
	 * A new being, not yet in its level.
	 *
	 * @param over the items of the copy that did not fit into it
	 */
	public record Made(Entity being, List<ItemStack> over) {}

	// ---- taking

	/**
	 * What the game would save of the being, with its parts if that is not enough.
	 *
	 * @return null for a type the game never saves, unless it is a creature of another mod: projectiles, effects and what
	 *         this mod's family makes that way belong to whoever made them
	 */
	@Nullable
	public static CompoundTag take(Entity being) {
		return take(being, false);
	}

	/** @param makersToo also of a being that belongs to whoever made it, as if the game saved it */
	@Nullable
	public static CompoundTag take(Entity being, boolean makersToo) {
		EntityType<?> type = being.getType();
		boolean makers = isMakers(being);
		if (makers && !makersToo) {
			return null;
		}
		boolean neverSaved = !makers && !type.canSerialize();
		CompoundTag copy = new CompoundTag();
		copy.putString(ID, EntityType.getKey(type).toString());
		Throwable failure = OwnData.write(being, copy);
		copy.remove(PASSENGERS);
		if (failure != null) {
			LogOnce.warn(LOGGER, type, "World history: {} cannot be saved. Its copies keep what it wrote before it failed, what can "
					+ "be seen from outside and the object itself", EntityType.getKey(type), failure);
			if (!copy.contains(POSITION, Tag.TAG_LIST)) {
				return null;
			}
		}
		ReloadProof.Verdict verdict = failure == null && being.level() instanceof ServerLevel level
				? ReloadProof.of(type, copy, level).verdict() : ReloadProof.Verdict.WHOLE;
		if (failure == null && !neverSaved && verdict == ReloadProof.Verdict.WHOLE) {
			return copy;
		}
		CompoundTag parts = new CompoundTag();
		flag(parts, BlockCopies.PARTIAL, failure != null);
		flag(parts, UNREADABLE, verdict == ReloadProof.Verdict.UNREADABLE);
		flag(parts, NEVER_SAVED, neverSaved);
		flag(parts, NO_PHYSICS, being.noPhysics);
		if (being instanceof LivingEntity creature) {
			ForeignCode.run(() -> EntityParts.read(creature, parts), error -> LogOnce.warn(LOGGER, type,
					"World history: the health, effects and attributes of {} could not be read", EntityType.getKey(type), error));
		}
		OutsideContents.read(being, parts, being.registryAccess());
		copy.put(BlockCopies.PARTS, parts);
		return copy;
	}

	/**
	 * Of any being, for whoever keeps the copy as it is. Another mod may hand out what it goes on working with; the game's
	 * own creatures and ours do not.
	 */
	@Nullable
	public static CompoundTag takeToKeep(Entity being) {
		CompoundTag copy = take(being, true);
		return copy != null && isOfOtherMod(EntityType.getKey(being.getType())) ? copy.copy() : copy;
	}

	/** Whether a being belongs to whoever made it: the game never saves it, and it is no creature of another mod. */
	public static boolean isMakers(Entity being) {
		EntityType<?> type = being.getType();
		return !type.canSerialize() && !(being instanceof LivingEntity && isOfOtherMod(EntityType.getKey(type)));
	}

	private static void flag(CompoundTag parts, String name, boolean set) {
		if (set) {
			parts.putBoolean(name, true);
		}
	}

	private static boolean flag(CompoundTag copy, String name) {
		return copy.getCompound(BlockCopies.PARTS).getBoolean(name);
	}

	private static boolean isOfOtherMod(@Nullable ResourceLocation type) {
		return type != null && !type.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE)
				&& !ForeignMotion.awareMod(type.getNamespace());
	}

	/** Whether a new object read from the copy would lack something. While the being lives, it takes the copy back itself. */
	public static boolean inParts(CompoundTag copy) {
		return BlockCopies.inParts(copy);
	}

	/** Whether a new object would lack all that is the type's own: then even a being that is gone comes back as itself. */
	public static boolean needsObject(CompoundTag copy) {
		return inParts(copy) && (!readsItsData(copy) || isNeverSaved(copy));
	}

	/** Whether only the object the copy was taken from can come back. */
	public static boolean isNeverSaved(CompoundTag copy) {
		return flag(copy, NEVER_SAVED);
	}

	private static boolean readsItsData(CompoundTag copy) {
		return !BlockCopies.isPartial(copy) && !flag(copy, UNREADABLE);
	}

	// ---- a new object

	/** @return null if no being can be made of the copy: its type is gone, refuses it, or is never saved */
	@Nullable
	public static Made make(CompoundTag copy, ServerLevel level) {
		EntityType<?> type = EntityType.by(copy).orElse(null);
		if (type == null || isNeverSaved(copy)) {
			return null;
		}
		if (!inParts(copy)) {
			Entity being = ForeignCode.get(() -> EntityType.loadEntityRecursive(copy, level, loaded -> loaded),
					failure -> LogOnce.warn(LOGGER, type, "World history: {} cannot be read from its saved data",
							EntityType.getKey(type), failure));
			return being != null ? new Made(being, List.of()) : null;
		}
		Entity being = create(type, level);
		// what was written before a type failed may be readable all the same
		if (being != null && OwnData.read(being, ownData(copy), flag(copy, UNREADABLE)) != null) {
			dispose(being);
			being = create(type, level);
			if (being != null && OwnData.read(being, ownData(copy), true) != null) {
				being = null;
			}
		}
		return being != null ? new Made(being, makeParts(being, copy)) : null;
	}

	/** Whether {@link #make} would give a being now. Nothing is left of the trial. */
	public static boolean canMake(CompoundTag copy, ServerLevel level) {
		Made made = make(copy, level);
		if (made != null) {
			dispose(made.being());
		}
		return made != null;
	}

	@Nullable
	private static Entity create(EntityType<?> type, ServerLevel level) {
		return ForeignCode.get(() -> type.create(level), failure -> LogOnce.warn(LOGGER, type,
				"World history: {} makes no entity any more", EntityType.getKey(type), failure));
	}

	/** Whoever heard of a trial object while it read its data (a raid counts its raiders then) sees that it is gone. */
	static void dispose(Entity trial) {
		trial.setRemoved(Entity.RemovalReason.DISCARDED);
	}

	private static CompoundTag ownData(CompoundTag copy) {
		CompoundTag own = copy.copy();
		own.remove(BlockCopies.PARTS);
		own.remove(PASSENGERS);
		return own;
	}

	// ---- the object itself

	/**
	 * Gives a being the state of a copy in parts, in its level or before it joins. Its own data is read only if its type
	 * can read all of it; what the object alone knows stays with it. The chunk it is moved to has to be loaded if it is in
	 * its level, or the move loads it.
	 *
	 * @return what did not fit into it: items of the copy, and those proof against Stands that it held until now
	 */
	public static List<ItemStack> restore(Entity being, CompoundTag copy) {
		HolderLookup.Provider registries = being.registryAccess();
		EntityType<?> type = being.getType();
		CompoundTag now = take(being);
		List<ItemStack> kept = now != null ? StandProofHistory.withoutPlace(now, registries) : List.of();
		CompoundTag own = ownData(copy);
		own.remove(ATTACHMENTS);
		own.putUUID("UUID", being.getUUID());
		if (being instanceof LivingEntity creature && creature.isSleeping() && !copy.contains("SleepingX")) {
			creature.stopSleeping();
		}
		Throwable failure = OwnData.read(being, own, !readsItsData(copy));
		if (failure != null) {
			LogOnce.warn(LOGGER, type, "World history: {} did not take back all of its own data", EntityType.getKey(type), failure);
		}
		ForeignCode.run(() -> makeCommon(being, now, copy, registries), error -> LogOnce.warn(LOGGER, type,
				"World history: what other mods keep on {} could not be put back", EntityType.getKey(type), error));
		List<ItemStack> over = new ArrayList<>(makeParts(being, copy));
		over.addAll(handOn(being, kept));
		return over;
	}

	/**
	 * Gives a being those of the stacks that it does not hold already.
	 *
	 * @param stacks items proof against Stands that it, or the object in whose place it comes, held before
	 * @return what it does not take
	 */
	public static List<ItemStack> handOn(Entity being, List<ItemStack> stacks) {
		if (stacks.isEmpty()) {
			return List.of();
		}
		CompoundTag now = take(being, true);
		return OutsideContents.add(being, OutsideContents.beyond(stacks,
				now != null ? StandProofHistory.withoutPlace(now, being.registryAccess()) : List.of()));
	}

	// the game's own load leaves alone what the data does not name
	private static void makeCommon(Entity being, @Nullable CompoundTag now, CompoundTag copy,
			HolderLookup.Provider registries) {
		if (!copy.contains("CustomName", Tag.TAG_STRING)) {
			being.setCustomName(null);
		}
		if (!copy.contains("Tags", Tag.TAG_LIST)) {
			List.copyOf(being.getTags()).forEach(being::removeTag);
		}
		if (!copy.contains(PERSISTENT, Tag.TAG_COMPOUND)) {
			CompoundTag persistent = being.getPersistentData();
			List.copyOf(persistent.getAllKeys()).forEach(persistent::remove);
		}
		AttachmentRestore.restore(being, compound(now, ATTACHMENTS), compound(copy, ATTACHMENTS),
				data -> ((AttachmentHolderHistoryAccessor) being).jojo_ripples$historyReadAttachments(registries, data), id -> false);
	}

	@Nullable
	private static CompoundTag compound(@Nullable CompoundTag tag, String key) {
		return tag != null && tag.contains(key, Tag.TAG_COMPOUND) ? tag.getCompound(key) : null;
	}

	private static List<ItemStack> makeParts(Entity being, CompoundTag copy) {
		EntityType<?> type = being.getType();
		CompoundTag parts = copy.getCompound(BlockCopies.PARTS);
		being.noPhysics = parts.getBoolean(NO_PHYSICS);
		if (being instanceof LivingEntity creature) {
			if (parts.getFloat(EntityParts.HEALTH) > 0.0F) {
				((LivingEntityHistoryAccessor) creature).jojo_ripples$historySetDead(false);
				creature.deathTime = 0;
				if (creature.getPose() == Pose.DYING) {
					creature.setPose(Pose.STANDING);
				}
			}
			ForeignCode.run(() -> EntityParts.make(creature, parts), error -> LogOnce.warn(LOGGER, type,
					"World history: the health, effects and attributes of {} could not be put back completely",
					EntityType.getKey(type), error));
		}
		OutsideContents.Rest rest = OutsideContents.make(being, parts, being.registryAccess());
		if (rest.inexact || rest.unseen) {
			LogOnce.warn(LOGGER, type, "World history: {} does not hold exactly what it held: it gives out or takes in less than it "
					+ "shows", EntityType.getKey(type));
		}
		return rest.items;
	}

	/**
	 * Names what a being holds without reading it. Of the game's own types and ours only what lies in a place for items: a
	 * trader's offer and the bow an arrow came from are none.
	 *
	 * @param visit see {@link BlockCopies#forEachStack}
	 */
	public static void forEachStack(CompoundTag copy, ObjIntConsumer<CompoundTag> visit) {
		if (inParts(copy) || isOfOtherMod(ResourceLocation.tryParse(copy.getString(ID)))) {
			BlockCopies.forEachStack(copy, visit);
		}
		else {
			StandProofHistory.visitStacks(copy, stack -> BlockCopies.eachStack(stack, visit));
		}
	}

	// ---- a copy nothing can be made of

	/** What a being held as far as its copy says it in a known place, for one that does not come back. */
	public static List<ItemStack> items(CompoundTag copy, HolderLookup.Provider registries) {
		List<ItemStack> outside = inParts(copy) ? OutsideContents.items(copy.getCompound(BlockCopies.PARTS), registries, true)
				: List.of();
		return !outside.isEmpty() ? outside : StandProofHistory.unprotectedStacks(copy, registries);
	}
}
