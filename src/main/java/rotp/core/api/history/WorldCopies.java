package rotp.core.api.history;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import rotp.core.subsystems.history.apply.CopiedBeings;
import rotp.core.subsystems.history.apply.CopiedBlocks;
import rotp.core.subsystems.history.apply.OpenMenus;
import rotp.core.subsystems.history.copy.BlockCopies;
import rotp.core.subsystems.history.copy.EntityCopies;
import rotp.core.subsystems.history.copy.Leftovers;
import rotp.core.subsystems.history.image.EntityImages;
import rotp.core.subsystems.history.image.ShownItems;
import rotp.core.subsystems.history.world.InMemoryEntities;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;

/**
 * Records a block with everything in it, or a being, and puts it back: for an ability that keeps a history of its own.
 * Every block and being can be recorded, those of other mods included. Each is taken in the first of these ways that is
 * enough for its type, and {@link CopyWay} says which it was:
 * <ol>
 * <li>its own saved data, once it is proved that the type reads all of it again;</li>
 * <li>beside that what can be seen from outside: items, fluids and energy, for a being also health, effects and
 * attributes;</li>
 * <li>the thing itself, which comes back alive if it left the world since.</li>
 * </ol>
 * What cannot come back even so is named once in the log and left out, and the rest goes on. Nothing is there twice:
 * contents are made equal to the record and never added to what is there, and what no longer fits lies beside its holder.
 *
 * <p>Server thread only; on another thread every method throws. Advertised as
 * {@link rotp.core.api.RotpAddonApi#FEATURE_WORLD_COPIES_V1}.</p>
 */
public final class WorldCopies {

	/**
	 * @param over items of the copy that did not fit into the entity; the caller lays them ({@link #lay}) once nothing takes
	 *             the step back any more
	 */
	public record MadeEntity(Entity entity, List<ItemStack> over) {}

	private WorldCopies() {}

	// ---- blocks

	/** The block there now; null where the level has no loaded chunk. Nothing in the world changes. */
	@Nullable
	public static BlockCopy takeBlock(ServerLevel level, BlockPos pos) {
		return takeBlock(level, pos, null);
	}

	/**
	 * For whoever looks at the same block again and again.
	 *
	 * @param last the copy taken there before; null if there is none
	 * @return that very copy as long as the block and what is in it still say the same
	 */
	@Nullable
	public static BlockCopy takeBlock(ServerLevel level, BlockPos pos, @Nullable BlockCopy last) {
		LevelChunk chunk = chunk(level, pos);
		if (chunk == null) {
			return null;
		}
		BlockState state = chunk.getBlockState(pos);
		CompoundTag data = state.hasBlockEntity() ? BlockCopies.take(chunk, pos) : null;
		BlockEntity object = BlockCopies.living(chunk, pos, data);
		if (last != null && last.isStill(pos, state, data, object)) {
			return last;
		}
		// a block entity may hand out what it goes on working with, as a campfire does with its progress
		return BlockCopy.of(chunk, pos, state, data != null ? data.copy() : null, object);
	}

	/**
	 * Those of the copies that would come back if they were put back now; a block that stands in two places goes or stays as
	 * one. Not where the chunk is not loaded, where a rewind may not touch what stands there, and where nothing can be made
	 * of the data. For a caller who settles something else by what goes back: {@link #prepareBlocks} leaves the others out
	 * by itself.
	 */
	public static List<BlockCopy> returnable(ServerLevel level, Collection<BlockCopy> copies, ProofItems proofItems) {
		requireServerThread(level);
		return CopiedBlocks.returnable(level, copies, proofItems == ProofItems.STAY);
	}

	/**
	 * Stages putting blocks back, all in one step. No block reacts while it runs and nothing drops: first every block is
	 * written, then each gets its block entity, then its contents, and the surroundings are told at the end. One that cannot
	 * come back is left out ({@link BlockRestore#leftOut}): it stays as it is, or what it held lies there. For a place named
	 * twice the last copy counts.
	 *
	 * <p>Block entities are replaced. A menu of another mod that a player has open near one may go on showing the old one, so
	 * it is closed and what lies in it goes to the player. A caller who records players closes their menus before that.</p>
	 */
	public static BlockRestore prepareBlocks(ServerLevel level, Collection<BlockCopy> copies, ProofItems proofItems) {
		requireServerThread(level);
		return new CopiedBlocks(level, copies, proofItems == ProofItems.STAY);
	}

	// ---- beings

