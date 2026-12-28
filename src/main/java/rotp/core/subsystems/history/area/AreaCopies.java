package rotp.core.subsystems.history.area;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.core.api.history.BlockCopy;
import rotp.core.api.history.ItemForm;
import rotp.core.api.history.StandHands;
import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.apply.BlockWork;
import rotp.core.subsystems.history.apply.EntityWork;
import rotp.core.subsystems.history.apply.PlayerWork;
import rotp.core.subsystems.history.apply.StandLinks;
import rotp.core.subsystems.history.copy.BlockCopies;
import rotp.core.subsystems.history.copy.EntityCopies;
import rotp.core.subsystems.history.image.AttachmentHistory;
import rotp.core.subsystems.history.image.EntityImage;
import rotp.core.subsystems.history.image.EntityImages;
import rotp.core.subsystems.history.image.LooseStacks;
import rotp.core.subsystems.history.image.StandProofHistory;
import rotp.core.subsystems.history.image.TagBytes;
import rotp.core.subsystems.uniqueness.StandUniqueness;
import rotp.core.util.mod.LogOnce;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Clearable;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Bucketable;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.GlowItemFrame;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;

/**
 * Copies of what a block holds, and of creatures, things and players: taken, made into the real thing again, and put in
 * place. Nothing else in this package does any of it. How a copy is taken of what another mod made is the business of
 * {@link BlockCopies} and {@link EntityCopies}.
 *
 * <p>A copy is saved data and never a living object: it goes into files and outlives the server. Where none can be
 * taken the answer is null, and what it was asked of stays as it is while the rest goes on.</p>
 */
final class AreaCopies {
	private static final Logger LOGGER = LogUtils.getLogger();

	private AreaCopies() {}

	/** @param kind the kind of block or creature: one line for each says enough */
	static void reportOnce(Object kind, String what, @Nullable RuntimeException exception) {
		LogOnce.warn(LOGGER, List.of(kind, what), "Area history: {} {}; this is logged once for its kind", kind, what,
				exception);
	}

	// ---- what a block holds

	/** Null if the block holds nothing of its own. */
	@Nullable
	static CompoundTag take(LevelChunk chunk, BlockPos pos) {
		return BlockCopies.take(chunk, pos);
	}

	/** {@link #take}, without the stacks there is only one of: a note may be written back any number of times. */
	@Nullable
	static CompoundTag takeForNote(LevelChunk chunk, BlockPos pos) {
		CompoundTag saved = take(chunk, pos);
		return saved != null ? withoutSingleStacks(saved, chunk.getLevel().registryAccess()) : null;
	}

	/** What a mod gives to be saved may be the very data it goes on working with, so only a copy is changed. */
	private static CompoundTag withoutSingleStacks(CompoundTag saved, HolderLookup.Provider registries) {
		CompoundTag copy = saved.copy();
		SingleStacks.takeOut(copy, registries);
		return copy;
	}

	/** Whether a copy says only a part of what the block holds, because its mod failed to save it. */
	static boolean isIncomplete(CompoundTag copy) {
		return BlockCopies.isPartial(copy);
	}

	/**
	 * What a block will hold, made and ready; the block itself has to stand there before it is put.
	 *
	 * @param copy   what it was made from
	 * @param stay   what lies in the block now and no rewind moves, where only another mod knows its place
	 * @param noRoom what it should hold as well and the copy has no place for, and what of the block that goes is proof
	 *               against Stands
	 */
	record Made(LevelChunk chunk, BlockPos pos, BlockCopies.Made made, CompoundTag copy, List<ItemStack> stay,
			List<ItemStack> noRoom) {
		BlockEntity block() {
			return made.object();
		}

		/** Where no other object would do, it is the one that stands there already. */
		void put() {
			if (!isThere()) {
				BlockWork.put(chunk, pos, block());
			}
		}

		/**
		 * Makes it hold exactly what it should, once all blocks of the write are put.
		 *
		 * @return what it does not take
		 */
		List<ItemStack> settle() {
			HolderLookup.Provider registries = chunk.getLevel().registryAccess();
			List<ItemStack> over = new ArrayList<>(made.over());
			if (made.settle()) {
				over.addAll(BlockCopies.settle(block(), copy, registries, true));
			}
			over.addAll(BlockCopies.handOn(block(), stay, registries));
			over.addAll(BlockCopies.fitIn(block(), noRoom));
			return over;
		}

		boolean isThere() {
			return BlockCopies.at(chunk, pos) == block();
		}
	}

