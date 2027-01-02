package rotp.core.subsystems.history.copy;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.ObjIntConsumer;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.mixin.history.AttachmentHolderHistoryAccessor;
import rotp.core.mixin.history.LivingEntityHistoryAccessor;
import rotp.core.subsystems.history.apply.AttachmentRestore;
import rotp.core.subsystems.history.apply.StandLinks;
import rotp.core.subsystems.history.image.EntityImages;
import rotp.core.subsystems.history.image.SavedStack;
import rotp.core.subsystems.history.image.StandProofHistory;
import rotp.core.subsystems.time.ForeignMotion;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.subsystems.uniqueness.CreatureStands;
import rotp.core.util.mod.LogOnce;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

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
	private static final String TAGS = "Tags";
	private static final String NO_AI = "NoAI";
	/** What {@link #restore} makes equal without the type, and what is never the same twice. */
	private static final Set<String> NOT_COMPARED = Set.of(ID, Entity.UUID_TAG, POSITION, "Motion", "Rotation", PASSENGERS,
			ATTACHMENTS, PERSISTENT, TAGS, BlockCopies.PARTS, "Health", "AbsorptionAmount", "attributes",
			EntityParts.OWN_EFFECTS, "Brain", "InWaterTime", "HurtByTimestamp");

	private EntityCopies() {}

	/**
	 * A new being, not yet in its level.
	 *
	 * @param over the items of the copy that did not fit into it
	 */
	public record Made(Entity being, List<ItemStack> over) {}

	/**
	 * What became of a being that took a copy back.
	 *
	 * @param over  what did not fit into it: items of the copy, and those proof against Stands that it held until now
	 * @param amiss the names in its saved data under which it still says something else than the copy, because its type leaves
	 *              something alone when it reads data. None for a copy in parts
	 */
	public record Restored(List<ItemStack> over, Set<String> amiss) {}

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

	static boolean isOfOtherMod(@Nullable ResourceLocation type) {
		return isModded(type) && !ForeignMotion.awareMod(type.getNamespace());
	}

	private static boolean isModded(@Nullable ResourceLocation type) {
		return type != null && !type.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE);
	}

	/** Whether the copy is of a type of this mod or of one that depends on it. */
	public static boolean isOurs(CompoundTag copy) {
		ResourceLocation type = ResourceLocation.tryParse(copy.getString(ID));
		return isModded(type) && !isOfOtherMod(type);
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

	/**
	 * @param proofItemsStay whether items proof against Stands stay with whoever has them now: the parts bring none back
	 * @return null if no being can be made of the copy: its type is gone, refuses it, or is never saved
	 */
	@Nullable
	public static Made make(CompoundTag copy, ServerLevel level, boolean proofItemsStay) {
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
		return being != null ? new Made(being, makeParts(being, copy.getCompound(BlockCopies.PARTS), proofItemsStay)) : null;
	}

	/** Whether {@link #make} would give a being now. Nothing is left of the trial. */
	public static boolean canMake(CompoundTag copy, ServerLevel level) {
		Made made = make(copy.copy(), level, true);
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

	/**
	 * Whoever heard of a trial object while it read its data (a raid counts its raiders then) sees that it is gone. Some
	 * bosses put the players near them on their bar then, and take them off as they stop seeing the boss.
	 */
	public static void dispose(Entity trial) {
		if (trial.level() instanceof ServerLevel level) {
			for (ServerPlayer player : level.players()) {
				ForeignCode.run(() -> trial.stopSeenByPlayer(player), failure -> LogOnce.warn(LOGGER, trial.getType(),
						"World history: {} fails as a player stops seeing it", EntityType.getKey(trial.getType()), failure));
			}
		}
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
	 * Gives a being the state of a copy, in its level or before it joins: exactly that, also where the game's own reading
	 * only adds to what is there. Its type reads its own data only if it can read all of it; what the object alone knows
	 * stays with it, and so do its UUID, the number of the rewind that made it, its Stand that is out, and whether stopped
	 * time holds it. If it is in its level, the chunk it is moved to has to be loaded, or the move loads it.
	 *
	 * @param proofItemsStay whether items proof against Stands stay with whoever has them now. The own data of the copy has
	 *                       to say so already ({@link StandProofHistory#turnBack}); here it is seen to that none is lost
	 */
	public static Restored restore(Entity being, CompoundTag copy, boolean proofItemsStay) {
		CreatureStands.changesInPlace(being);
		return StandLinks.keepingOut(being, () -> takeBack(being, copy.copy(), proofItemsStay));
	}

	private static Restored takeBack(Entity being, CompoundTag copy, boolean proofItemsStay) {
		HolderLookup.Provider registries = being.registryAccess();
		EntityType<?> type = being.getType();
		CompoundTag now = take(being, true);
		List<ItemStack> kept = proofItemsStay && now != null ? StandProofHistory.withoutPlace(now, registries) : List.of();
		leaveHeld(copy, TimeStopState.shouldFreezeOnServer(being) ? now : null);
		CompoundTag parts = inParts(copy) ? copy.getCompound(BlockCopies.PARTS)
				: being instanceof LivingEntity ? EntityParts.ofWhole(copy) : new CompoundTag();
		CompoundTag own = ownData(copy);
		own.remove(ATTACHMENTS);
		own.putUUID(Entity.UUID_TAG, being.getUUID());
		if (parts.contains(EntityParts.HEALTH)) {
			// a load only puts them in, and nobody hears of it
			own.remove(EntityParts.OWN_EFFECTS);
		}
		if (being instanceof LivingEntity creature && creature.isSleeping() && !copy.contains("SleepingX")) {
			creature.stopSleeping();
		}
		if (being instanceof Leashable leashed && !copy.contains(Leashable.LEASH_TAG)) {
			leashed.dropLeash(true, false);
		}
		BossBars bars = BossBars.of(being);
		Throwable failure = OwnData.read(being, own, !readsItsData(copy));
		bars.handOver();
		if (failure != null) {
			LogOnce.warn(LOGGER, type, "World history: {} did not take back all of its own data", EntityType.getKey(type), failure);
		}
		ForeignCode.run(() -> makeCommon(being, now, copy, registries), error -> LogOnce.warn(LOGGER, type,
				"World history: what other mods keep on {} could not be put back", EntityType.getKey(type), error));
		List<ItemStack> over = new ArrayList<>();
		Set<String> amiss = Set.of();
		if (inParts(copy)) {
			over.addAll(makeParts(being, parts, proofItemsStay));
		}
		else {
			if (being instanceof LivingEntity creature) {
				makeCreature(creature, parts);
			}
			CompoundTag after = take(being, true);
			CompoundTag seen = after != null && !stacks(after).equals(stacks(copy)) ? seenAnew(copy, being) : null;
			if (seen != null) {
				// a horse keeps the saddle that the data does not name
				over.addAll(makeContents(being, seen, proofItemsStay));
				after = take(being, true);
			}
			amiss = amiss(after, copy);
		}
		over.addAll(handOn(being, kept));
		return new Restored(over, amiss);
	}

	/**
	 * Stopped time turns a mob's AI off and notes what it was: that is so as it is now, whatever the copy says.
	 *
	 * @param now null for one that no stopped time holds: the note is left over then, and goes
	 */
	private static void leaveHeld(CompoundTag copy, @Nullable CompoundTag now) {
		String aiBefore = String.valueOf(NeoForgeRegistries.ATTACHMENT_TYPES.getKey(ModDataAttachmentTypes.TIME_STOP_PREV_NO_AI.get()));
		CompoundTag attachments = copy.getCompound(ATTACHMENTS);
		Tag held = now != null ? now.getCompound(ATTACHMENTS).get(aiBefore) : null;
		if (held != null) {
			copy.putBoolean(NO_AI, now.getBoolean(NO_AI));
			attachments.put(aiBefore, held.copy());
			copy.put(ATTACHMENTS, attachments);
		}
		else if (attachments.get(aiBefore) instanceof NumericTag wasOff) {
			copy.putBoolean(NO_AI, wasOff.getAsByte() != 0);
			attachments.remove(aiBefore);
		}
	}

	/** Where a being was as it was saved; null if its data does not say so. */
	@Nullable
	public static Vec3 positionOf(CompoundTag saved) {
		ListTag place = saved.getList(POSITION, Tag.TAG_DOUBLE);
		return place.size() == 3 ? new Vec3(place.getDouble(0), place.getDouble(1), place.getDouble(2)) : null;
	}

	/** How many there are of each item in a copy, wherever they lie. */
	private static Map<CompoundTag, Integer> stacks(CompoundTag copy) {
		Map<CompoundTag, Integer> stacks = new HashMap<>();
		forEachStack(copy, (stack, count) -> {
			CompoundTag kind = new CompoundTag();
			kind.putString(SavedStack.ID, stack.getString(SavedStack.ID));
			if (stack.contains(SavedStack.COMPONENTS)) {
				kind.put(SavedStack.COMPONENTS, stack.get(SavedStack.COMPONENTS));
			}
			stacks.merge(kind, count, Integer::sum);
		});
		return stacks;
	}

	/** What a new object of the copy shows outside; null if none can be made. */
	@Nullable
	private static CompoundTag seenAnew(CompoundTag copy, Entity of) {
		Made trial = make(copy, (ServerLevel) of.level(), false);
		if (trial == null) {
			return null;
		}
		CompoundTag seen = new CompoundTag();
		OutsideContents.read(trial.being(), seen, of.registryAccess());
		dispose(trial.being());
		return seen;
	}

	/** {@link Restored#amiss} of a being that has just read the copy. */
	public static Set<String> amiss(Entity being, CompoundTag copy) {
		return amiss(take(being, true), copy);
	}

	private static Set<String> amiss(@Nullable CompoundTag after, CompoundTag copy) {
		if (after == null) {
			return Set.of();
		}
		Set<String> amiss = new TreeSet<>(copy.getAllKeys());
		amiss.addAll(after.getAllKeys());
		amiss.removeAll(NOT_COMPARED);
		amiss.removeIf(name -> saysTheSame(copy.get(name), after.get(name)));
		return amiss;
	}

	private static boolean saysTheSame(@Nullable Tag one, @Nullable Tag other) {
		if (one == null || other == null) {
			return (one == null || Loss.isBlank(one)) && (other == null || Loss.isBlank(other));
		}
		return one.equals(other);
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
		dropUnnamed(being, copy);
		EntityImages.stamp(being, now != null ? EntityImages.stampOf(now) : -1L);
		AttachmentRestore.restore(being, compound(now, ATTACHMENTS), compound(copy, ATTACHMENTS),
				data -> ((AttachmentHolderHistoryAccessor) being).jojo_ripples$historyReadAttachments(registries, data), id -> false);
	}

	/** Takes a name, tags and what others noted off a being that has read the copy, if the copy has none. */
	public static void dropUnnamed(Entity being, CompoundTag copy) {
		if (!copy.contains("CustomName", Tag.TAG_STRING)) {
			being.setCustomName(null);
		}
		if (!copy.contains(TAGS, Tag.TAG_LIST)) {
			List.copyOf(being.getTags()).forEach(being::removeTag);
		}
		if (!copy.contains(PERSISTENT, Tag.TAG_COMPOUND)) {
			CompoundTag persistent = being.getPersistentData();
			List.copyOf(persistent.getAllKeys()).forEach(persistent::remove);
		}
	}

	/** {@link rotp.core.api.entity.EntityStateRestore#restoreAttributes}. */
	public static void makeAttributes(LivingEntity being, CompoundTag saved) {
		if (saved.contains(EntityParts.ATTRIBUTES, Tag.TAG_LIST)) {
			EntityParts.makeAttributes(being, saved.getList(EntityParts.ATTRIBUTES, Tag.TAG_COMPOUND));
		}
	}

	@Nullable
	private static CompoundTag compound(@Nullable CompoundTag tag, String key) {
		return tag != null && tag.contains(key, Tag.TAG_COMPOUND) ? tag.getCompound(key) : null;
	}

	private static List<ItemStack> makeParts(Entity being, CompoundTag parts, boolean proofItemsStay) {
		being.noPhysics = parts.getBoolean(NO_PHYSICS);
		if (being instanceof LivingEntity creature) {
			makeCreature(creature, parts);
		}
		return makeContents(being, parts, proofItemsStay);
	}

	private static void makeCreature(LivingEntity creature, CompoundTag parts) {
		if (parts.getFloat(EntityParts.HEALTH) > 0.0F) {
			((LivingEntityHistoryAccessor) creature).jojo_ripples$historySetDead(false);
			creature.deathTime = 0;
			if (creature.getPose() == Pose.DYING) {
				creature.setPose(Pose.STANDING);
			}
		}
		ForeignCode.run(() -> EntityParts.make(creature, parts), error -> LogOnce.warn(LOGGER, creature.getType(),
				"World history: the health, effects and attributes of {} could not be put back completely",
				EntityType.getKey(creature.getType()), error));
	}

	private static List<ItemStack> makeContents(Entity being, CompoundTag parts, boolean proofItemsStay) {
		OutsideContents.Rest rest = OutsideContents.make(being, parts, being.registryAccess(), proofItemsStay);
		if (rest.inexact || rest.unseen) {
			LogOnce.warn(LOGGER, being.getType(), "World history: {} does not hold exactly what it held: it gives out or takes in "
					+ "less than it shows", EntityType.getKey(being.getType()));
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

	/**
	 * {@link #forEachStack} with what lies in no known place: in any entry of a type of ours, and in what was attached to
	 * one of the game's own.
	 */
	public static void forEachStackAnywhere(CompoundTag copy, ObjIntConsumer<CompoundTag> visit) {
		if (isOurs(copy)) {
			BlockCopies.forEachStack(copy, visit);
			return;
		}
		forEachStack(copy, visit);
		if (!inParts(copy) && !isModded(ResourceLocation.tryParse(copy.getString(ID)))) {
			StandProofHistory.visitAttached(copy, attached -> BlockCopies.eachStack(attached, visit));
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
