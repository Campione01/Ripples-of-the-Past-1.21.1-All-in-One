package rotp.core.gametest;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.RewindSummary;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.event.WorldRewindEvent;
import rotp.core.api.stand.ZeroingStartEvent;
import rotp.core.api.time.TimeImmunities;
import rotp.core.core.JojoMod;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * A whole-world session that reaches one square of chunks and the players who were in it: who and what goes back, and
 * that the rest of the world is left alone and told nothing. Things and Stands are {@link WorldHistoryItemGameTests}'.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WorldHistorySquareGameTests {
	private static final String BATCH = "jojo_ripples_world_history_square_";
	/** See {@link GameTestChunkTickets}. */
	private static final int FAR_LANE = 37;
	/** Who is proof against the rewind of which session. */
	@Nullable private static Map.Entry<UUID, WholeWorldSession> proof;

	static {
		TimeImmunities.register(JojoMod.resLoc("gametest_world_history_square"), (entity, question, point, rewinder) -> {
			Map.Entry<UUID, WholeWorldSession> active = proof;
			return question == TimeImmunities.Question.EXEMPT_FROM_REWIND && active != null
					&& entity.getUUID().equals(active.getKey()) && point == active.getValue().markGameTime()
					&& rewinder.source().equals(active.getValue().source());
		});
	}

	private WorldHistorySquareGameTests() {}

	/** A session of the scene's chunk and the eight around it, with nobody as its owner. */
	static WholeWorldSession open(WorldHistoryScene scene, String name) {
		return scene.open(WholeWorldRequest.of(JojoMod.resLoc("gametest_square_" + name), null,
				new WholeWorldRequest.Square(scene.level.dimension(), new ChunkPos(scene.at(2, 2, 2)), 1)));
	}

	/** A chunk in memory, far out of that square. */
	static ChunkPos farChunk(WorldHistoryScene scene) {
		ChunkPos far = new ChunkPos(GameTestChunkTickets.offGridCell(scene.helper, FAR_LANE));
		new GameTestChunkTickets(scene.helper).holdChunk(far);
		return far;
	}

	/** A place in it as high as the scene's floor. */
	static BlockPos in(WorldHistoryScene scene, ChunkPos chunk, int x, int z) {
		return chunk.getBlockAt(x, scene.at(0, 2, 0).getY(), z);
	}

	static void send(ServerPlayer player, BlockPos to) {
		Vec3 place = to.getBottomCenter();
		player.teleportTo(player.serverLevel(), place.x, place.y, place.z, 0.0F, 0.0F);
	}

	// Five players: one was there and is far away now, one came in later, one was there and has logged off, one never
	// came near, and one is named by the request.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "players")
	public static void whoWasInTheSquareGoesBackWhereverTheyAre(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		ChunkPos far = farChunk(scene);
		ServerPlayer named = scene.player(1.5, 2.0, 2.5);
		ServerPlayer went = scene.player(3.5, 2.0, 3.5);
		ServerPlayer away = scene.player(1.5, 2.0, 3.5);
		ServerPlayer came = scene.player(3.5, 2.0, 1.5);
		ServerPlayer never = scene.player(2.5, 2.0, 2.5);
		send(came, in(scene, far, 4, 4));
		send(never, in(scene, far, 12, 12));
		GameProfile awayProfile = away.getGameProfile();
		Map<UUID, Vec3> placeThen = new HashMap<>();
		List<ServerPlayer> all = List.of(named, went, away, came, never);
		all.forEach(player -> {
			player.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 7));
			placeThen.put(player.getUUID(), player.position());
		});
		List<WorldRewindEvent> told = new ArrayList<>();
		Consumer<WorldRewindEvent.Pre> before = told::add;
		Consumer<WorldRewindEvent.Post> after = told::add;
		NeoForge.EVENT_BUS.addListener(WorldRewindEvent.Pre.class, before);
		NeoForge.EVENT_BUS.addListener(WorldRewindEvent.Post.class, after);
		long dayTimeThen = scene.level.getDayTime();
		scene.afterTest(() -> {
			NeoForge.EVENT_BUS.unregister(before);
			NeoForge.EVENT_BUS.unregister(after);
			scene.level.setDayTime(dayTimeThen);
		});
		WholeWorldSession session = open(scene, "players");
		long[] gameTime = new long[1];

		helper.runAfterDelay(1, () -> {
			all.forEach(player -> player.getInventory().setItem(0, new ItemStack(Items.DIRT)));
			send(named, scene.at(2, 3, 2));
			send(went, in(scene, far, 8, 8));
			send(came, scene.at(3, 2, 2));
			send(never, in(scene, far, 12, 4));
			scene.server.getPlayerList().remove(away);
			scene.level.setDayTime(dayTimeThen + 1000L);
		});
		helper.runAfterDelay(2, () -> {
			Set<UUID> reached = Set.of(named.getUUID(), went.getUUID(), away.getUUID(), came.getUUID());
			helper.assertTrue(session.playersReached().equals(reached), "reached are " + session.playersReached()
					+ ", not " + reached);
			gameTime[0] = scene.level.getGameTime();
			scene.rewind(session, RewindRequest.EVERYTHING.leaving(named.getUUID()));
		});
		helper.runAfterDelay(3, () -> {
			RewindSummary summary = scene.rewound();
			helper.assertTrue(summary.playersRestored() == 2 && summary.playersLater() == 1,
					"two players go back and one will: " + summary);
			for (ServerPlayer player : List.of(went, came)) {
				assertAsAtMark(helper, scene.online(player.getUUID()), placeThen);
			}
			helper.assertTrue(scene.online(named.getUUID()) == named && named.blockPosition().equals(scene.at(2, 3, 2))
					&& named.getInventory().getItem(0).is(Items.DIRT), "who is named stays as they are: " + named.position());
			helper.assertTrue(scene.online(never.getUUID()) == never
					&& never.blockPosition().equals(in(scene, far, 12, 4)) && never.getInventory().getItem(0).is(Items.DIRT),
					"who never came near stays as they are: " + never.position());
			helper.assertTrue(told.isEmpty() && scene.level.getGameTime() == gameTime[0] + 1L
					&& scene.level.getDayTime() >= dayTimeThen + 1000L, "the world was rewound for " + told.size()
							+ " listeners, to " + scene.level.getGameTime() + ", " + scene.level.getDayTime());
			scene.login(awayProfile);
		});
		helper.runAfterDelay(4, () -> {
			assertAsAtMark(helper, scene.online(awayProfile.getId()), placeThen);
			helper.succeed();
		});
	}

	private static void assertAsAtMark(GameTestHelper helper, ServerPlayer player, Map<UUID, Vec3> placeThen) {
		helper.assertTrue(player.position().distanceToSqr(placeThen.get(player.getUUID())) < 1.0E-6
				&& player.getInventory().getItem(0).is(Items.DIAMOND), "a player is at " + player.position() + " with "
						+ player.getInventory().getItem(0) + ", not at " + placeThen.get(player.getUUID()));
	}

	// Creatures that were there, went far away, died, were born, walked in and arrived by a portal since, some of them
	// named by the request; a block in the square and one out of it.
	@GameTest(template = "empty", timeoutTicks = 100, batch = BATCH + "beings")
	public static void onlyWhatIsInTheSquareGoesBack(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerLevel level = scene.level;
		scene.floor(2);
		ChunkPos far = farChunk(scene);
		ServerLevel nether = scene.server.getLevel(Level.NETHER);
		ChunkPos below = new ChunkPos(97, 97);
		new GameTestChunkTickets(helper, nether).holdChunk(below);
		BlockPos nearStone = scene.at(3, 1, 3);
		BlockPos farStone = in(scene, far, 4, 4);
		level.setBlockAndUpdate(farStone, Blocks.STONE.defaultBlockState());
		scene.afterTest(() -> WorldHistoryDataGameTests.clearFarPlace(level, far, farStone));
		Pig left = pig(level, scene.at(2, 2, 3));
		Pig goes = pig(level, scene.at(4, 2, 3));
		Pig away = pig(level, scene.at(3, 2, 4));
		Vec3 awayThen = away.position();
		Pig revived = pig(level, scene.at(2, 2, 1));
		Pig dead = pig(level, scene.at(4, 2, 1));
		Pig walker = pig(level, in(scene, far, 8, 8));
		Pig stranger = pig(level, in(scene, far, 12, 12));
		Pig traveller = pig(nether, below.getBlockAt(8, 200, 8));
		Vec3 placeThen = goes.position();
		Vec3 revivedThen = revived.position();
		Vec3 border = scene.at(3, 4, 2).getBottomCenter();
		Vec3 portal = scene.at(2, 4, 4).getBottomCenter();
		List<Pig> born = new ArrayList<>();
		WholeWorldSession session = open(scene, "beings");

		helper.runAfterDelay(1, () -> {
			left.setCustomName(Component.literal("since"));
			goes.setCustomName(Component.literal("since"));
			goes.setPos(goes.position().add(0.0, 2.0, 0.0));
			away.setPos(in(scene, far, 4, 8).getBottomCenter());
			stranger.setCustomName(Component.literal("since"));
			revived.kill();
			dead.kill();
			walker.setPos(border);
			traveller.changeDimension(new DimensionTransition(level, portal, Vec3.ZERO, 0.0F, 0.0F,
					DimensionTransition.DO_NOTHING));
			born.add(pig(level, scene.at(4, 4, 4)));
			born.add(pig(level, scene.at(2, 5, 2)));
			level.setBlockAndUpdate(nearStone, Blocks.AIR.defaultBlockState());
			level.setBlockAndUpdate(farStone, Blocks.AIR.defaultBlockState());
		});
		helper.runAfterDelay(2, () -> {
			for (Pig later : List.of(walker, (Pig) level.getEntity(traveller.getUUID()))) {
				later.setPos(later.position().add(0.0, 1.0, 0.0));
				later.setCustomName(Component.literal("since"));
			}
		});
		// a creature that has died is there for twenty ticks more
		helper.runAfterDelay(30, () -> {
			helper.assertTrue(revived.isRemoved() && dead.isRemoved(), "Fixture: two have died");
			helper.assertTrue(session.beingsAway().equals(List.of(away)), "out of the square, and to be fetched back, are "
					+ session.beingsAway());
			scene.rewind(session, RewindRequest.EVERYTHING.leaving(left.getUUID(), dead.getUUID(),
					born.getFirst().getUUID()));
		});
		helper.runAfterDelay(31, () -> {
			scene.rewound();
			helper.assertTrue(level.getEntity(left.getUUID()) == left && left.hasCustomName(), "who is named stays");
			assertBack(helper, "what was there", goes, placeThen);
			assertBack(helper, "what went far away", away, awayThen);
			assertBack(helper, "what died and is not named", revived, revivedThen);
			helper.assertTrue(level.getEntity(dead.getUUID()) == null, "what died and is named stays dead");
			assertBack(helper, "what walked in", walker, border);
			assertBack(helper, "what came through a portal", traveller, portal);
			helper.assertTrue(level.getEntity(born.getFirst().getUUID()) == born.getFirst()
					&& level.getEntity(born.getLast().getUUID()) == null, "of the two born since only the named one is there");
			helper.assertTrue(level.getEntity(stranger.getUUID()) == stranger && stranger.hasCustomName(),
					"what never came near stays");
			helper.assertTrue(level.getBlockState(nearStone).is(Blocks.STONE) && level.getBlockState(farStone).isAir(),
					"the block in the square is back, the one far away is not");
			// the loot of the one that stays dead: what it parted with is laid where it fell; the one that lives has no loot
			helper.assertTrue(scene.itemsAround() == 1, "of the two that died, the loot of " + scene.itemsAround() + " lies there");
			helper.succeed();
		});
	}

	// Two players have gone to another level since, where nothing was noted, and one of them is proof against this rewind.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "proof")
	public static void whoIsProofAgainstTheRewindStaysInEveryLevel(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		ServerLevel nether = scene.server.getLevel(Level.NETHER);
		ChunkPos below = new ChunkPos(97, 97);
		new GameTestChunkTickets(helper, nether).holdChunk(below);
		Vec3 there = below.getBlockAt(8, 200, 8).getBottomCenter();
		ServerPlayer stays = scene.player(1.5, 2.0, 2.5);
		ServerPlayer goes = scene.player(3.5, 2.0, 2.5);
		Map<UUID, Vec3> placeThen = new HashMap<>();
		for (ServerPlayer player : List.of(stays, goes)) {
			player.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 7));
			placeThen.put(player.getUUID(), player.position());
		}
		WholeWorldSession session = open(scene, "proof");
		proof = Map.entry(stays.getUUID(), session);
		scene.afterTest(() -> proof = null);

		helper.runAfterDelay(1, () -> {
			for (ServerPlayer player : List.of(stays, goes)) {
				player.getInventory().setItem(0, new ItemStack(Items.DIRT));
				player.teleportTo(nether, there.x, there.y, there.z, 0.0F, 0.0F);
			}
		});
		helper.runAfterDelay(2, () -> {
			helper.assertTrue(stays.level() == nether && goes.level() == nether, "Fixture: both are in the other level");
			scene.rewind(session, RewindRequest.EVERYTHING.respectingTimeImmunities());
		});
		helper.runAfterDelay(3, () -> {
			scene.rewound();
			helper.assertTrue(scene.online(stays.getUUID()) == stays && stays.level() == nether
					&& stays.position().distanceToSqr(there) < 1.0E-6 && stays.getInventory().getItem(0).is(Items.DIRT),
					"who is proof against it is in " + stays.level().dimension().location() + " at " + stays.position()
							+ " with " + stays.getInventory().getItem(0));
			ServerPlayer back = scene.online(goes.getUUID());
			helper.assertTrue(back.level() == scene.level, "who is not is in " + back.level().dimension().location());
			assertAsAtMark(helper, back, placeThen);
			helper.succeed();
		});
	}

	private static Pig pig(ServerLevel level, BlockPos pos) {
		return WorldHistoryDataGameTests.pig(level, pos);
	}

	private static void assertBack(GameTestHelper helper, String who, Pig before, Vec3 place) {
		Entity now = helper.getLevel().getEntity(before.getUUID());
		helper.assertTrue(now != null && now.isAlive() && !now.hasCustomName()
				&& now.position().distanceToSqr(place) < 1.0E-6, who + " is " + now + ", not at " + place);
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH + "refused")
	public static void aZeroingThatIsRefusedIsToldToNobodyWhoTakesBack(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		ServerPlayer user = scene.player(1.5, 2.0, 2.5);
		UUID proof = UUID.randomUUID();
		List<Set<UUID>> takingBack = new ArrayList<>();
		Consumer<ZeroingStartEvent> refuses = event -> event.setCanceled(event.getPlayers().contains(proof));
		Consumer<ZeroingStartEvent> takesBack = event -> takingBack.add(event.getPlayers());
		NeoForge.EVENT_BUS.addListener(ZeroingStartEvent.class, takesBack);
		NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, ZeroingStartEvent.class, refuses);
		scene.afterTest(() -> {
			NeoForge.EVENT_BUS.unregister(takesBack);
			NeoForge.EVENT_BUS.unregister(refuses);
		});
		AABB region = AABB.ofSize(user.position(), 32.0, 32.0, 32.0);
		long point = scene.level.getGameTime() - 1L;

		helper.assertTrue(!ZeroingStartEvent.post(user, scene.level, region, point, Set.of(user.getUUID(), proof), List.of())
				&& takingBack.isEmpty(), "somebody refused it, and it was told to " + takingBack.size() + " who take back");
		helper.assertTrue(ZeroingStartEvent.post(user, scene.level, region, point, Set.of(user.getUUID()), List.of())
				&& takingBack.equals(List.of(Set.of(user.getUUID()))), "nobody refused it, and they were told " + takingBack);
		helper.succeed();
	}
}