	/**
	 * Changes nothing yet. Null if nothing can be made of the copy, or if this block takes nothing of the kind.
	 *
	 * @param noRoom see {@link Made}
	 */
	@Nullable
	static Made make(LevelChunk chunk, BlockPos pos, BlockState state, CompoundTag copy, List<ItemStack> noRoom) {
		BlockEntity present = BlockCopies.at(chunk, pos);
		BlockCopies.Place place = new BlockCopies.Place(pos, state, (ServerLevel) chunk.getLevel(), false, true);
		BlockCopies.Made made = BlockCopies.make(place, copy, null, present);
		if (made == null) {
			reportOnce(state.getBlock(), "cannot be made again from its copy", null);
			return null;
		}
		CompoundTag held = made.object() != present ? take(chunk, pos) : null;
		List<ItemStack> stay = held != null ? StandProofHistory.withoutPlace(held, chunk.getLevel().registryAccess())
				: List.of();
		if (!stay.isEmpty() && made.object().getType() != present.getType()) {
			return new Made(chunk, pos, made, copy, List.of(), Stream.concat(noRoom.stream(), stay.stream()).toList());
		}
		return new Made(chunk, pos, made, copy, stay, noRoom);
	}

	/**
	 * What a block will hold, and with it some of what lies in it now: each stack stays in the slot it is in, if that will be
	 * free. What finds none there is offered to the block once it stands.
	 *
	 * @param now  what the block holds now
	 * @param more no stack larger than usual
	 */
	static Made withMore(Made ready, CompoundTag now, List<ItemStack> more) {
		try {
			Made made = ready.block() instanceof BaseContainerBlockEntity container && !BlockCopies.inParts(ready.copy())
					? inSlots(ready, container, now, more) : null;
			if (made != null) {
				return made;
			}
		}
		catch (RuntimeException exception) {
			reportOnce(ready.block().getType(), "cannot be asked for its slots; what stays in it may move to others", exception);
		}
		return new Made(ready.chunk(), ready.pos(), ready.made(), ready.copy(), ready.stay(),
				Stream.concat(ready.noRoom().stream(), more.stream()).toList());
	}

	/** Null if the block does not keep its stacks as the game's containers do. */
	@Nullable
	private static Made inSlots(Made ready, BaseContainerBlockEntity container, CompoundTag now, List<ItemStack> more) {
		HolderLookup.Provider registries = ready.chunk().getLevel().registryAccess();
		NonNullList<ItemStack> lying = NonNullList.withSize(container.getContainerSize(), ItemStack.EMPTY);
		ContainerHelper.loadAllItems(now, lying, registries);
		NonNullList<ItemStack> becomes = NonNullList.withSize(container.getContainerSize(), ItemStack.EMPTY);
		ContainerHelper.loadAllItems(ready.copy(), becomes, registries);
		List<ItemStack> noRoom = new ArrayList<>(ready.noRoom());
		for (ItemStack stack : more) {
			ItemStack rest = stack.copy();
			for (int slot = 0; slot < lying.size() && !rest.isEmpty(); slot++) {
				ItemStack there = becomes.get(slot);
				if (ItemStack.isSameItemSameComponents(lying.get(slot), stack)
						&& (there.isEmpty() || ItemStack.isSameItemSameComponents(there, stack))) {
					int stays = Math.clamp(lying.get(slot).getCount() - there.getCount(), 0, rest.getCount());
					becomes.set(slot, stack.copyWithCount(there.getCount() + stays));
					rest.shrink(stays);
				}
			}
			if (!rest.isEmpty()) {
				noRoom.add(rest);
			}
		}
		CompoundTag copy = ContainerHelper.saveAllItems(ready.copy().copy(), becomes, registries);
		Made made = make(ready.chunk(), ready.pos(), container.getBlockState(), copy, noRoom);
		boolean holdsThem = made != null && made.block() instanceof BaseContainerBlockEntity filled
				&& IntStream.range(0, becomes.size()).allMatch(slot -> ItemStack.matches(filled.getItem(slot), becomes.get(slot)));
		return holdsThem ? made : null;
	}

