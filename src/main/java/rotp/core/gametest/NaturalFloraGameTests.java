package rotp.core.gametest;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import rotp.core.JojoModConfig;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.time.TimeFlowFields;
import rotp.core.api.time.TimeImmunities;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.time.LevelTickRateState;
import rotp.core.subsystems.time.NaturalFlora;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The spreading of plants and woods in faster time, through the listener of the server's tick, on open flat ground. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NaturalFloraGameTests {
	private static final String BATCH = "jojo_ripples_natural_flora_";
	private static final BlockState[] BUILT = {Blocks.OAK_PLANKS.defaultBlockState(), Blocks.GLASS.defaultBlockState(),
			Blocks.FARMLAND.defaultBlockState(), Blocks.DIRT_PATH.defaultBlockState(),
			Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true)};

	private static Predicate<BlockPos> kept = pos -> false;
	private static boolean ruleRegistered;

	private NaturalFloraGameTests() {}

	/** Three by three chunks of grass that tick, with a player in the middle; as it was once the test has ended. */
	private static final class Meadow {
		final GameTestHelper helper;
		final WorldHistoryScene scene;
		final ServerLevel level;
		final ChunkPos middle;
		final BlockPos center;
		private UUID field;

		Meadow(GameTestHelper helper, int lane) {
			this.helper = helper;
			scene = new WorldHistoryScene(helper);
			level = scene.level;
			middle = new ChunkPos(GameTestChunkTickets.offGridCell(helper, lane));
			new GameTestChunkTickets(helper).hold(corner(-1, 4), corner(1, 12));
			BlockPos column = middle.getMiddleBlockPosition(0);
			center = column.atY(level.getHeight(Heightmap.Types.WORLD_SURFACE, column.getX(), column.getZ()));
			helper.assertTrue(level.getBlockState(center.below()).is(Blocks.GRASS_BLOCK), "Setup: no grass at " + center);
			scene.afterTest(this::restore);
			BlockPos origin = helper.absolutePos(BlockPos.ZERO);
			scene.player(center.getX() + 0.5 - origin.getX(), center.getY() - origin.getY(), center.getZ() + 0.5 - origin.getZ());
			setting("plantSpreadRate", 4.0D);
			// a game test server has no random ticks, and without them nothing may spread
			var ticking = level.getGameRules().getRule(GameRules.RULE_RANDOMTICKING);
			int before = ticking.get();
			ticking.set(3, scene.server);
			scene.afterTest(() -> ticking.set(before, scene.server));
		}

		private Vec3 corner(int chunks, int into) {
			return new Vec3((middle.x + chunks) * 16 + into, 0, (middle.z + chunks) * 16 + into);
		}

		<T> void setting(String name, T value) {
			ModConfigSpec.ConfigValue<T> setting = JojoModConfig.COMMON_SPEC.getValues().get(List.of(name));
			setting.set(value);
			scene.afterTest(() -> setting.set(setting.getDefault()));
		}

		/** The time of day; the light follows with the level's next tick. */
		void time(long dayTime) {
			long before = level.getDayTime();
			level.setDayTime(dayTime);
			scene.afterTest(() -> level.setDayTime(before));
		}

		void rate(float rate) {
			var next = new TimeFlowFields.Field(JojoMod.resLoc("gametest_flora"),
					TimeFlowFields.Scope.area(level.dimension(), middle, 8), rate, entity -> false);
			if (field == null) {
				field = TimeFlowFields.add(scene.server, next);
			}
			else {
				TimeFlowFields.update(scene.server, field, next);
			}
		}

		void ownPace() {
			if (field != null) {
				TimeFlowFields.remove(scene.server, field);
				field = null;
			}
		}

		void ticks(int count) {
			for (int tick = 0; tick < count; tick++) {
				NaturalFlora.serverTick(new ServerTickEvent.Post(() -> true, scene.server));
			}
		}

		/** The place in the middle chunks this far from the player's. */
		BlockPos at(int x, int z) {
			return center.offset(x, 0, z);
		}

		void put(BlockPos pos, BlockState state) {
			level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		}

		void grass() {
			for (int x = -20; x <= 20; x += 4) {
				for (int z = -20; z <= 20; z += 4) {
					put(at(x, z), Blocks.SHORT_GRASS.defaultBlockState());
				}
			}
		}

		void tree(Block log, Block leaves) {
			for (int y = 0; y < 5; y++) {
				put(center.above(y), log.defaultBlockState());
			}
			for (BlockPos pos : BlockPos.betweenClosed(at(-2, -2).above(3), at(2, 2).above(5))) {
				if (level.isEmptyBlock(pos)) {
					put(pos, leaves.defaultBlockState().setValue(LeavesBlock.DISTANCE, 1));
				}
			}
		}

		Set<BlockPos> all(Predicate<BlockState> kind) {
			Set<BlockPos> found = new HashSet<>();
			for (BlockPos pos : BlockPos.betweenClosed(at(-30, -30), at(30, 30).above(1))) {
				if (kind.test(level.getBlockState(pos))) {
					found.add(pos.immutable());
				}
			}
			return found;
		}

		Set<BlockPos> grown() {
			return all(state -> state.is(Blocks.SHORT_GRASS) || state.is(Blocks.TALL_GRASS));
		}

		Set<BlockPos> saplings() {
			return all(state -> state.is(BlockTags.SAPLINGS));
		}

		private void restore() {
			ownPace();
			for (int x = middle.getMinBlockX() - 48; x < middle.getMinBlockX() + 64; x++) {
				for (int z = middle.getMinBlockZ() - 48; z < middle.getMinBlockZ() + 64; z++) {
					for (int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1; y >= center.getY(); y--) {
						put(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState());
					}
					put(new BlockPos(x, center.getY() - 1, z), Blocks.GRASS_BLOCK.defaultBlockState());
				}
			}
		}
	}

	@GameTest(template = "empty", batch = BATCH + "meadow")
	public static void grassSpreadsAndLeavesGapsAndKeepsOffWhatIsBuilt(GameTestHelper helper) {
		Meadow meadow = new Meadow(helper, 60);
		meadow.grass();
		for (int i = 0; i < BUILT.length; i++) {
			BlockPos place = meadow.at(8 * i - 18, 2);
			meadow.put(isGround(BUILT[i]) ? place.below() : place, BUILT[i]);
			if (isGround(BUILT[i])) {
				// a path is still a path under snow
				meadow.put(place, Blocks.SNOW.defaultBlockState());
			}
		}
		// a roof under turf, nine by nine, the planks right under the grass
		BlockPos roof = meadow.at(12, 14);
		meadow.scene.afterTest(() -> underTurf(meadow, roof, Blocks.DIRT));
		underTurf(meadow, roof, Blocks.OAK_PLANKS);
		Set<BlockPos> before = meadow.grown();
		meadow.rate(64);
		meadow.ticks(4000);
		Set<BlockPos> after = meadow.grown();
		helper.assertTrue(after.size() > 3 * before.size(), "The grass hardly spread: " + before.size() + " to " + after.size());
		int columns = 61 * 61;
		// the upper half of tall grass covers no ground of its own
		long covered = after.stream().filter(pos -> pos.getY() == meadow.center.getY()).count();
		helper.assertTrue(covered < columns / 2, "The meadow has no gaps left: " + covered + " of " + columns);
		for (BlockPos pos : after) {
			helper.assertTrue(meadow.level.getBlockState(pos.below()).is(Blocks.GRASS_BLOCK)
					|| meadow.level.getBlockState(pos.below()).is(Blocks.TALL_GRASS), "A plant without grass under it at " + pos);
		}
		for (int i = 0; i < BUILT.length; i++) {
			BlockPos built = meadow.at(8 * i - 18, 2);
			asItStood(meadow, before, built, 4, BUILT[i].toString());
		}
		asItStood(meadow, before, roof, 8, "a roof under turf");
		helper.succeed();
	}

	private static void underTurf(Meadow meadow, BlockPos middle, Block block) {
		for (BlockPos pos : BlockPos.betweenClosed(middle.offset(-4, -2, -4), middle.offset(4, -2, 4))) {
			meadow.put(pos, block.defaultBlockState());
		}
	}

	/** So far around the place the grass stands as it stood, none new and none grown high. */
	private static void asItStood(Meadow meadow, Set<BlockPos> before, BlockPos middle, int blocks, String built) {
		Set<BlockPos> after = meadow.grown();
		for (BlockPos near : BlockPos.betweenClosed(middle.offset(-blocks, 0, -blocks), middle.offset(blocks, 1, blocks))) {
			meadow.helper.assertTrue(after.contains(near) == before.contains(near)
					&& !meadow.level.getBlockState(near).is(Blocks.TALL_GRASS), "Grass came up by " + built + " at " + near);
		}
	}

	@GameTest(template = "empty", batch = BATCH + "seeds", timeoutTicks = 40)
	public static void aCrownSeedsItsKindOnOpenGround(GameTestHelper helper) {
		Meadow meadow = new Meadow(helper, 62);
		// saplings do not grow up at night, so each one found stands where the crown has seeded it
		meadow.time(18_000);
		helper.runAfterDelay(2, () -> seeds(helper, meadow));
	}

	private static void seeds(GameTestHelper helper, Meadow meadow) {
		meadow.rate(64);
		meadow.tree(Blocks.OAK_LOG, Blocks.OAK_LEAVES);
		meadow.ticks(4000);
		Set<BlockPos> oaks = meadow.saplings();
		helper.assertTrue(!oaks.isEmpty(), "The oak seeded nothing");
		for (BlockPos pos : oaks) {
			int away = Math.max(Math.abs(pos.getX() - meadow.center.getX()), Math.abs(pos.getZ() - meadow.center.getZ()));
			helper.assertTrue(meadow.level.getBlockState(pos).is(Blocks.OAK_SAPLING) && away > 4 && away <= 7,
					meadow.level.getBlockState(pos) + " came up " + away + " blocks from the trunk");
			for (BlockPos other : oaks) {
				helper.assertTrue(other.equals(pos) || Math.max(Math.abs(pos.getX() - other.getX()),
						Math.abs(pos.getZ() - other.getZ())) > 4, "Two saplings stand close: " + pos + " and " + other);
			}
		}
		oaks.forEach(pos -> meadow.put(pos, Blocks.AIR.defaultBlockState()));

		meadow.tree(Blocks.DARK_OAK_LOG, Blocks.DARK_OAK_LEAVES);
		for (BlockPos pos : BlockPos.betweenClosed(meadow.at(-2, -2), meadow.at(2, 2).above(5))) {
			if (meadow.level.getBlockState(pos).is(Blocks.OAK_LEAVES)) {
				meadow.put(pos, Blocks.DARK_OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, 1));
			}
		}
		meadow.ticks(4000);
		Set<BlockPos> darkOaks = meadow.saplings();
		helper.assertTrue(!darkOaks.isEmpty() && darkOaks.size() % 4 == 0 && darkOaks.stream().allMatch(
				pos -> meadow.level.getBlockState(pos).is(Blocks.DARK_OAK_SAPLING)),
				"A dark oak needs four in a square, there are " + darkOaks);
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH + "built")
	public static void noSaplingWithinReachOfABuilding(GameTestHelper helper) {
		Meadow meadow = new Meadow(helper, 64);
		meadow.rate(64);
		meadow.tree(Blocks.BIRCH_LOG, Blocks.BIRCH_LEAVES);
		for (BlockState block : BUILT) {
			boolean ground = isGround(block);
			// whatever place the crown can reach has one of these within six blocks
			List<BlockPos> built = List.of(meadow.at(-4, -4).below(ground ? 1 : 0), meadow.at(4, -4).below(ground ? 1 : 0),
					meadow.at(-4, 4).below(ground ? 1 : 0), meadow.at(4, 4).below(ground ? 1 : 0));
			built.forEach(pos -> meadow.put(pos, block));
			meadow.ticks(3000);
			helper.assertTrue(meadow.saplings().isEmpty(), "A birch came up by " + block + " at " + meadow.saplings());
			built.forEach(pos -> meadow.put(pos, (ground ? Blocks.GRASS_BLOCK : Blocks.AIR).defaultBlockState()));
		}
		Runnable earth = () -> cellar(meadow, Blocks.DIRT);
		meadow.scene.afterTest(earth);
		cellar(meadow, Blocks.OAK_PLANKS);
		meadow.ticks(3000);
		helper.assertTrue(meadow.saplings().isEmpty(), "A birch came up on a roof under turf at " + meadow.saplings());
		earth.run();
		meadow.ticks(3000);
		helper.assertTrue(!meadow.saplings().isEmpty(), "Setup: with nothing built the birch must seed");
		helper.succeed();
	}

	private static boolean isGround(BlockState built) {
		return built.is(Blocks.FARMLAND) || built.is(Blocks.DIRT_PATH);
	}

	/** Two blocks of earth over it, under every place that the crown in the middle can seed. */
	private static void cellar(Meadow meadow, Block block) {
		for (BlockPos pos : BlockPos.betweenClosed(meadow.at(-9, -9).below(3), meadow.at(9, 9).below(3))) {
			meadow.put(pos, block.defaultBlockState());
		}
	}

	@GameTest(template = "empty", batch = BATCH + "vines")
	public static void vinesCreepAlongButNotIntoWhatStays(GameTestHelper helper) {
		Meadow meadow = new Meadow(helper, 76);
		keepWestOf(meadow);
		for (int x = -20; x <= 20; x++) {
			for (int y = 0; y < 4; y++) {
				meadow.put(meadow.at(x, 0).above(y), Blocks.OAK_LOG.defaultBlockState());
				if (y > 0 && y < 3 && Math.floorMod(x, 3) == 0) {
					meadow.put(meadow.at(x, 1).above(y), Blocks.VINE.defaultBlockState().setValue(VineBlock.NORTH, true));
					meadow.put(meadow.at(x, -1).above(y), Blocks.VINE.defaultBlockState().setValue(VineBlock.SOUTH, true));
				}
			}
		}
		Set<BlockPos> before = vines(meadow);
		meadow.rate(64);
		meadow.ticks(20_000);
		Set<BlockPos> crept = vines(meadow);
		crept.removeAll(before);
		helper.assertTrue(crept.stream().noneMatch(kept), "A vine crept into a block that stays as it is: " + crept);
		helper.assertTrue(!crept.isEmpty(), "Setup: beside them the vines must creep along");
		helper.succeed();
	}

	private static Set<BlockPos> vines(Meadow meadow) {
		Set<BlockPos> found = new HashSet<>();
		for (BlockPos pos : BlockPos.betweenClosed(meadow.at(-24, -2), meadow.at(24, 2).above(5))) {
			if (meadow.level.getBlockState(pos).is(Blocks.VINE)) {
				found.add(pos.immutable());
			}
		}
		return found;
	}

	/** A rule by which no power may turn back the blocks on the western half, until the test has ended. */
	private static void keepWestOf(Meadow meadow) {
		if (!ruleRegistered) {
			TimeImmunities.registerRewindBlocks(JojoMod.resLoc("gametest_natural_flora"), (level, pos, point) -> kept.test(pos));
			ruleRegistered = true;
		}
		meadow.scene.afterTest(() -> kept = pos -> false);
		int line = meadow.center.getX();
		kept = pos -> pos.getX() < line;
	}

	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP_NATURAL_FLORA)
	public static void nothingSpreadsUnlessTimeRunsFaster(GameTestHelper helper) {
		Meadow meadow = new Meadow(helper, 66);
		meadow.grass();
		Set<BlockPos> before = meadow.grown();
		Runnable unchanged = () -> {
			meadow.ticks(600);
			helper.assertTrue(meadow.grown().equals(before), "Plants spread");
		};
		unchanged.run();
		for (float rate : new float[] {1, 0.5F, TimeFlowFields.STILL_RATE}) {
			meadow.rate(rate);
			unchanged.run();
		}
		meadow.rate(64);
		var stop = GameTestTimeStops.hold(helper, meadow.middle, 4, 100);
		unchanged.run();
		stop.release();
		meadow.setting("plantSpread", false);
		unchanged.run();
		meadow.setting("plantSpread", true);
		meadow.setting("plantSpreadRate", 0.0D);
		unchanged.run();
		meadow.setting("plantSpreadRate", 4.0D);
		var ticking = meadow.level.getGameRules().getRule(GameRules.RULE_RANDOMTICKING);
		ticking.set(0, meadow.scene.server);
		unchanged.run();
		ticking.set(3, meadow.scene.server);
		meadow.ticks(600);
		helper.assertTrue(meadow.grown().size() > before.size(), "Setup: in faster time the grass must spread");
		helper.succeed();
	}

	// Out of extra random ticks one tree a tick stands up. What the game's own random ticks stand up comes on top, unhindered.
	@GameTest(template = "empty", batch = BATCH + "trees", timeoutTicks = 100)
	public static void treesStandUpOneATick(GameTestHelper helper) {
		Meadow meadow = new Meadow(helper, 68);
		ServerLevel level = meadow.level;
		meadow.time(6000);
		int many = 16384;
		// so few of the game's own that they stand up a tree in one tick of ten, and of the extra ones as many as the level gives
		int few = 128;
		int rounds = 20;
		int[] trees = {0, 0};
		helper.runAfterDelay(2, () -> {
			int slow = treesOfOneTick(meadow, 1, many);
			helper.assertTrue(slow > 1, "Setup: at the world's own pace one tick must stand up several trees: " + slow);
			int fast = treesOfOneTick(meadow, 2, many);
			helper.assertTrue(fast > NaturalFlora.MAX_TREES_PER_TICK + 1,
					"In faster time as many random ticks of the game's own stood up only " + fast);
		});
		helper.runAfterDelay(3, () -> {
			replant(meadow, 64);
			meadow.ticks(400);
			helper.assertTrue(trunks(meadow) == NaturalFlora.MAX_TREES_PER_TICK,
					"Of the saplings looked at in one tick there stood up " + trunks(meadow));
			// from here on only the test ticks the chunk, and so only it is paid
			level.getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(0, meadow.scene.server);
		});
		for (int round = 0; round < rounds; round++) {
			// the limit is no part of the spreading: it holds with that switched off, too
			boolean spread = round % 2 == 0;
			helper.runAfterDelay(4 + round, () -> {
				meadow.setting("plantSpread", spread);
				trees[0] += treesOfOneTick(meadow, 64, few);
				meadow.setting("plantSpread", true);
			});
			helper.runAfterDelay(4 + rounds + round, () -> {
				trees[1] += treesOfOneTick(meadow, 1, few);
			});
		}
		helper.runAfterDelay(4 + rounds, () -> helper.assertTrue(
				LevelTickRateState.randomPhase(level, meadow.middle.x, meadow.middle.z).owed() > 0,
				"Setup: the field that has gone must still owe the chunk random ticks"));
		helper.runAfterDelay(4 + 2 * rounds, () -> {
			// of the game's own there come about two in so many ticks
			int most = rounds * NaturalFlora.MAX_TREES_PER_TICK + 15;
			helper.assertTrue(trees[0] >= rounds / 2 && trees[0] <= most, "In " + rounds + " ticks of faster time there stood up "
					+ trees[0]);
			helper.assertTrue(trees[1] >= rounds / 2 && trees[1] <= most, "While the debt of a field was paid, there stood up in "
					+ rounds + " ticks " + trees[1]);
			helper.succeed();
		});
	}

	private static void replant(Meadow meadow, float rate) {
		meadow.restore();
		plant(meadow);
		if (rate != 1.0F) {
			meadow.rate(rate);
		}
	}

	private static int treesOfOneTick(Meadow meadow, float rate, int randomTickSpeed) {
		replant(meadow, rate);
		meadow.level.tickChunk(meadow.level.getChunk(meadow.middle.x, meadow.middle.z), randomTickSpeed);
		return trunks(meadow);
	}

	private static void plant(Meadow meadow) {
		for (int x = 1; x < 16; x += 3) {
			for (int z = 1; z < 16; z += 3) {
				meadow.put(new BlockPos(meadow.middle.getBlockX(x), meadow.center.getY(), meadow.middle.getBlockZ(z)),
						Blocks.BIRCH_SAPLING.defaultBlockState().setValue(SaplingBlock.STAGE, 1));
			}
		}
	}

	private static int trunks(Meadow meadow) {
		return meadow.all(state -> state.is(Blocks.BIRCH_LOG)).stream().filter(pos -> pos.getY() == meadow.center.getY())
				.toList().size();
	}

	@GameTest(template = "empty", batch = BATCH + "edge")
	public static void itLoadsNoChunk(GameTestHelper helper) {
		Meadow meadow = new Meadow(helper, 70);
		// up to the last chunk whose blocks tick, beside the one that only borders on nothing
		for (int x = -36; x <= 36; x += 3) {
			for (int z = -36; z <= 36; z += 3) {
				meadow.put(meadow.at(x, z), Blocks.SHORT_GRASS.defaultBlockState());
			}
		}
		var chunks = meadow.level.getChunkSource();
		int loaded = chunks.getLoadedChunksCount();
		int before = meadow.grown().size();
		meadow.rate(64);
		meadow.ticks(2000);
		helper.assertTrue(meadow.grown().size() > before, "Setup: the grass must spread");
		helper.assertTrue(chunks.getLoadedChunksCount() == loaded, "Chunks went from " + loaded + " to "
				+ chunks.getLoadedChunksCount());
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH + "kept")
	public static void whatNoPowerMayTurnBackStays(GameTestHelper helper) {
		Meadow meadow = new Meadow(helper, 72);
		keepWestOf(meadow);
		meadow.grass();
		Set<BlockPos> before = meadow.grown();
		meadow.rate(64);
		meadow.ticks(3000);
		Set<BlockPos> after = meadow.grown();
		after.removeAll(before);
		helper.assertTrue(after.stream().noneMatch(kept), "Plants came up in blocks that stay as they are");
		helper.assertTrue(!after.isEmpty(), "Setup: beside them the grass must spread");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH + "rewind", timeoutTicks = 40)
	public static void aRewindTakesTheNewPlantsBack(GameTestHelper helper) {
		Meadow meadow = new Meadow(helper, 74);
		meadow.grass();
		meadow.tree(Blocks.OAK_LOG, Blocks.OAK_LEAVES);
		Set<BlockPos> before = meadow.grown();
		WholeWorldSession session = meadow.scene.open("flora");
		helper.runAfterDelay(1, () -> {
			meadow.rate(64);
			meadow.ticks(4000);
			meadow.ownPace();
			helper.assertTrue(meadow.grown().size() > before.size() && !meadow.saplings().isEmpty(), "Setup: something must grow");
			meadow.scene.rewind(session, RewindRequest.EVERYTHING);
		});
		helper.runAfterDelay(2, () -> {
			meadow.scene.rewound();
			helper.assertTrue(meadow.grown().equals(before) && meadow.saplings().isEmpty(), "New plants outlasted the rewind");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = BATCH + "data")
	public static void leavesTellTheirSaplingAndRoomsAreLeftAlone(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		helper.assertTrue(NaturalFlora.droppedSapling(level, Blocks.OAK_LEAVES) == Blocks.OAK_SAPLING
				&& NaturalFlora.droppedSapling(level, Blocks.CHERRY_LEAVES) == Blocks.CHERRY_SAPLING
				&& NaturalFlora.droppedSapling(level, Blocks.MANGROVE_LEAVES) == null, "The tables of the leaves were read wrongly");
		var room = level.registryAccess().registryOrThrow(Registries.DIMENSION_TYPE)
				.getHolder(ResourceKey.create(Registries.DIMENSION_TYPE, JojoMod.resLoc("mr_president")));
		helper.assertTrue(room.isPresent() && room.get().is(NaturalFlora.NO_PLANT_SPREAD),
				"Mr. President's room is not among the dimensions left alone");
		helper.succeed();
	}
}
