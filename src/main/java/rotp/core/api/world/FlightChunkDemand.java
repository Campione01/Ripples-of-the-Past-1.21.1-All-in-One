package rotp.core.api.world;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CopyOnWriteArrayList;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import rotp.core.mixin.timeflow.DistanceManagerFlightTransitAccessor;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkLevel;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ChunkResult;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;

/** Server-thread declarations and observations for flight with a deferred player chunk source. */
public final class FlightChunkDemand {
	private static final Logger LOGGER = LogUtils.getLogger();
	private static final List<RegisteredProvider> PROVIDERS = new CopyOnWriteArrayList<>();

	private FlightChunkDemand() {}

	/** Callbacks must return promptly. They may observe their own scheduler's state from the server thread. */
	public interface Provider {
		/** Called for every chunk crossed by the segment. Equal endpoints query entry at that position. */
		default boolean allowsTransit(ServerLevel level, ChunkPos chunk, Vec3 from, Vec3 to) {
			return true;
		}

		/** Additional demands in the landing region and readiness of any provider-owned work there. */
		default LandingDemand landingDemand(ServerLevel level, ChunkPos center) {
			return LandingDemand.READY;
		}
	}

	/** An already scheduled dependency. A demand does not create a chunk ticket. */
	public record ChunkRequirement(ChunkPos chunk, ChunkStatus generation, FullChunkStatus ticking) {
		public ChunkRequirement {
			Objects.requireNonNull(chunk);
			Objects.requireNonNull(generation);
			Objects.requireNonNull(ticking);
		}
	}

	public record LandingDemand(List<ChunkRequirement> chunks, boolean ready) {
		public static final LandingDemand READY = new LandingDemand(List.of(), true);

		public LandingDemand {
			chunks = List.copyOf(chunks);
		}
	}

	@FunctionalInterface
	public interface Registration extends AutoCloseable {
		@Override
		void close();
	}

	public static synchronized Registration register(ResourceLocation id, Provider provider) {
		Objects.requireNonNull(id);
		Objects.requireNonNull(provider);
		if (PROVIDERS.stream().anyMatch(entry -> entry.id().equals(id))) {
			throw new IllegalStateException("Duplicate flight chunk demand provider: " + id);
		}
		RegisteredProvider registration = new RegisteredProvider(id, provider);
		PROVIDERS.add(registration);
		return () -> PROVIDERS.removeIf(entry -> entry == registration);
	}

	public static boolean allowsSegment(ServerLevel level, Vec3 from, Vec3 to) {
		if (PROVIDERS.isEmpty()) {
			return true;
		}
		ChunkPos start = new ChunkPos(BlockPos.containing(from));
		ChunkPos end = new ChunkPos(BlockPos.containing(to));
		if (start.equals(end)) {
			return allowsTransit(level, start, from, to);
		}
		Vec3 startGrid = new Vec3(from.x / 16.0, 0.0, from.z / 16.0);
		Vec3 endGrid = new Vec3(to.x / 16.0, 0.0, to.z / 16.0);
		return BlockGetter.traverseBlocks(startGrid, endGrid, level,
				(world, cell) -> allowsTransit(world, new ChunkPos(cell.getX(), cell.getZ()), from, to) ? null : false,
				world -> true);
	}

	private static boolean allowsTransit(ServerLevel level, ChunkPos chunk, Vec3 from, Vec3 to) {
		for (RegisteredProvider entry : PROVIDERS) {
			try {
				if (!entry.provider().allowsTransit(level, chunk, from, to)) {
					return false;
				}
			}
			catch (RuntimeException error) {
				LOGGER.debug("Flight transit policy {} failed for {}", entry.id(), chunk, error);
				return false;
			}
		}
		return true;
	}

	public static boolean landingReady(ServerLevel level, ChunkPos center, int maximumRadius) {
		for (RegisteredProvider entry : PROVIDERS) {
			try {
				LandingDemand demand = entry.provider().landingDemand(level, center);
				if (!demand.ready()) {
					return false;
				}
				for (ChunkRequirement chunk : demand.chunks()) {
					if (chunk.chunk().getChessboardDistance(center) > maximumRadius || !statusReady(level, chunk)) {
						return false;
					}
				}
			}
			catch (RuntimeException error) {
				LOGGER.debug("Flight landing demand {} failed for {}", entry.id(), center, error);
				return false;
			}
		}
		return true;
	}

	/** Observes the existing generation and runtime completions. Ticket levels alone are insufficient. */
	public static boolean statusReady(ServerLevel level, ChunkRequirement requirement) {
		ChunkHolder holder = level.getChunkSource().chunkMap.getVisibleChunkIfPresent(requirement.chunk().toLong());
		if (holder == null || !holder.getFullStatus().isOrAfter(requirement.ticking())) {
			return false;
		}
		try {
			if (holder.getChunkIfPresent(requirement.generation()) == null) {
				return false;
			}
			return switch (requirement.ticking()) {
				case INACCESSIBLE -> true;
				case FULL -> hasChunk(holder.getFullChunkFuture());
				case BLOCK_TICKING -> hasChunk(holder.getTickingChunkFuture());
				case ENTITY_TICKING -> hasChunk(holder.getEntityTickingChunkFuture());
			};
		}
		catch (CancellationException | CompletionException error) {
			return false;
		}
	}

	private static boolean hasChunk(CompletableFuture<ChunkResult<LevelChunk>> completion) {
		ChunkResult<LevelChunk> result = completion.getNow(null);
		return result != null && result.isSuccess();
	}

	/** Observes what the normal chunk sender could send, without scheduling chunk work. */
	@Nullable
	public static LevelChunk chunkToSend(ServerLevel level, ChunkPos chunk) {
		try {
			return level.getChunkSource().chunkMap.getChunkToSend(chunk.toLong());
		}
		catch (CancellationException | CompletionException error) {
			return null;
		}
	}

	/** Proof of vanilla source handover. A loader without observable player tickets can use a bounded lease. */
	public static boolean hasNormalPlayerSource(ServerPlayer player, List<ChunkPos> requiredChunks) {
		ChunkMap chunkMap = player.serverLevel().getChunkSource().chunkMap;
		if (!(chunkMap.getDistanceManager() instanceof DistanceManagerFlightTransitAccessor access)) {
			return false;
		}
		ChunkPos center = player.chunkPosition();
		var players = access.jojo_ripples$flightPlayersPerChunk().get(center.toLong());
		if (players == null || !players.contains(player) || requiredChunks.isEmpty()) {
			return false;
		}
		for (ChunkPos chunk : requiredChunks) {
			var tickets = access.jojo_ripples$flightTickets().get(chunk.toLong());
			if (tickets == null || tickets.stream().noneMatch(ticket -> ticket.getType() == TicketType.PLAYER
					&& ticket.getTicketLevel() <= ChunkLevel.byStatus(FullChunkStatus.ENTITY_TICKING))) {
				return false;
			}
		}
		return true;
	}

	private record RegisteredProvider(ResourceLocation id, Provider provider) {}
}