	/** The object a copy just taken there needs beside it to be put back exactly; null for one that is enough by itself. */
	@Nullable
	static BlockEntity objectOf(LevelChunk chunk, BlockPos pos, CompoundTag copy) {
		return BlockCopies.living(chunk, pos, copy);
	}

	/**
	 * Gives a block back what it held. Throws if it does not take it.
	 *
	 * @param object see {@link #objectOf}
	 */
	static void putBack(LevelChunk chunk, BlockPos pos, CompoundTag copy, @Nullable BlockEntity object) {
		BlockWork.putBack((ServerLevel) chunk.getLevel(), chunk, pos, copy, object);
	}

	/**
	 * A copy without the contents, for a block that comes back while what it held has gone elsewhere: signs and settings
	 * stay. Null if the contents cannot be told from the rest; such a block comes back new.
	 */
	@Nullable
	static CompoundTag emptied(BlockPos pos, BlockState state, CompoundTag copy, HolderLookup.Provider registries) {
		if (!AreaContents.isFilled(copy)) {
			return copy;
		}
		CompoundTag without = copy.copy();
		without.remove(RandomizableContainer.LOOT_TABLE_TAG);
		without.remove(RandomizableContainer.LOOT_TABLE_SEED_TAG);
		BlockEntity block = BlockEntity.loadStatic(pos, state, without, registries);
		if (block == null) {
			return null;
		}
		try {
			Clearable.tryClear(block);
			CompoundTag emptied = block.saveWithFullMetadata(registries);
			return AreaContents.isFilled(emptied) ? null : emptied;
		}
		catch (RuntimeException exception) {
			reportOnce(state.getBlock(), "cannot be emptied and comes back new", exception);
			return null;
		}
	}

	/**
	 * A block as its copy says, but without the items in it, for one that was broken with them inside: they are elsewhere now.
	 * Bees, fluids, loot that nobody has looked at and the experience of a furnace stay in it, for nobody accounts for those.
	 */
	static BlockCopy withoutItems(BlockPos pos, BlockState state, CompoundTag copy, HolderLookup.Provider registries) {
		BlockCopy block = BlockCopy.of(pos, state, withoutSingleStacks(copy, registries));
		Map<ItemForm, Long> items = new HashMap<>();
		block.forEachForm(registries, (form, count) -> items.merge(form, count, Long::sum));
		CompoundTag data = block.without(items, registries, new ArrayList<>()).data();
		return BlockCopy.of(pos, BlockCopies.stateFor(state, data), data);
	}

	// ---- creatures and things

	/** Null if it cannot be copied. */
	@Nullable
	static EntityImage take(Entity entity) {
		return EntityImages.image(entity);
	}

	/** {@link #take(Entity)}, without the stacks there is only one of. Null also for one that no copy brings back. */
	@Nullable
	static EntityImage takeForNote(Entity entity) {
		CompoundTag saved = EntityImages.save(entity);
		return saved != null && !EntityCopies.isNeverSaved(saved)
				? EntityImages.image(entity, withoutSingleStacks(saved, entity.registryAccess())) : null;
	}

	/**
	 * Somebody as they are at this moment, without what a rewind leaves alone. Null for those a moment does not know:
	 * spectators, Stands, whoever the game never saves, and whoever cannot be copied.
	 */
	@Nullable
	static TrailMoment.Being takeForMoment(Entity entity) {
		ServerPlayer player = entity instanceof ServerPlayer known ? known : null;
		if (entity.isRemoved() || entity.isSpectator() || player == null && !EntityImages.concerns(entity)) {
			return null;
		}
		try {
			CompoundTag saved = save(entity);
			return saved == null || EntityCopies.isNeverSaved(saved) ? null : new TrailMoment.Being(entity.getUUID(),
					EntityImages.image(entity, withoutKept(entity, saved)), TrailMoment.standsAt(entity).asLong(),
					player != null, isStandOut(entity));
		}
		catch (RuntimeException exception) {
			reportOnce(entity.getType(), "cannot be copied and is left out", exception);
			return null;
		}
	}

	/** The data of somebody who is there now, a player too. Null if they cannot be copied. */
	@Nullable
	static CompoundTag takeData(Entity entity) {
		try {
			return save(entity);
		}
		catch (RuntimeException exception) {
			reportOnce(entity.getType(), "cannot be copied and stays as it is", exception);
			return null;
		}
	}