	/**
	 * Whether a history of the world records the entity. Not a player and not a Stand, which have ways of their own; not one
	 * a data pack exempts ({@link #isExempt}); and not what the game never saves (a projectile of an ability, an effect)
	 * unless it is a creature of another mod: that belongs to whoever made it. Asks the type only, so on any thread.
	 */
	public static boolean isRecorded(Entity entity) {
		return EntityImages.concerns(entity) && !EntityCopies.isMakers(entity);
	}

	/** Whether a data pack keeps the entity's type out of all history ({@code jojo_ripples:history_exempt}): no rewind touches it. */
	public static boolean isExempt(Entity entity) {
		return entity.getType().is(EntityImages.EXEMPT);
	}

	/**
	 * The entity as it is now, in its level or as it leaves it. Null for a player, whose saved data is only a part of them,
	 * and for an entity that fails before it has written even its place.
	 */
	@Nullable
	public static EntityCopy takeEntity(Entity entity) {
		requireServerThread(entity.level() instanceof ServerLevel level ? level : null);
		CompoundTag data = entity instanceof Player ? null : EntityCopies.takeToKeep(entity);
		return data != null ? EntityCopy.of(data, entity) : null;
	}

	/**
	 * Gives an entity the state of a copy, and it stays the object it is. Unlike {@link Entity#load} it gives up what it got
	 * since: effects, attributes, attachments, a name, a lead, what it holds. Its UUID stays, its Stand that is out stays
	 * out, and one that stopped time holds is held where it stands now. Whom it hunts and rides is no part of a copy.
	 *
	 * <p>A few types leave something alone when they read data: a lit creeper goes on burning. {@link #putBack} sees to
	 * that. In its level the entity moves at once, so the chunk of its place in the copy has to be loaded.</p>
	 *
	 * @param proofItems with {@link ProofItems#STAY} its attachments that no rewind touches stay too
	 * @return the items that did not fit into it; the caller lays them ({@link #lay}) once nothing takes the step back
	 * @throws IllegalArgumentException for a player, and for a copy of another type or dimension
	 */
	public static List<ItemStack> load(Entity entity, EntityCopy copy, ProofItems proofItems) {
		requireFor(entity, copy);
		return CopiedBeings.load(entity, copy, proofItems == ProofItems.STAY);
	}

	/**
	 * Puts an entity that is in its level back to a copy: as {@link #load}, but where its type leaves something alone a new
	 * entity with the same UUID takes its place, with its riders and its seat. Not while its Stand is out. Whoever keeps the
	 * entity asks for it by its UUID afterwards, or takes it from the answer.
	 *
	 * @throws IllegalArgumentException for a player, for a copy of another type or dimension, and for an entity that is gone
	 */
	public static MadeEntity putBack(Entity entity, EntityCopy copy, ProofItems proofItems) {
		requireFor(entity, copy);
		if (entity.isRemoved()) {
			throw new IllegalArgumentException("For one that is gone there is makeEntity: " + entity);
		}
		return CopiedBeings.putBack(entity, copy, proofItems == ProofItems.STAY);
	}

	/**
	 * The entity a copy was taken of as it is in memory now, in whatever dimension, also if it is another object by now. Null
	 * if it is gone, or waits in a chunk that is not loaded.
	 */
	@Nullable
	public static Entity findEntity(MinecraftServer server, EntityCopy copy) {
		requireServerThread(server.overworld());
		UUID uuid = EntityImages.uuidOf(copy.data());
		return uuid != null ? InMemoryEntities.find(server, uuid) : null;
	}

	/**
	 * An entity for a copy of one that is gone: a new one, or the entity itself where a new one would lack all that is its
	 * type's own. It is not in the level yet, the caller adds it ({@link #addEntity}) in the same tick. If the caller's step
	 * fails, it goes by {@link #takeOut} and not by {@link Entity#discard}, with which a chest boat spills.
	 *
	 * <p>One that nobody saw end may wait in a chunk that is not loaded. If the new one is still there when the tick is over,
	 * the stored one does not load any more: there is one.</p>
	 *
	 * @return null as long as {@link #findEntity} finds one, if the type is gone or refuses the data, and for one the game
	 *         never saves whose object is not at hand
	 * @throws IllegalArgumentException for a copy of another dimension
	 */
	@Nullable
	public static MadeEntity makeEntity(ServerLevel level, EntityCopy copy, ProofItems proofItems) {
		requireServerThread(level);
		requireDimension(level, copy);
		return CopiedBeings.make(level, copy, proofItems == ProofItems.STAY);
	}

