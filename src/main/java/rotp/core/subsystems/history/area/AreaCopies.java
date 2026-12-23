package rotp.core.subsystems.history.area;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.apply.BlockWork;
import rotp.core.subsystems.history.apply.EntityWork;
import rotp.core.subsystems.history.apply.PlayerWork;
import rotp.core.subsystems.history.apply.StandLinks;
import rotp.core.subsystems.history.image.AttachmentHistory;
import rotp.core.subsystems.history.image.EntityImage;
import rotp.core.subsystems.history.image.EntityImages;
import rotp.core.subsystems.history.image.StandProofHistory;
import rotp.core.subsystems.history.image.TagBytes;
import rotp.core.subsystems.uniqueness.StandUniqueness;
import rotp.core.util.mod.LogOnce;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Clearable;
import net.minecraft.world.Container;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MerchantContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;

/**
 * Copies of what a block holds, and of creatures, things and players: taken, made into the real thing again, and put in
 * place. Nothing else in this package does any of it, so a better way to copy what another mod made is built in here
 * and nowhere else.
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

	/** Null if the block holds nothing of its own, or if it cannot be copied. */
	@Nullable
	static CompoundTag take(LevelChunk chunk, BlockPos pos) {
		try {
			return chunk.getBlockEntityNbtForSaving(pos, chunk.getLevel().registryAccess());
		}
		catch (RuntimeException exception) {
			reportOnce(chunk.getBlockState(pos).getBlock(), "cannot be copied and stays as it is", exception);
			return null;
		}
	}

	/** {@link #take}, without the stacks there is only one of: a note may be written back any number of times. */
	@Nullable
	static CompoundTag takeForNote(LevelChunk chunk, BlockPos pos) {
		CompoundTag saved = take(chunk, pos);
		return saved != null ? withoutSingleStacks(saved) : null;
	}

	/** What a mod gives to be saved may be the very data it goes on working with, so only a copy is changed. */
	private static CompoundTag withoutSingleStacks(CompoundTag saved) {
		CompoundTag copy = saved.copy();
		SingleStacks.takeOut(copy);
		return copy;
	}

	/**
	 * Whether what a block holds can be exchanged: it can be given back, and it holds nothing that no rewind moves.
	 *
	 * @param stays whether the block itself stays; such things then stay in it
	 */
	static boolean canExchange(LevelChunk chunk, BlockPos pos, boolean stays) {
		if (chunk.getBlockEntity(pos) == null) {
			return true;
		}
		CompoundTag copy = take(chunk, pos);
		return copy != null && (stays || !StandProofHistory.hasProtectedContents(copy, chunk.getLevel().registryAccess()));
	}

	/**
	 * What a block held at a moment, with what no rewind moves as it is in the block now.
	 *
	 * @param now null if there is another block now, or none
	 */
	static CompoundTag asThen(TagBytes then, @Nullable CompoundTag now, HolderLookup.Provider registries) {
		CompoundTag copy = then.decode();
		StandProofHistory.restoreSlots(copy, now != null ? now : new CompoundTag(), registries);
		return copy;
	}

	/**
	 * What a block will hold, made and ready; the block itself has to stand there before it is put.
	 *
	 * @param copy what it was made from
	 */
	record Made(LevelChunk chunk, BlockPos pos, BlockEntity block, CompoundTag copy) {
		void put() {
			chunk.removeBlockEntity(pos);
			chunk.addAndRegisterBlockEntity(block);
			AreaRuntime.contentsChanged(chunk.getLevel(), pos);
			if (!isThere()) {
				throw new IllegalStateException("Could not fill the block at " + pos);
			}
		}

		boolean isThere() {
			return chunk.getBlockEntity(pos) == block && !block.isRemoved();
		}
	}

	/** Changes nothing yet. Null if nothing can be made of the copy, or if this block takes nothing of the kind. */
	@Nullable
	static Made make(LevelChunk chunk, BlockPos pos, BlockState state, CompoundTag copy) {
		BlockEntity block = BlockEntity.loadStatic(pos, state, copy, chunk.getLevel().registryAccess());
		if (block == null || !block.getType().isValid(state)) {
			reportOnce(state.getBlock(), "cannot be made again from its copy", null);
			return null;
		}
		return new Made(chunk, pos, block, copy);
	}

	/** Gives a block back what it held. Throws if it does not take it. */
	static void putBack(LevelChunk chunk, BlockPos pos, CompoundTag copy) {
		BlockWork.requireReplacement(chunk, pos, copy, chunk.getLevel().registryAccess());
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

	// ---- creatures and things

	/** Null if it cannot be copied. */
	@Nullable
	static EntityImage take(Entity entity) {
		return EntityImages.image(entity);
	}

	/** {@link #take(Entity)}, without the stacks there is only one of. */
	@Nullable
	static EntityImage takeForNote(Entity entity) {
		CompoundTag saved = EntityImages.save(entity);
		return saved != null ? EntityImages.image(entity, withoutSingleStacks(saved)) : null;
	}

	/**
	 * Somebody as they are at this moment, without what a rewind leaves alone. Null for those a moment does not know:
	 * spectators, Stands, and whoever cannot be copied.
	 */
	@Nullable
	static TrailMoment.Being takeForMoment(Entity entity) {
		ServerPlayer player = entity instanceof ServerPlayer known ? known : null;
		if (entity.isRemoved() || entity.isSpectator() || player == null && !EntityImages.concerns(entity)) {
			return null;
		}
		try {
			CompoundTag saved = save(entity);
			return saved == null ? null : new TrailMoment.Being(entity.getUUID(),
					EntityImages.image(entity, withoutKept(entity, saved)), TrailMoment.standsAt(entity).asLong(),
					player != null, isStandOut(entity), player != null ? inHand(player) : List.of());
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
		try {
			CompoundTag saved = save(entity);
			if (saved == null) {
				return null;
			}
			EntityImage image = EntityImages.image(entity, saved);
			CompoundTag comparable = withoutKept(entity, saved);
			boolean same = then.inHand().isEmpty() && then.standOut() == isStandOut(entity) && EntityImages.same(then.image(),
					comparable == saved ? image : EntityImages.image(entity, comparable), comparable);
			return new Present(image, saved, same);
		}
		catch (RuntimeException exception) {
			reportOnce(entity.getType(), "cannot be copied and stays as it is", exception);
			return null;
		}
	}

	@Nullable
	private static CompoundTag save(Entity entity) {
		return entity instanceof ServerPlayer player ? EntityImages.savePlayer(player) : EntityImages.saveOrThrow(entity);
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
		ListTag pos = rider.data().decode().getList("Pos", Tag.TAG_DOUBLE);
		boolean isThere = vehicle != null && vehicle.isAlive()
				&& vehicle.position().distanceToSqr(new Vec3(pos.getDouble(0), pos.getDouble(1), pos.getDouble(2))) < 4.0;
		return isThere ? rider : new EntityImage(rider.data(), rider.dimension(), null, rider.chunk());
	}

	/** The copy after something was taken out of its data; the same one if nothing was. */
	static EntityImage without(EntityImage copy, Predicate<CompoundTag> takeOut) {
		CompoundTag saved = copy.data().decode();
		return takeOut.test(saved)
				? new EntityImage(TagBytes.of(saved), copy.dimension(), copy.vehicle(), copy.chunk()) : copy;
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
		try {
			EntityImage comes = without(copy, takeOut);
			Entity made = EntityImages.create(comes, level.getServer(), -1L, null, null);
			// a thing that has nothing left to be, as an item without its stack, is removed the moment it is made
			return made != null && !made.isRemoved() && !(made instanceof HangingEntity && isHungOver(level, made, goes))
					? comes : null;
		}
		catch (RuntimeException exception) {
			reportOnce(kindOf(copy), "cannot be made from its copy and is left out", exception);
			return null;
		}
	}

	private static boolean isHungOver(ServerLevel level, Entity hanging, Predicate<Entity> goes) {
		return !level.getEntities(hanging, hanging.getBoundingBox(),
				other -> other instanceof HangingEntity && !goes.test(other)).isEmpty();
	}

	/** Whether a copy is that of a creature or of a thing that was set up, and not of something loose or in flight. */
	static boolean isLasting(ServerLevel level, EntityImage copy) {
		try {
			Entity made = EntityImages.create(copy, level.getServer(), -1L, null, null);
			return made != null && isLasting(made);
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
	 * Who comes gets back also what a rewind leaves as it is now: nobody else has it any more.
	 *
	 * @param kept that data as it was when they ended; null to take it from the copy
	 */
	static EntityWork.Creation creation(UUID uuid, EntityImage copy, @Nullable TagBytes kept) {
		return new EntityWork.Creation(uuid, copy,
				kept != null ? kept : AttachmentHistory.keptEntityData(copy.data().decode()));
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
			for (EntityWork.Creation creation : plan.creations) {
				reportRefusal(creation, plan.notTaken.get(creation.uuid()),
						"was not taken by the game or by another mod and is left out");
				reportRefusal(creation, plan.notSeated.get(creation.uuid()),
						"was not let back on what it rode and stays beside it");
			}
		}
	}

	private static void reportRefusal(EntityWork.Creation creation, @Nullable RuntimeException why, String what) {
		if (why != null) {
			reportOnce(kindOf(creation.image()), what, why);
		}
	}

	static void undoExchange(HistoryRuntime runtime, EntityWork.Plan plan) {
		EntityWork.undo(runtime, plan);
	}

	// ---- players

	/** The player gets a new body with everything the copy says; the old object is no longer theirs. */
	static void putBack(HistoryRuntime runtime, ServerPlayer player, EntityImage copy) {
		PlayerWork.reload(runtime, player, copy, null, null);
	}

	/**
	 * What a player holds outside everything the game saves: on the cursor, in the crafting grid, and in a menu that hands
	 * it back when it closes, as an anvil does.
	 */
	private static List<ItemStack> inHand(ServerPlayer player) {
		List<ItemStack> inHand = new ArrayList<>();
		addInHand(player.inventoryMenu, inHand);
		if (player.containerMenu != player.inventoryMenu) {
			addInHand(player.containerMenu, inHand);
		}
		return inHand.isEmpty() ? List.of() : inHand;
	}

	private static void addInHand(AbstractContainerMenu menu, List<ItemStack> into) {
		addInHand(menu.getCarried(), into);
		for (Slot slot : menu.slots) {
			// a slot nothing can be put into shows a result, which is not made before somebody takes it
			if (isHandedBack(slot.container) && slot.mayPlace(slot.getItem())) {
				addInHand(slot.getItem(), into);
			}
		}
	}

	private static void addInHand(ItemStack stack, List<ItemStack> into) {
		if (!stack.isEmpty() && !StandProofHistory.keepsStack(stack)) {
			into.add(stack.copy());
		}
	}

	/** Whether these slots are the menu's own and no block's, creature's or bag's. */
	private static boolean isHandedBack(@Nullable Container container) {
		if (container instanceof TransientCraftingContainer || container instanceof MerchantContainer) {
			return true;
		}
		Class<?> within = container instanceof SimpleContainer ? container.getClass().getEnclosingClass() : null;
		return within != null && AbstractContainerMenu.class.isAssignableFrom(within);
	}

	/**
	 * The copy of a player as they were at a moment, with what they held in hand put into free slots of their bag.
	 *
	 * @param noRoom gets what finds no free slot
	 */
	static EntityImage withInHand(TrailMoment.Being player, HolderLookup.Provider registries, List<ItemStack> noRoom) {
		EntityImage image = player.image();
		if (player.inHand().isEmpty()) {
			return image;
		}
		CompoundTag saved = image.data().decode();
		ListTag bag = saved.getList("Inventory", Tag.TAG_COMPOUND);
		BitSet used = new BitSet();
		for (int index = 0; index < bag.size(); index++) {
			used.set(bag.getCompound(index).getByte("Slot") & 255);
		}
		for (ItemStack stack : player.inHand()) {
			int free = used.nextClearBit(0);
			if (free >= Inventory.INVENTORY_SIZE) {
				noRoom.add(stack);
				continue;
			}
			used.set(free);
			CompoundTag slot = new CompoundTag();
			slot.putByte("Slot", (byte) free);
			bag.add(stack.save(registries, slot));
		}
		saved.put("Inventory", bag);
		return new EntityImage(TagBytes.of(saved), image.dimension(), image.vehicle(), image.chunk());
	}
}