	/**
	 * Somebody who is there now.
	 *
	 * @param image  a copy with everything
	 * @param saved  the data in it
	 * @param asThen whether they are still what they were at a moment
	 */
	record Present(EntityImage image, CompoundTag saved, boolean asThen) {}

	/** Null if they cannot be copied. */
	@Nullable
	static Present compare(Entity entity, TrailMoment.Being then) {
		Present present = compare(entity, then.image());
		return present == null || then.standOut() == isStandOut(entity) ? present
				: new Present(present.image(), present.saved(), false);
	}

	/** {@link #compare(Entity, TrailMoment.Being)}, whether their Stand is out or not. */
	@Nullable
	static Present compare(Entity entity, EntityImage then) {
		try {
			CompoundTag saved = save(entity);
			if (saved == null) {
				return null;
			}
			EntityImage image = EntityImages.image(entity, saved);
			CompoundTag comparable = withoutKept(entity, saved);
			boolean same = EntityImages.same(then, comparable == saved ? image : EntityImages.image(entity, comparable),
					comparable);
			return new Present(image, saved, same);
		}
		catch (RuntimeException exception) {
			reportOnce(entity.getType(), "cannot be copied and stays as it is", exception);
			return null;
		}
	}

	@Nullable
	private static CompoundTag save(Entity entity) {
		return entity instanceof ServerPlayer player ? EntityImages.savePlayer(player) : EntityImages.save(entity);
	}

	private static CompoundTag withoutKept(Entity entity, CompoundTag saved) {
		return entity instanceof ServerPlayer ? AttachmentHistory.playerSnapshot(saved)
				: AttachmentHistory.entitySnapshot(saved);
	}

	private static boolean isStandOut(Entity entity) {
		return entity instanceof LivingEntity living && StandLinks.isOut(living);
	}

	/**
	 * The copy of somebody who comes back: a rider mounts what comes back with them or still stands where they sat, and
	 * nothing far away.
	 */
	static EntityImage seated(ServerLevel level, EntityImage rider, Set<UUID> coming) {
		if (rider.vehicle() == null || coming.contains(rider.vehicle())) {
			return rider;
		}
		Entity vehicle = level.getEntity(rider.vehicle());
		boolean isThere = vehicle != null && vehicle.isAlive() && vehicle.position().distanceToSqr(position(rider)) < 4.0;
		return isThere ? rider : new EntityImage(rider.data(), rider.dimension(), null, rider.chunk());
	}

	/** Where somebody stood when they were copied. */
	static Vec3 position(EntityImage copy) {
		ListTag pos = copy.data().decode().getList("Pos", Tag.TAG_DOUBLE);
		return new Vec3(pos.getDouble(0), pos.getDouble(1), pos.getDouble(2));
	}

	/** The copy after something was taken out of its data; the same one if nothing was. */
	static EntityImage without(EntityImage copy, Predicate<CompoundTag> takeOut) {
		CompoundTag saved = copy.data().decode();
		return takeOut.test(saved)
				? new EntityImage(TagBytes.of(saved), copy.dimension(), copy.vehicle(), copy.chunk()) : copy;
	}

	/** The copy of a thing without what was put into it or on it: all that is somewhere else by now. A creature's as it is. */
	static EntityImage emptied(ServerLevel level, EntityImage copy) {
		return onTrial(level, copy, made -> made instanceof VehicleEntity || made instanceof HangingEntity
				|| made instanceof ArmorStand) ? without(copy, SingleStacks::takeOutAll) : copy;
	}

	/** {@link #returning(ServerLevel, EntityImage, Predicate, Predicate)} without a Stand that a disc or a player has. */
	@Nullable
	static EntityImage returning(ServerLevel level, EntityImage copy, Predicate<Entity> goes) {
		return returning(level, copy, goes, saved -> StandUniqueness.takeStandsOut(saved, null,
				stand -> StandUniqueness.isHeldElsewhere(level.getServer(), stand, Set.of())));
	}