	/**
	 * Brings an entity of {@link #makeEntity} into its level. It was there at the mark: a mod that turns newcomers away hears
	 * of it and is not obeyed.
	 *
	 * @return false if it is not in the level all the same: one with its UUID is, or it was taken out at once
	 */
	public static boolean addEntity(Entity entity) {
		requireServerThread(entity.level() instanceof ServerLevel level ? level : null);
		return CopiedBeings.enter(entity);
	}

	/**
	 * Whether {@link #makeEntity} gives an entity once the one the copy was taken of is gone: to be asked before letting go
	 * of it. Nothing is left of the trial.
	 *
	 * @throws IllegalArgumentException for a copy of another dimension
	 */
	public static boolean canMake(ServerLevel level, EntityCopy copy) {
		requireServerThread(level);
		requireDimension(level, copy);
		return CopiedBeings.canMake(level, copy);
	}

	/**
	 * Takes an entity that was not there at the mark out of its level. Nothing falls: the record has what it holds or carries
	 * where it lay then. Not for a player.
	 *
	 * @return the items proof against Stands that it held, none in its box; of one that is gone already none. A caller who
	 *         goes by {@link ProofItems#STAY} lays them where it was ({@link #lay}) once nothing takes the step back, for no
	 *         record brings them back
	 */
	public static List<ItemStack> takeOut(Entity entity) {
		requireServerThread(entity.level() instanceof ServerLevel level ? level : null);
		if (entity instanceof Player) {
			throw new IllegalArgumentException("A player is not taken out of the world");
		}
		return CopiedBeings.takeOut(entity);
	}

	/**
	 * For a caller who records players and puts them back: closes a menu of another mod that the player has open, and what
	 * lies in it goes to the player. Nobody knows which slots of such a menu hold something and which only show it, so it is
	 * closed before the record is taken that takes the step back. A menu of the game stays open.
	 */
	public static void closeMenuOfAnotherMod(ServerPlayer player) {
		requireServerThread(player.serverLevel());
		OpenMenus.closeOfAnotherMod(player);
	}

	/** Lays items down where their holder stands or stood; for what did not fit into it. */
	public static void lay(ServerLevel level, Vec3 at, List<ItemStack> stacks) {
		requireServerThread(level);
		Leftovers.lay(level, at, stacks);
	}

	// ---- what is only shown

	/**
	 * Names saved data that shows an item nobody can take there: a list of what somebody threw away, a being that looks like
	 * an item lying there. All that reads as a stack in the data of a block, a being or a player counts as held by it, so a
	 * history that settles who has what would hand out such an item, or find one missing. Once during mod initialization, on
	 * any thread.
	 *
	 * @param names of entries, at whatever depth they stand (an attachment is saved under its id), and ids of entity or
	 *              block entity types that hold nothing at all
	 */
	public static void nameShownItems(String... names) {
		for (String name : names) {
			ShownItems.add(name);
		}
	}

	/**
	 * {@link #nameShownItems} for an entry that others may use for what they really hold.
	 *
	 * @param name   of the entry
	 * @param inside whether it only shows something in the data it stands in directly, which the caller may not change
	 */
	public static void nameShownItem(String name, Predicate<CompoundTag> inside) {
		ShownItems.add(name, inside);
	}

	private static void requireFor(Entity entity, EntityCopy copy) {
		ServerLevel level = entity.level() instanceof ServerLevel server ? server : null;
		requireServerThread(level);
		String type = EntityType.getKey(entity.getType()).toString();
		if (entity instanceof Player || !type.equals(copy.data().getString("id"))) {
			throw new IllegalArgumentException("Not a copy of " + type + ": " + copy.data().getString("id"));
		}
		requireDimension(level, copy);
	}

	private static void requireDimension(ServerLevel level, EntityCopy copy) {
		if (copy.dimension() != null && !copy.dimension().equals(level.dimension())) {
			throw new IllegalArgumentException("A copy of " + copy.data().getString("id") + " in " + copy.dimension().location()
					+ " is not for " + level.dimension().location());
		}
	}

	@Nullable
	private static LevelChunk chunk(ServerLevel level, BlockPos pos) {
		requireServerThread(level);
		return level.isOutsideBuildHeight(pos) ? null : level.getChunkSource().getChunkNow(
				SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
	}

	private static void requireServerThread(@Nullable ServerLevel level) {
		if (level == null || !level.getServer().isSameThread()) {
			throw new IllegalStateException("Blocks and beings are recorded and put back on the server thread only");
		}
	}
}
