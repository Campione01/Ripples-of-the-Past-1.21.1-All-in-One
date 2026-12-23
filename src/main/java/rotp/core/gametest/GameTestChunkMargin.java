package rotp.core.gametest;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import rotp.core.mixin.history.ServerLevelHistoryAccessor;

import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.gametest.framework.StructureUtils;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** Holds the chunks fixtures can reach before the GameTest runner starts the batch. */
public final class GameTestChunkMargin {
	private static final int BLOCKS = 2 * 16;
	// Radius two is ticket level 31, which ticks entities.
	private static final int TICKET_RADIUS = 2;
	private static final TicketType<UUID> TICKET = TicketType.create("rotp_gametest_margin", Comparator.<UUID>naturalOrder());
	private static final long WAIT_NANOS = TimeUnit.SECONDS.toNanos(30);
	private static final Set<TestFunction> OPTED_OUT = Collections.newSetFromMap(new IdentityHashMap<>());
	private static final Map<GameTestInfo, Region> ACTIVE = new IdentityHashMap<>();

	private GameTestChunkMargin() {}

	public static BoundingBox around(BoundingBox structureBounds) {
		return structureBounds.inflatedBy(BLOCKS);
	}

	public static void optOut(TestFunction function) {
		OPTED_OUT.add(function);
	}

	static boolean supports(Class<? extends MinecraftServer> serverType) {
		return GameTestServer.class.isAssignableFrom(serverType);
	}

	public static void prepare(ServerLevel level, Collection<GameTestInfo> tests) {
		if (!supports(level.getServer().getClass())) {
			return;
		}

		ServerChunkCache cache = level.getChunkSource();
		Set<ChunkPos> footprint = new LinkedHashSet<>();
		for (GameTestInfo test : tests) {
			if (OPTED_OUT.contains(test.getTestFunction()) || ACTIVE.containsKey(test)) {
				continue;
			}
			BoundingBox structure = StructureUtils.getStructureBoundingBox(test.getStructureBlockEntity());
			Region region = new Region(cache, UUID.randomUUID(), around(structure).intersectingChunks().toList());
			ACTIVE.put(test, region);
			region.addTickets();
			footprint.addAll(region.chunks());
		}

		List<ChunkPos> pending = await(level, footprint);
		if (!pending.isEmpty()) {
			throw new IllegalStateException("GameTest margin did not reach entity ticking: " + pending);
		}
	}

	/**
	 * Waits in real time, and no game tick passes, until the chunks tick their entities and their block entities. The
	 * latter also wait for a chunk's entity file (LevelChunk.isTicking): it is read off the thread, unpacked by a task of
	 * the server and taken over by the entity manager, both of which come between two ticks otherwise.
	 *
	 * @return the chunks that did not get there in half a minute
	 */
	static List<ChunkPos> await(ServerLevel level, Collection<ChunkPos> chunks) {
		long end = System.nanoTime() + WAIT_NANOS;
		List<ChunkPos> pending = new ArrayList<>(chunks);
		level.getServer().managedBlock(() -> {
			boolean worked = true;
			while (worked) {
				worked = level.getChunkSource().pollTask();
			}
			((ServerLevelHistoryAccessor) level).jojo_ripples$entityManager().tick();
			pending.removeIf(chunk -> level.isPositionEntityTicking(chunk.getWorldPosition())
					&& level.areEntitiesLoaded(chunk.toLong()));
			return pending.isEmpty() || System.nanoTime() > end;
		});
		return pending;
	}

	public static void release(GameTestInfo test) {
		Region region = ACTIVE.remove(test);
		if (region != null) {
			region.removeTickets();
		}
	}

	public static void release(Iterable<GameTestInfo> tests) {
		tests.forEach(GameTestChunkMargin::release);
	}

	static boolean holdsMargin(GameTestInfo test) {
		return ACTIVE.containsKey(test);
	}

	private record Region(ServerChunkCache cache, UUID id, List<ChunkPos> chunks) {
		void addTickets() {
			chunks.forEach(chunk -> cache.addRegionTicket(TICKET, chunk, TICKET_RADIUS, id));
		}

		void removeTickets() {
			chunks.forEach(chunk -> cache.removeRegionTicket(TICKET, chunk, TICKET_RADIUS, id));
		}
	}
}