	/**
	 * The copy as somebody who is gone can come back now. Null if nothing can be made of it any more, or if something
	 * else hangs where it hung; the game would let one of the two fall.
	 *
	 * @param goes    whether somebody who is there now goes with the same write
	 * @param takeOut takes out of the saved data what somebody else has by now, and says whether it took anything
	 */
	@Nullable
	static EntityImage returning(ServerLevel level, EntityImage copy, Predicate<Entity> goes,
			Predicate<CompoundTag> takeOut) {
		EntityImage comes = without(copy, takeOut);
		// a thing that has nothing left to be, as an item without its stack, is removed the moment it is made
		return onTrial(level, comes, made -> !made.isRemoved()
				&& !(made instanceof HangingEntity && isHungOver(level, made, goes))) ? comes : null;
	}

	/**
	 * The copy of a creature that is kept in other data and in no level, as it stands at a spot once it is let out. Null if
	 * nothing can be made of it.
	 */
	@Nullable
	static EntityImage letOut(ServerLevel level, UUID uuid, CompoundTag saved, Vec3 spot) {
		try {
			EntityCopies.Made made = EntityCopies.make(saved.copy(), level, false);
			if (made == null) {
				return null;
			}
			Entity being = made.being();
			being.setUUID(uuid);
			being.moveTo(spot);
			being.setDeltaMovement(Vec3.ZERO);
			being.resetFallDistance();
			EntityImage image = take(being);
			EntityCopies.dispose(being);
			return image;
		}
		catch (RuntimeException exception) {
			reportOnce(saved.getString("id"), "cannot be let out of what it was in and is gone", exception);
			return null;
		}
	}

	/** The copy of a stack that will lie at a spot; null if none can be taken. */
	@Nullable
	static EntityImage lying(ServerLevel level, UUID uuid, ItemStack stack, Vec3 spot) {
		ItemEntity item = new ItemEntity(level, spot.x, spot.y, spot.z, stack, 0.0, 0.0, 0.0);
		item.setUUID(uuid);
		item.setDefaultPickUpDelay();
		return take(item);
	}

	/** Something that was set down or let out, or that falls, as the item it was before; empty for anything that was none. */
	static ItemStack asItem(Entity entity) {
		try {
			ItemStack item = switch (entity) {
				case GlowItemFrame frame -> new ItemStack(Items.GLOW_ITEM_FRAME);
				case ItemFrame frame -> new ItemStack(Items.ITEM_FRAME);
				case ArmorStand stand -> stand.getPickResult();
				case FallingBlockEntity falling -> new ItemStack(falling.getBlockState().getBlock());
				case Bucketable swimmer -> swimmer.getBucketItemStack();
				case LivingEntity living -> ItemStack.EMPTY;
				default -> entity.getPickResult();
			};
			return item != null ? item : ItemStack.EMPTY;
		}
		catch (RuntimeException exception) {
			reportOnce(entity.getType(), "cannot say which item it was", exception);
			return ItemStack.EMPTY;
		}
	}

	/** {@link #asItem(Entity)} for one that is only saved. */
	static ItemStack asItem(ServerLevel level, CompoundTag saved) {
		try {
			return EntityType.create(saved, level).map(made -> {
				try {
					return asItem(made);
				}
				finally {
					EntityCopies.dispose(made);
				}
			}).orElse(ItemStack.EMPTY);
		}
		catch (RuntimeException exception) {
			reportOnce(saved.getString("id"), "cannot be made again, so nobody knows which item it was", exception);
			return ItemStack.EMPTY;
		}
	}

	private static boolean isHungOver(ServerLevel level, Entity hanging, Predicate<Entity> goes) {
		return !level.getEntities(hanging, hanging.getBoundingBox(),
				other -> other instanceof HangingEntity && !goes.test(other)).isEmpty();
	}

	/** Whether a copy is that of a creature; a thing that was set up is none. */
	static boolean isCreature(ServerLevel level, EntityImage copy) {
		return onTrial(level, copy, made -> made instanceof LivingEntity && !(made instanceof ArmorStand));
	}

	/** Whether a copy is that of a creature or of a thing that was set up, and not of something loose or in flight. */
	static boolean isLasting(ServerLevel level, EntityImage copy) {
		return onTrial(level, copy, AreaCopies::isLasting);
	}

	/** Asks what a copy makes, and lets go of it; false if nothing can be made of it. */
	private static boolean onTrial(ServerLevel level, EntityImage copy, Predicate<Entity> question) {
		try {
			EntityCopies.Made made = EntityCopies.make(copy.data().decode(), level, true);
			if (made == null) {
				return false;
			}
			boolean answer = question.test(made.being());
			EntityCopies.dispose(made.being());
			return answer;
		}
		catch (RuntimeException exception) {
			reportOnce(kindOf(copy), "cannot be made from its copy and is left out", exception);
			return false;
		}
	}

