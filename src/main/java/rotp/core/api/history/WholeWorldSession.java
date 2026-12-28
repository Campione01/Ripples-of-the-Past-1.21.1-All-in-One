package rotp.core.api.history;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

/**
 * A session that can put the whole world back to its mark: every level, every player, and the saved data on blocks,
 * block entities, entities, players and chunks. Terrain generated after the mark stays.
 */
public interface WholeWorldSession extends HistorySession {

	/**
	 * Stages a rewind to the mark. It changes nothing. Call it from {@link WorldHistory#runAtSafePoint}: outside a safe
	 * point the transaction is refused.
	 */
	RewindTransaction prepareRewind(RewindRequest request);

	/**
	 * Whether a rewind, as things stand, puts that chunk and what stands in it back to the mark. Always true under
	 * {@link WholeWorldRequest.Range#ALL_LOADED}; under {@link WholeWorldRequest.Range#NEAR_PLAYERS} once a player has
	 * had the chunk in his view since the mark; under {@link WholeWorldRequest.Range#SQUARE} for the chunks of the
	 * square. For an add-on that records beside the session and must keep to the same reach. False before the mark is
	 * taken and after the session closed.
	 */
	boolean reaches(ResourceKey<Level> dimension, ChunkPos chunk);

	/**
	 * The players a rewind, as things stand, takes back if the request leaves out nobody; by UUID, those who have logged
	 * off since among them. Under {@link WholeWorldRequest.Range#SQUARE} those who were in the square at some time since
	 * the mark, else everybody who was online then or later. Empty before the mark is taken and after the session closed.
	 */
	Set<UUID> playersReached();

	/**
	 * Creatures and things in memory that a rewind, as things stand, fetches back from outside the square if the request
	 * leaves out nobody: they were in it at the mark or came in since, and have left it. No players. What has gone out of
	 * memory with its chunk is not among them. Goes through all entities of the server, on the server thread. Empty under
	 * any range but {@link WholeWorldRequest.Range#SQUARE}, before the mark is taken and after the session closed.
	 */
	List<Entity> beingsAway();

	/**
	 * What this session knows of creatures and things, wherever they are now, out of memory with their chunk too: those it
	 * noted, at the mark or as they came in later, and those born or made in its reach since and not gone again. No players.
	 * Reads the saved form of each anew: call it once and keep the list. Server thread. Empty before the mark is taken and
	 * after the session closed.
	 */
	List<Being> beings();

	/**
	 * @param kind null if born or made since: ask the level by the id
	 * @param then as saved when it was noted, a copy; null if born or made since
	 * @param gone whether it was killed or taken out of the world since, and not merely out of memory with its chunk
	 */
	record Being(UUID id, @Nullable EntityType<?> kind, @Nullable CompoundTag then, boolean gone) {}
}
