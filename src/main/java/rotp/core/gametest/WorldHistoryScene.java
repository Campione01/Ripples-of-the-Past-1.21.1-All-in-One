package rotp.core.gametest;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import javax.annotation.Nullable;

import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;

import rotp.core.api.history.HistorySession;
import rotp.core.api.history.OpenResult;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.RewindSummary;
import rotp.core.api.history.RewindTransaction;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.time.TimeImmunities;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;
import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.uniqueness.StandUniqueness;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.Clearable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.EventHooks;

/**
 * What the world-history game tests share. A whole-world rewind acts on every level, so each of those tests runs in a
 * batch of its own; the scene closes its sessions and takes its players out however the test ends, with the records of
 * their Stands, because an open session or a player left behind would change every later test.
 */
final class WorldHistoryScene implements GameTestListener {
	private record BlockExemption(ServerLevel level, WholeWorldSession session, Set<BlockPos> positions) {}
	@Nullable private static BlockExemption blockExemption;
	private static boolean blockRuleRegistered;

	final GameTestHelper helper;
	final ServerLevel level;
	final MinecraftServer server;
	private final List<HistorySession> sessions = new ArrayList<>();
	private final List<UUID> players = new ArrayList<>();
	private final List<Runnable> afterTest = new ArrayList<>();
	/** What the scene's players were sent, in order: their connections drop it, and a test may look at it. */
	final List<Packet<?>> sentToPlayers = new ArrayList<>();

	/** What the last rewind queued through {@link #rewind} came to; null until it ran. */
	@Nullable RewindSummary summary;
	@Nullable String rewindFailure;

	WorldHistoryScene(GameTestHelper helper) {
		this.helper = helper;
		this.level = helper.getLevel();
		this.server = level.getServer();
		helper.testInfo.addListener(this);
		// what an earlier batch left at this place (a dropped item, a mob) would be part of this scene's mark
		takeOutEntities();
	}

	BlockPos at(int x, int y, int z) {
		return helper.absolutePos(new BlockPos(x, y, z));
	}

	/** A stone floor under the scene, one block below y. */
	void floor(int y) {
		for (int x = 0; x <= 4; x++) {
			for (int z = 0; z <= 4; z++) {
				level.setBlockAndUpdate(at(x, y - 1, z), Blocks.STONE.defaultBlockState());
			}
		}
	}

	/** Runs when the test has ended, however it ended. */
	void afterTest(Runnable step) {
		afterTest.add(step);
	}

	void exemptBlocksAtMark(WholeWorldSession session, BlockPos... positions) {
		if (!blockRuleRegistered) {
			TimeImmunities.registerRewindBlocks(JojoMod.resLoc("gametest_world_history"), (level, pos, point, rewinder) -> {
				BlockExemption active = blockExemption;
				return active != null && active.level() == level && active.positions().contains(pos)
						&& point == active.session().markGameTime()
						&& rewinder.source().equals(active.session().source())
						&& HistoryRuntime.of(level.getServer()).rewindingWorld();
			});
			blockRuleRegistered = true;
		}
		blockExemption = new BlockExemption(level, session, Set.of(positions));
		afterTest(() -> blockExemption = null);
	}