	static boolean isLasting(Entity entity) {
		return entity instanceof LivingEntity || entity instanceof HangingEntity || entity instanceof VehicleEntity
				|| entity instanceof EndCrystal || entity instanceof Display || entity instanceof Interaction;
	}

	private static String kindOf(EntityImage copy) {
		return copy.data().decode().getString("id");
	}

	/**
	 * Names somebody who is there and goes, or goes back.
	 *
	 * @param now  a copy of them as they are
	 * @param then what they become; null if they go for good
	 */
	static void nameGoing(EntityWork.Plan plan, Entity entity, EntityImage now, @Nullable EntityImage then) {
		if (then == null) {
			plan.removals.add(new EntityWork.Removal(entity, now));
			return;
		}
		CompoundTag saved = then.data().decode();
		// what a type keeps of its dying is in no data, so of a dying one another is made as long as that is possible
		if (EntityCopies.inParts(saved) && (EntityCopies.needsObject(saved)
				|| !(entity instanceof LivingEntity living && living.isDeadOrDying()))) {
			plan.returns.add(new EntityWork.Return(entity.getUUID(), then, entity, now, null));
			return;
		}
		plan.removals.add(new EntityWork.Removal(entity, now));
		plan.creations.add(new EntityWork.Creation(entity.getUUID(), then, null));
	}

	/**
	 * Names somebody who is not there and comes. They get back also what a rewind leaves as it is now: nobody else has it
	 * any more.
	 *
	 * @param kept that data as it was when they ended; null to take it from the copy
	 */
	static void nameComing(EntityWork.Plan plan, UUID uuid, EntityImage copy, @Nullable TagBytes kept) {
		plan.creations.add(new EntityWork.Creation(uuid, copy,
				kept != null ? kept : AttachmentHistory.keptEntityData(copy.data().decode())));
	}

	/**
	 * Takes out who goes and puts in who comes. Throws if somebody cannot, and names in the plan all who were not taken;
	 * {@link #undoExchange} then takes it back.
	 */
	static void exchange(HistoryRuntime runtime, EntityWork.Plan plan, long epoch) {
		plan.stopsAtFirst = false;
		try {
			EntityWork.apply(runtime, plan, epoch);
		}
		finally {
			plan.creations.forEach(creation -> reportRefusal(plan, creation.uuid(), creation.image()));
			plan.returns.forEach(back -> reportRefusal(plan, back.uuid(), back.image()));
		}
	}

	private static void reportRefusal(EntityWork.Plan plan, UUID uuid, EntityImage copy) {
		if (plan.notTaken.containsKey(uuid)) {
			reportOnce(kindOf(copy), "was not taken by the game or by another mod and is left out", plan.notTaken.get(uuid));
		}
		if (plan.notSeated.containsKey(uuid)) {
			reportOnce(kindOf(copy), "was not let back on what it rode and stays beside it", plan.notSeated.get(uuid));
		}
	}

	static void undoExchange(HistoryRuntime runtime, EntityWork.Plan plan) {
		EntityWork.undo(runtime, plan);
	}

	// ---- players

	/**
	 * The player gets a new body with everything the copy says; the old object is no longer theirs.
	 *
	 * @param over gets what they have no room for
	 * @return what their Stand held then
	 */
	static StandHands putBack(HistoryRuntime runtime, ServerPlayer player, EntityImage copy, List<ItemStack> over) {
		return PlayerWork.reload(runtime, player, copy, null, null, over).hands();
	}

	/**
	 * The copy of a player as they were at a moment, with what lay on the cursor or in an open menu put into free slots of
	 * their bag.
	 *
	 * @param noRoom gets what finds no free slot
	 */
	static EntityImage withLooseStacks(EntityImage player, HolderLookup.Provider registries, List<ItemStack> noRoom) {
		CompoundTag saved = player.data().decode();
		noRoom.addAll(LooseStacks.intoInventory(saved, registries));
		return new EntityImage(TagBytes.of(saved), player.dimension(), player.vehicle(), player.chunk());
	}
}
