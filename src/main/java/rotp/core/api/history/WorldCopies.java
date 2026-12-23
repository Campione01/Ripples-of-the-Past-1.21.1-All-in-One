package rotp.core.api.history;

import java.util.Collection;
import java.util.List;

import javax.annotation.Nullable;

import rotp.core.subsystems.history.apply.CopiedBlocks;
import rotp.core.subsystems.history.copy.BlockCopies;
import rotp.core.subsystems.history.copy.EntityCopies;
import rotp.core.subsystems.history.copy.Leftovers;
import rotp.core.subsystems.history.image.EntityImages;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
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
	 * one. Not where the chunk is not loaded, where a rewind may not touch what stands there or what that holds, and where
	 * nothing can be made of the data. For a caller who settles something else by what goes back: {@link #prepareBlocks}
	 * leaves the others out by itself.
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
	 * Whether a history of the world records the entity. Not a player and not a Stand, which have ways of their own; not a
	 * type that a data pack exempts ({@code jojo_ripples:history_exempt}); and not what the game never saves (a projectile of
	 * an ability, an effect) unless it is a creature of another mod: that belongs to whoever made it. Asks the type only, so
	 * on any thread.
	 */
	public static boolean isRecorded(Entity entity) {
		return EntityImages.concerns(entity) && !EntityCopies.isMakers(entity);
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
	 * Gives an entity the state of a copy, as {@link Entity#load} does: effects and attachments it got since stay unless the
	 * caller takes them off before. An entity whose data is not enough takes back what the copy has beside it too, and gives
	 * up what it got since.
	 *
	 * @return the items of the copy that did not fit into it
	 */
	public static List<ItemStack> load(Entity entity, EntityCopy copy) {
		requireServerThread(entity.level() instanceof ServerLevel level ? level : null);
		if (EntityCopies.inParts(copy.data())) {
			return EntityCopies.restore(entity, copy.data());
		}
		entity.load(copy.data().copy());
		return List.of();
	}

	/**
	 * An entity for a copy of one that is gone: a new one, or the entity itself where a new one would lack all that is its
	 * type's own. It is not in the level yet, the caller adds it. Null if its type is gone or refuses the data, and for one
	 * the game never saves whose object is not at hand.
	 */
	@Nullable
	public static MadeEntity makeEntity(ServerLevel level, EntityCopy copy) {
		requireServerThread(level);
		Entity object = goneFrom(level, copy);
		if (object != null) {
			object.revive();
			return new MadeEntity(object, EntityCopies.restore(object, copy.data()));
		}
		EntityCopies.Made made = EntityCopies.make(copy.data(), level);
		return made != null ? new MadeEntity(made.being(), made.over()) : null;
	}

	/** Whether {@link #makeEntity} would give an entity now. Nothing is left of the trial. */
	public static boolean canMake(ServerLevel level, EntityCopy copy) {
		requireServerThread(level);
		return goneFrom(level, copy) != null || EntityCopies.canMake(copy.data(), level);
	}

	/** Lays items down where their holder stands or stood; for what did not fit into it. */
	public static void lay(ServerLevel level, Vec3 at, List<ItemStack> stacks) {
		requireServerThread(level);
		Leftovers.lay(level, at, stacks);
	}

	/** One that only left with its chunk or for another level is still somewhere. */
	@Nullable
	private static Entity goneFrom(ServerLevel level, EntityCopy copy) {
		Entity object = copy.object();
		Entity.RemovalReason reason = object != null ? object.getRemovalReason() : null;
		return reason != null && reason.shouldDestroy() && object.level() == level ? object : null;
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