	// the batches' cells share their place in the world: the next scene must not find this one's blocks and entities
	private void wipe() {
		BlockPos low = at(-1, 0, -1);
		BlockPos high = at(5, 5, 5);
		for (BlockPos pos : BlockPos.betweenClosed(low, high)) {
			if (!level.getBlockState(pos).isAir()) {
				Clearable.tryClear(level.getBlockEntity(pos));
				level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
		}
		takeOutEntities();
	}

	private void takeOutEntities() {
		AABB box = AABB.encapsulatingFullBlocks(at(-1, 0, -1), at(5, 5, 5)).inflate(2.0);
		for (Entity entity : level.getEntities((Entity) null, box, entity -> !(entity instanceof Player))) {
			entity.discard();
		}
	}

	WholeWorldSession open(String name) {
		return open(WholeWorldRequest.of(JojoMod.resLoc("gametest_" + name), null));
	}

	WholeWorldSession open(WholeWorldRequest request) {
		OpenResult<WholeWorldSession> result = WorldHistory.openWholeWorld(server, request);
		helper.assertTrue(result.opened(), "the whole-world session must open, was refused: " + result.refusal());
		sessions.add(result.session());
		return result.session();
	}

	void track(HistorySession session) {
		sessions.add(session);
	}

	/** A real server player in the player list, standing at the given place of the scene. */
	ServerPlayer player(double x, double y, double z) {
		ServerPlayer player = online(new GameProfile(UUID.randomUUID(), "test-history-player"), false);
		BlockPos origin = helper.absolutePos(BlockPos.ZERO);
		player.teleportTo(level, origin.getX() + x, origin.getY() + y, origin.getZ() + z, 0.0F, 0.0F);
		player.setNoGravity(true);
		return player;
	}

	/** The same player logging in again: his file is read and the login is announced, as for any login. */
	ServerPlayer login(GameProfile profile) {
		ServerPlayer player = online(profile, true);
		EventHooks.firePlayerLoggedIn(player);
		return player;
	}

	// GameTestHelper.makeMockServerPlayerInLevel cannot be used here: the game's own login sends this mod's payloads,
	// which a connection without a negotiated client refuses. So the player gets a connection that drops what it is
	// sent, and the game's own respawn puts him into the player list.
	private ServerPlayer online(GameProfile profile, boolean fromFile) {
		ServerPlayer seed = new ServerPlayer(server, level, profile, ClientInformation.createDefault());
		seed.connection = new SilentConnection(server, seed, sentToPlayers);
		if (fromFile) {
			server.getPlayerList().load(seed);
		}
		level.addNewPlayer(seed);
		players.add(profile.getId());
		ServerPlayer player = server.getPlayerList().respawn(seed, true, Entity.RemovalReason.CHANGED_DIMENSION);
		player.connection.player = player;
		return player;
	}

	private static final class SilentConnection extends ServerGamePacketListenerImpl {
		private final List<Packet<?>> sent;

		SilentConnection(MinecraftServer server, ServerPlayer player, List<Packet<?>> sent) {
			super(server, openConnection(), player, CommonListenerCookie.createInitial(player.getGameProfile(), false));
			this.sent = sent;
		}

		// as GameTestHelper.makeMockServerPlayerInLevel: a live channel, so channel lookups do not fail
		private static Connection openConnection() {
			Connection connection = new Connection(PacketFlow.SERVERBOUND);
			new EmbeddedChannel(connection);
			return connection;
		}

		@Override
		public void send(Packet<?> packet, @Nullable PacketSendListener listener) {
			sent.add(packet);
		}
	}

	@Nullable
	ServerPlayer online(UUID uuid) {
		return server.getPlayerList().getPlayer(uuid);
	}

	/** Runs the step in the first tick, from this one on, in which the condition holds; fails the test after the wait. */
	void when(BooleanSupplier condition, int maxTicks, String what, Runnable step) {
		if (condition.getAsBoolean()) {
			step.run();
		}
		else if (maxTicks <= 0) {
			helper.fail("did not happen in time: " + what);
		}
		else {
			helper.runAfterDelay(1, () -> when(condition, maxTicks - 1, what, step));
		}
	}

	/** Queues a rewind for this tick's safe point; {@link #summary} or {@link #rewindFailure} is set when it ran. */
	void rewind(WholeWorldSession session, RewindRequest request) {
		summary = null;
		rewindFailure = null;
		boolean queued = WorldHistory.runAtSafePoint(server, () -> {
			RewindTransaction rewind = session.prepareRewind(request);
			if (!rewind.ready()) {
				rewindFailure = "refused: " + rewind.refusal();
			}
			else if (!rewind.run()) {
				rewindFailure = "the rewind failed and was taken back";
			}
			else {
				summary = rewind.summary();
			}
		});
		helper.assertTrue(queued, "the safe point must take the work");
	}

	RewindSummary rewound() {
		helper.assertTrue(rewindFailure == null, "the rewind must run: " + rewindFailure);
		helper.assertTrue(summary != null, "the rewind queued a tick ago must have run at that tick's safe point");
		return summary;
	}

	int itemsAround() {
		AABB box = new AABB(at(-2, -2, -2).getCenter(), at(7, 7, 7).getCenter());
		return level.getEntitiesOfClass(ItemEntity.class, box, Entity::isAlive).size();
	}

	private void cleanUp() {
		for (HistorySession session : sessions) {
			session.close();
		}
		sessions.clear();
		for (UUID uuid : players) {
			ServerPlayer player = server.getPlayerList().getPlayer(uuid);
			if (player != null) {
				server.getPlayerList().remove(player);
			}
			forgetFiles(uuid);
		}
		afterTest.forEach(Runnable::run);
		afterTest.clear();
		// after the test's own steps, which may put back records saved while the players were online
		players.forEach(this::forgetStandRecords);
		players.clear();
		wipe();
	}

	// the world keeps an offline player's Stand: one left here would keep it from the mobs of every later test and run
	private void forgetStandRecords(UUID uuid) {
		StandUniqueness.releaseAll(server, uuid);
		StandHolders.get(server).setHeld(uuid, null);
	}

	// the game test world is kept between runs: a player who left wrote his files into it
	private void forgetFiles(UUID uuid) {
		Path playerData = server.getWorldPath(LevelResource.PLAYER_DATA_DIR);
		for (Path file : List.of(playerData.resolve(uuid + ".dat"), playerData.resolve(uuid + ".dat_old"),
				server.getWorldPath(LevelResource.PLAYER_STATS_DIR).resolve(uuid + ".json"),
				server.getWorldPath(LevelResource.PLAYER_ADVANCEMENTS_DIR).resolve(uuid + ".json"))) {
			try {
				Files.deleteIfExists(file);
			}
			catch (IOException exception) {
				// left for the next run
			}
		}
	}

	@Override
	public void testStructureLoaded(GameTestInfo test) {}

	@Override
	public void testPassed(GameTestInfo test, GameTestRunner runner) {
		cleanUp();
	}

	@Override
	public void testFailed(GameTestInfo test, GameTestRunner runner) {
		cleanUp();
	}

	@Override
	public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) {
		cleanUp();
	}
}
