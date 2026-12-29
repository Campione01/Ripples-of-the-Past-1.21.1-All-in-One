package rotp.core.subsystems.time;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.JojoModConfig;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.api.time.LevelTimeRates;
import rotp.core.api.time.TimeFlowFields;
import rotp.core.api.time.TimeImmunities;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.mixin.timerate.SaplingBlockAccessor;
import rotp.core.subsystems.history.image.Sampler;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.util.mod.LogOnce;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.AttachedStemBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.GrowingPlantHeadBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.loot.LootTable;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Plants and woods that spread by themselves where the world's time runs faster than 1, by the rate the random ticks have
 * there. It looks at a few places a tick near the players, with one allowance for the whole server, and keeps nothing: what
 * may grow follows from the blocks that stand there. It loads no chunk, grows nothing beside what somebody has built, and
 * writes as every block change is written, so that a rewind takes it back. Saplings grow up by random ticks, one more each time
 * they are looked at; how many trees stand up in one tick is limited here.
 */
@ApiStatus.Internal
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class NaturalFlora {
	/** Ground as the world makes it. What is neither this nor a wild plant, water or a natural log counts as built. */
	public static final TagKey<Block> NATURAL_GROUND = TagKey.create(Registries.BLOCK, JojoMod.resLoc("natural_ground"));
	/** What grows wild. Leaves and every kind of bush but crops count without being listed. */
	public static final TagKey<Block> WILD_PLANTS = TagKey.create(Registries.BLOCK, JojoMod.resLoc("wild_plants"));
	/** Dimensions somebody has made as a room or an arena: nothing spreads there. */
	public static final TagKey<DimensionType> NO_PLANT_SPREAD = TagKey.create(Registries.DIMENSION_TYPE,
			JojoMod.resLoc("no_plant_spread"));

	/**
	 * How many trees the extra random ticks may stand up in one server tick, in all levels together. What the game's own
	 * random ticks stand up is neither held back nor counted.
	 */
	public static final int MAX_TREES_PER_TICK = 1;
	/** Block states and heights read in one server tick, all levels together. */
	public static final int MAX_READS_PER_TICK = 8192;
	public static final int MAX_WRITES_PER_TICK = 8;
	private static final int MAX_SEEDLINGS_PER_TICK = 1;

	private static final int CHUNKS_PER_TICK = 8;
	private static final int REACH_CHUNKS = 4;
	// columns looked at in a chunk each time its turn comes: this many times the root of its rate
	private static final double COLUMNS_PER_ROOT = 14.0;
	private static final int MAX_COLUMNS_PER_CHUNK = 160;
	private static final int CAVE_REACH_BLOCKS = 16;

	// one chance in so many, for each time the plant is looked at
	private static final int GRASS_SPREADS = 6;
	private static final int GRASS_GROWS_TALL = 60;
	private static final int FLOWER_SPREADS = 15;
	private static final int TALL_FLOWER_SPREADS = 160;
	private static final int STALK_SPREADS = 40;
	private static final int MOSS_SPREADS = 120;
	private static final int VINE_SPREADS = 60;
	private static final int MUSHROOM_COMES_UP = 10_000;
	private static final int LEAF_SEEDS = 320;
	// how many places beside it a plant tries when it spreads
	private static final int PLACES_TRIED = 3;

	// the most that may stand round a new plant
	private static final int MAX_PLANTS_IN_3X3 = 4;
	private static final int MAX_FLOWERS_IN_5X5 = 4;
	private static final int MAX_TALL_IN_5X5 = 6;
	private static final int PATCH_BLOCKS = 8;
	private static final int MAX_STALKS_IN_5X5 = 7;
	private static final int MAX_MOSS_IN_5X5 = 10;
	private static final int MAX_VINES_IN_3X3X3 = 6;
	private static final int MUSHROOM_APART_BLOCKS = 4;

	private static final int SEED_MIN_BLOCKS = 2;
	private static final int SEED_MAX_BLOCKS = 5;
	private static final int SEED_MAX_FALL_BLOCKS = 32;
	private static final int SAPLING_LIGHT = 9;
	private static final int TREES_APART_BLOCKS = 4;
	private static final int PLANTS_FROM_BUILT_BLOCKS = 4;
	private static final int BUILT_SIDEWAYS_BLOCKS = 6;
	private static final int BUILT_UP_BLOCKS = 10;
	private static final int BUILT_UNDER_SOIL_BLOCKS = 4;

	// Game time. A rule that keeps a block from being turned back answers for blocks younger than the point.
	private static final long BEFORE_EVERY_BLOCK = -1L;
	// stands for a block that cannot be read: nothing grows beside it
	private static final BlockState UNKNOWN = Blocks.BARRIER.defaultBlockState();
	private static final BlockState AIR = Blocks.AIR.defaultBlockState();

	private static final Map<Block, Block> SAPLINGS = Map.of(
			Blocks.OAK_LEAVES, Blocks.OAK_SAPLING,
			Blocks.SPRUCE_LEAVES, Blocks.SPRUCE_SAPLING,
			Blocks.BIRCH_LEAVES, Blocks.BIRCH_SAPLING,
			Blocks.JUNGLE_LEAVES, Blocks.JUNGLE_SAPLING,
			Blocks.ACACIA_LEAVES, Blocks.ACACIA_SAPLING,
			Blocks.DARK_OAK_LEAVES, Blocks.DARK_OAK_SAPLING,
			Blocks.CHERRY_LEAVES, Blocks.CHERRY_SAPLING,
			Blocks.MANGROVE_LEAVES, Blocks.MANGROVE_PROPAGULE,
			Blocks.AZALEA_LEAVES, Blocks.AZALEA,
			Blocks.FLOWERING_AZALEA_LEAVES, Blocks.FLOWERING_AZALEA);
	/** By the leaves of another mod: the sapling they drop, if they drop one. Read once, until the data packs are loaded again. */
	private static final Map<Block, Optional<Block>> FOREIGN_SAPLINGS = new ConcurrentHashMap<>();

	private static final NaturalFlora WORK = new NaturalFlora();
	// server thread: the random ticks each section of the chunk gets this tick, those of them the game gives it anyway, how many
	// have begun in all its sections, and whether the one that runs now is an extra one
	private static int randomTicks;
	private static int ownRandomTicks;
	private static int randomTicksBegun;
	private static boolean extraRandomTick;
	private static int treeTick = -1;
	private static int trees;

	private final RandomSource random = RandomSource.create();
	private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
	private long turn;
	private int reads;
	private int writes;
	private int seedlings;

	private NaturalFlora() {}

	/** Implemented by TreeGrower. */
	public interface Grower {
		/** Whether this kind has no tree for one sapling, only for four in a square. */
		boolean jojo_ripples$needsFour();
	}

	private enum Kind { OPEN, PLANT, WATER, GROUND, LOG, BUILT }

	@SubscribeEvent
	public static void serverTick(ServerTickEvent.Post event) {
		randomTicksEnd();
		MinecraftServer server = event.getServer();
		List<ServerPlayer> players = server.getPlayerList().getPlayers();
		if (!anyFaster(server, players) || !server.tickRateManager().runsNormally()) {
			return;
		}
		double multiplier = multiplier();
		if (multiplier > 0) {
			WORK.tick(players, multiplier);
		}
	}

	/** The tables of the leaves come with the data packs. */
	@SubscribeEvent
	public static void dataLoaded(TagsUpdatedEvent event) {
		if (event.getUpdateCause() == TagsUpdatedEvent.UpdateCause.SERVER_DATA_LOAD) {
			FOREIGN_SAPLINGS.clear();
		}
	}

	/**
	 * Before a chunk's random ticks. Of those each of its sections gets, the first are the game's own.
	 *
	 * @param all how many each section gets this tick
	 * @param own how many of them the game gives it at its own pace
	 */
	public static void randomTicksBegin(int all, int own) {
		randomTicks = all;
		ownRandomTicks = own;
		randomTicksBegun = 0;
		extraRandomTick = all > own;
	}

	/** Before each random tick of a section, one section after the other. */
	public static void nextRandomTick() {
		if (randomTicks > ownRandomTicks) {
			extraRandomTick = randomTicksBegun++ % randomTicks >= ownRandomTicks;
		}
	}

	public static void randomTicksEnd() {
		randomTicksBegin(0, 0);
	}

	/** Whether one more tree may stand up now. A sapling that is held back stays as it is and asks again at a later tick. */
	public static boolean mayStandUp(ServerLevel level) {
		return !extraRandomTick || treeTick != level.getServer().getTickCount() || trees < MAX_TREES_PER_TICK
				|| multiplier() <= 0;
	}

	public static void stoodUp(ServerLevel level) {
		if (extraRandomTick) {
			int tick = level.getServer().getTickCount();
			trees = tick == treeTick ? trees + 1 : 1;
			treeTick = tick;
		}
	}

	private static double multiplier() {
		var config = JojoModConfig.getCommonConfigInstance(false);
		return config.plantSpread.get() ? config.plantSpreadRate.get() : 0;
	}

	/** Whether somebody may be near a faster chunk. A field can stand with nobody on the server. */
	private static boolean anyFaster(MinecraftServer server, List<ServerPlayer> players) {
		if (TimeFlowFields.hasFields(server)) {
			return !players.isEmpty();
		}
		if (LevelTimeRates.hasProviders()) {
			for (ServerPlayer player : players) {
				if (LevelTimeRates.rate(LevelTimeRates.Channel.RANDOM_TICKS, player.serverLevel()) > 1.0F) {
					return true;
				}
			}
		}
		return false;
	}

	/** The rate at which this chunk gets its random ticks now, 0 if it gets none. */
	private static float rate(ServerLevel level, LevelChunk chunk) {
		ChunkPos pos = chunk.getPos();
		if (!level.shouldTickBlocksAt(pos.toLong()) || level.dimensionTypeRegistration().is(NO_PLANT_SPREAD)
				|| level.getGameRules().getInt(GameRules.RULE_RANDOMTICKING) <= 0 || TimeFlowFields.isStill(level, pos)) {
			return 0.0F;
		}
		var stops = ModDataAttachmentTypes.TIME_STOP.get();
		TimeStopState stopped = level.hasData(stops) ? level.getData(stops) : null;
		if (stopped != null && stopped.isTimeStopped(pos)) {
			return 0.0F;
		}
		return Math.min(LevelTimeRates.rateAt(LevelTimeRates.Channel.RANDOM_TICKS, level, pos.x, pos.z), EntityTimeRates.MAX_RATE);
	}

	// The players one after the other, going on where the last tick ended. Each time a chunk round the player, the nearer the
	// likelier: his own comes up 25 times as often as one at the end of the reach.
	private void tick(List<ServerPlayer> players, double multiplier) {
		reads = writes = seedlings = 0;
		int count = players.size();
		for (int visit = 0; visit < CHUNKS_PER_TICK && available(); visit++) {
			ServerPlayer player = players.get((int) (turn++ % count));
			ChunkPos center = player.chunkPosition();
			ServerLevel level = player.serverLevel();
			LevelChunk chunk = level.getChunkSource().getChunkNow(center.x + chunksAway(), center.z + chunksAway());
			float rate = chunk == null ? 0.0F : rate(level, chunk);
			if (rate > 1.0F) {
				// up to twice the world's own pace it sets in softly
				double wanted = Math.min(MAX_COLUMNS_PER_CHUNK,
						COLUMNS_PER_ROOT * Math.sqrt(rate) * Math.min(1.0F, rate - 1.0F) * multiplier);
				int columns = Mth.floor(wanted + random.nextDouble());
				for (int column = 0; column < columns && available(); column++) {
					look(level, chunk, player.getBlockY());
				}
			}
		}
	}

	private int chunksAway() {
		return random.nextInt(REACH_CHUNKS + 1) - random.nextInt(REACH_CHUNKS + 1);
	}

	private boolean available() {
		return reads < MAX_READS_PER_TICK && writes < MAX_WRITES_PER_TICK;
	}

	private boolean oneIn(int chances) {
		return random.nextInt(chances) == 0;
	}

	private void look(ServerLevel level, LevelChunk chunk, int playerY) {
		int x = chunk.getPos().getBlockX(random.nextInt(16));
		int z = chunk.getPos().getBlockZ(random.nextInt(16));
		int top = height(level, Heightmap.Types.WORLD_SURFACE, x, z);
		int ground = height(level, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
		if (oneIn(4)) {
			// what hangs on trunks and under crowns, and the caves round the player
			int y = top > ground + 1 ? ground + 1 + random.nextInt(top - ground)
					: playerY - CAVE_REACH_BLOCKS + random.nextInt(2 * CAVE_REACH_BLOCKS + 1);
			BlockState state = read(level, x, y, z);
			if (state.is(Blocks.VINE)) {
				spreadVine(level, x, y, z, state);
			}
			else if (state.is(Blocks.MOSS_BLOCK)) {
				spreadMoss(level, x, y, z);
			}
			return;
		}
		BlockState crown = top > ground ? read(level, x, top, z) : AIR;
		boolean shaded = crown.getBlock() instanceof LeavesBlock && kind(crown) == Kind.PLANT;
		if (shaded && oneIn(LEAF_SEEDS)) {
			seedWood(level, x, top, z, crown);
		}
		int y = ground + 1;
		BlockState plant = top == y ? crown : top > y ? read(level, x, y, z) : AIR;
		if (plant.isAir() || plant.getBlock() instanceof LeavesBlock) {
			lookAtGround(level, x, ground, z, shaded);
		}
		else if (plant.is(Blocks.SHORT_GRASS) || plant.is(Blocks.FERN)) {
			if (oneIn(GRASS_SPREADS)) {
				for (int place = 0; place < PLACES_TRIED && available(); place++) {
					spreadGrass(level, x, y, z, plant.getBlock());
				}
			}
			else if (oneIn(GRASS_GROWS_TALL)) {
				growTall(level, x, y, z, plant.is(Blocks.FERN) ? Blocks.LARGE_FERN : Blocks.TALL_GRASS);
			}
		}
		else if (plant.is(Blocks.SUGAR_CANE)) {
			if (oneIn(STALK_SPREADS)) {
				spreadStalk(level, x, y, z, Blocks.SUGAR_CANE, Blocks.SUGAR_CANE);
			}
		}
		else if (isSapling(plant.getBlock())) {
			growUp(level, x, y, z, plant);
		}
		else if (plant.is(BlockTags.SMALL_FLOWERS)) {
			// one that hurts whoever walks through it does not run wild
			if (!plant.is(Blocks.WITHER_ROSE) && oneIn(FLOWER_SPREADS)) {
				for (int place = 0; place < PLACES_TRIED && available(); place++) {
					spreadFlower(level, x, y, z, plant.getBlock());
				}
			}
		}
		else if (plant.is(BlockTags.TALL_FLOWERS) && plant.getBlock() instanceof DoublePlantBlock && oneIn(TALL_FLOWER_SPREADS)) {
			spreadTallFlower(level, x, y, z, plant.getBlock());
		}
	}

	private void lookAtGround(ServerLevel level, int x, int ground, int z, boolean shaded) {
		BlockState soil = read(level, x, ground, z);
		if (!soil.getFluidState().isEmpty()) {
			if (oneIn(STALK_SPREADS)) {
				int y = height(level, Heightmap.Types.OCEAN_FLOOR, x, z) + 1;
				BlockState kelp = read(level, x, y, z);
				if (kelp.is(Blocks.KELP_PLANT) || kelp.is(Blocks.KELP)) {
					spreadKelp(level, x, y, z);
				}
			}
		}
		else if (soil.is(Blocks.BAMBOO)) {
			if (oneIn(STALK_SPREADS)) {
				int y = ground;
				while (read(level, x, y - 1, z).is(Blocks.BAMBOO)) {
					y--;
				}
				spreadStalk(level, x, y, z, Blocks.BAMBOO, Blocks.BAMBOO_SAPLING);
			}
		}
		else if (soil.is(Blocks.MOSS_BLOCK)) {
			spreadMoss(level, x, ground, z);
		}
		else if (shaded && soil.is(BlockTags.DIRT) && oneIn(MUSHROOM_COMES_UP)) {
			Block mushroom = random.nextBoolean() ? Blocks.BROWN_MUSHROOM : Blocks.RED_MUSHROOM;
			int y = ground + 1;
			if (read(level, x, y, z).isAir()
					&& count(level, x, y, z, MUSHROOM_APART_BLOCKS, 1, NaturalFlora::isMushroom) == 0 && isNaturalAround(level, x, y, z)) {
				sow(level, x, y, z, mushroom.defaultBlockState());
			}
		}
	}

	private void spreadGrass(ServerLevel level, int x, int y, int z, Block grass) {
		int tx = x + random.nextInt(5) - 2;
		int tz = z + random.nextInt(5) - 2;
		int ty = height(level, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, tx, tz) + 1;
		if (Math.abs(ty - y) <= 1 && isBareGrass(level, tx, ty, tz) && hasRoom(level, tx, ty, tz)
				&& isNaturalAround(level, tx, ty, tz)) {
			sow(level, tx, ty, tz, grass.defaultBlockState());
		}
	}

	private boolean hasRoom(ServerLevel level, int x, int y, int z) {
		int most = mostNeighbours(x, z);
		return most >= 0 && count(level, x, y, z, 1, 1, NaturalFlora::isLowPlant) <= most;
	}

	/**
	 * How many plants may stand round a new one here, up to {@value #MAX_PLANTS_IN_3X3}. It follows from the place and changes
	 * softly over the ground, so that a meadow has thick patches and clearings. Below 0 nothing new comes up.
	 */
	private static int mostNeighbours(int x, int z) {
		int px = Math.floorDiv(x, PATCH_BLOCKS);
		int pz = Math.floorDiv(z, PATCH_BLOCKS);
		double richness = Mth.lerp2(Math.floorMod(x, PATCH_BLOCKS) / (double) PATCH_BLOCKS,
				Math.floorMod(z, PATCH_BLOCKS) / (double) PATCH_BLOCKS,
				richness(px, pz), richness(px + 1, pz), richness(px, pz + 1), richness(px + 1, pz + 1));
		// the middle values come up most often: drawn apart, or there would be hardly a patch or a clearing
		double spread = Math.clamp((richness - 0.5) * 1.8 + 0.5, 0.0, 1.0);
		return Math.min(MAX_PLANTS_IN_3X3, (int) (spread * (MAX_PLANTS_IN_3X3 + 3)) - 1);
	}

	private static double richness(int px, int pz) {
		return (Mth.getSeed(px, 0, pz) & 0xFFFF) / 65536.0;
	}

	/** The extra random ticks of a wide area are few to a chunk, so a sapling that is looked at gets one of its own. */
	private void growUp(ServerLevel level, int x, int y, int z, BlockState sapling) {
		BlockPos pos = new BlockPos(x, y, z);
		if (sapling.isRandomlyTicking() && mayChange(level, pos)) {
			randomTicksBegin(1, 0);
			try {
				sapling.randomTick(level, pos, level.random);
			}
			finally {
				randomTicksEnd();
			}
		}
	}

	private void growTall(ServerLevel level, int x, int y, int z, Block tall) {
		if (read(level, x, y + 1, z).isAir() && read(level, x, y - 1, z).is(Blocks.GRASS_BLOCK)
				&& count(level, x, y, z, 2, 1, NaturalFlora::isTallPlant) <= MAX_TALL_IN_5X5 && isNaturalAround(level, x, y, z)) {
			placeTall(level, x, y, z, tall);
		}
	}

	private void spreadFlower(ServerLevel level, int x, int y, int z, Block flower) {
		int tx = x + random.nextInt(5) - 2;
		int tz = z + random.nextInt(5) - 2;
		int ty = height(level, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, tx, tz) + 1;
		// it may take the place of short grass, or a thick meadow would never have one more
		if (Math.abs(ty - y) <= 1 && (isBareGrass(level, tx, ty, tz) && hasRoom(level, tx, ty, tz)
						|| read(level, tx, ty, tz).is(Blocks.SHORT_GRASS) && read(level, tx, ty - 1, tz).is(Blocks.GRASS_BLOCK))
				&& count(level, tx, ty, tz, 2, 1, state -> state.is(BlockTags.SMALL_FLOWERS)) <= MAX_FLOWERS_IN_5X5
				&& isNaturalAround(level, tx, ty, tz)) {
			sow(level, tx, ty, tz, flower.defaultBlockState());
		}
	}

	private void spreadTallFlower(ServerLevel level, int x, int y, int z, Block flower) {
		int tx = x + random.nextInt(5) - 2;
		int tz = z + random.nextInt(5) - 2;
		int ty = height(level, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, tx, tz) + 1;
		if (Math.abs(ty - y) <= 1 && isBareGrass(level, tx, ty, tz) && read(level, tx, ty + 1, tz).isAir()
				&& count(level, tx, ty, tz, 2, 1, NaturalFlora::isTallPlant) <= MAX_TALL_IN_5X5
				&& isNaturalAround(level, tx, ty, tz)) {
			placeTall(level, tx, ty, tz, flower);
		}
	}

	private boolean isBareGrass(ServerLevel level, int x, int y, int z) {
		return isOpen(read(level, x, y, z)) && read(level, x, y - 1, z).is(Blocks.GRASS_BLOCK);
	}

	private void spreadStalk(ServerLevel level, int x, int y, int z, Block stalk, Block young) {
		Direction side = Direction.Plane.HORIZONTAL.getRandomDirection(random);
		int tx = x + side.getStepX();
		int tz = z + side.getStepZ();
		int ty = height(level, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, tx, tz) + 1;
		if (Math.abs(ty - y) <= 1 && isOpen(read(level, tx, ty, tz)) && kind(read(level, tx, ty - 1, tz)) == Kind.GROUND
				&& count(level, tx, ty, tz, 2, 0, state -> state.is(stalk) || state.is(young)) <= MAX_STALKS_IN_5X5
				&& isNaturalAround(level, tx, ty, tz)) {
			sow(level, tx, ty, tz, young.defaultBlockState());
		}
	}

	private void spreadKelp(ServerLevel level, int x, int y, int z) {
		Direction side = Direction.Plane.HORIZONTAL.getRandomDirection(random);
		int tx = x + side.getStepX();
		int tz = z + side.getStepZ();
		int ty = height(level, Heightmap.Types.OCEAN_FLOOR, tx, tz) + 1;
		if (Math.abs(ty - y) <= 1 && isSource(read(level, tx, ty, tz)) && isSource(read(level, tx, ty + 1, tz))
				&& count(level, tx, ty, tz, 2, 0, state -> state.is(Blocks.KELP) || state.is(Blocks.KELP_PLANT)) <= MAX_STALKS_IN_5X5
				&& isNaturalAround(level, tx, ty, tz)) {
			sow(level, tx, ty, tz, ((GrowingPlantHeadBlock) Blocks.KELP).getStateForPlacement(level));
		}
	}

	// The one plant that takes the place of a block, a block that people build with: so it keeps as far off as a tree.
	private void spreadMoss(ServerLevel level, int x, int y, int z) {
		if (!oneIn(MOSS_SPREADS)) {
			return;
		}
		Direction side = Direction.Plane.HORIZONTAL.getRandomDirection(random);
		int tx = x + side.getStepX();
		int ty = y + random.nextInt(3) - 1;
		int tz = z + side.getStepZ();
		BlockState stone = read(level, tx, ty, tz);
		if (stone.is(BlockTags.BASE_STONE_OVERWORLD) && stone.is(BlockTags.MOSS_REPLACEABLE) && read(level, tx, ty + 1, tz).isAir()
				&& count(level, tx, ty, tz, 2, 1, state -> state.is(Blocks.MOSS_BLOCK)) <= MAX_MOSS_IN_5X5
				&& isNaturalAround(level, tx, ty + 1, tz) && isWild(level, tx, ty + 1, tz, 1, false)) {
			place(level, tx, ty, tz, Blocks.MOSS_BLOCK.defaultBlockState());
		}
	}

	private void spreadVine(ServerLevel level, int x, int y, int z, BlockState vine) {
		if (!oneIn(VINE_SPREADS) || !level.getGameRules().getBoolean(GameRules.RULE_DO_VINES_SPREAD)) {
			return;
		}
		Direction face = Direction.Plane.HORIZONTAL.getRandomDirection(random);
		if (!vine.getValue(VineBlock.getPropertyForFace(face))) {
			return;
		}
		Direction side = random.nextBoolean() ? face.getClockWise() : face.getCounterClockWise();
		int tx = x + side.getStepX();
		int tz = z + side.getStepZ();
		if (!read(level, tx, y, tz).isAir()) {
			return;
		}
		int vines = 0;
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				for (int dy = -1; dy <= 1; dy++) {
					BlockState near = read(level, tx + dx, y + dy, tz + dz);
					if (kind(near) == Kind.BUILT || near.is(Blocks.VINE) && ++vines > MAX_VINES_IN_3X3X3) {
						return;
					}
				}
			}
		}
		place(level, tx, y, tz, Blocks.VINE.defaultBlockState().setValue(VineBlock.getPropertyForFace(face), true));
	}

	/** A leaf at the top of a crown drops the sapling of its kind on open ground beside it. */
	private void seedWood(ServerLevel level, int x, int y, int z, BlockState leaves) {
		if (seedlings >= MAX_SEEDLINGS_PER_TICK || !leaves.hasProperty(LeavesBlock.PERSISTENT) || leaves.getValue(LeavesBlock.PERSISTENT)) {
			return;
		}
		Block kind = saplingOf(level, leaves.getBlock());
		if (kind == null) {
			return;
		}
		int distance = Mth.nextInt(random, SEED_MIN_BLOCKS, SEED_MAX_BLOCKS);
		double angle = random.nextDouble() * Mth.TWO_PI;
		int tx = x + (int) Math.round(Math.cos(angle) * distance);
		int tz = z + (int) Math.round(Math.sin(angle) * distance);
		int ty = height(level, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, tx, tz) + 1;
		boolean mangrove = kind == Blocks.MANGROVE_PROPAGULE;
		if (mangrove && isSource(read(level, tx, ty - 1, tz))) {
			// its ground may lie under one block of water
			ty--;
		}
		if (ty > y || y - ty > SEED_MAX_FALL_BLOCKS || height(level, Heightmap.Types.WORLD_SURFACE, tx, tz) > ty) {
			return;
		}
		int side = needsFour(kind) ? 2 : 1;
		if (writes + side * side > MAX_WRITES_PER_TICK) {
			return;
		}
		BlockState[] saplings = new BlockState[side * side];
		for (int i = 0; i < saplings.length; i++) {
			saplings[i] = saplingAt(level, tx + i % side, ty, tz + i / side, kind, mangrove);
			if (saplings[i] == null) {
				return;
			}
		}
		if (!isWild(level, tx, ty, tz, side, true)) {
			return;
		}
		seedlings++;
		for (int i = 0; i < saplings.length; i++) {
			write(level, new BlockPos(tx + i % side, ty, tz + i / side), saplings[i]);
		}
	}

	/** The sapling as it would stand there, null if it cannot. */
	@Nullable
	private BlockState saplingAt(ServerLevel level, int x, int y, int z, Block kind, boolean mangrove) {
		BlockState there = read(level, x, y, z);
		boolean wet = mangrove && isSource(there);
		if (!wet && !isOpen(there) && !there.is(Blocks.SHORT_GRASS) && !there.is(Blocks.FERN) && !there.is(Blocks.DEAD_BUSH)
				|| !read(level, x, y + 1, z).isAir()) {
			return null;
		}
		BlockState soil = read(level, x, y - 1, z);
		if (!soil.is(BlockTags.DIRT) && !(mangrove && soil.is(Blocks.CLAY)) || kind.defaultBlockState().hasBlockEntity()) {
			return null;
		}
		if (isBuiltUnder(level, x, y - 1, z)) {
			return null;
		}
		BlockPos pos = new BlockPos(x, y, z);
		if (!mayChange(level, pos)
				|| Math.max(level.getBrightness(LightLayer.SKY, pos), level.getBrightness(LightLayer.BLOCK, pos)) < SAPLING_LIGHT) {
			return null;
		}
		BlockState sapling = kind.defaultBlockState();
		if (mangrove) {
			sapling = sapling.setValue(BlockStateProperties.AGE_4, 4).setValue(BlockStateProperties.WATERLOGGED, wet);
		}
		return sapling.canSurvive(level, pos) ? sapling : null;
	}

	/**
	 * Whether nothing but nature stands round the place: {@value #BUILT_SIDEWAYS_BLOCKS} blocks to each side of a square with
	 * this side, {@value #BUILT_UP_BLOCKS} up, and on the ground where that lies lower.
	 *
	 * @param forTree whether a tree is to have room as well: no log and no sapling within {@value #TREES_APART_BLOCKS} blocks
	 */
	private boolean isWild(ServerLevel level, int x, int y, int z, int side, boolean forTree) {
		for (int bx = x - BUILT_SIDEWAYS_BLOCKS; bx < x + side + BUILT_SIDEWAYS_BLOCKS; bx++) {
			for (int bz = z - BUILT_SIDEWAYS_BLOCKS; bz < z + side + BUILT_SIDEWAYS_BLOCKS; bz++) {
				boolean near = forTree && bx >= x - TREES_APART_BLOCKS && bx < x + side + TREES_APART_BLOCKS
						&& bz >= z - TREES_APART_BLOCKS && bz < z + side + TREES_APART_BLOCKS;
				int from = Math.min(height(level, Heightmap.Types.WORLD_SURFACE, bx, bz), y + BUILT_UP_BLOCKS);
				for (int by = from; by >= y - 1; by--) {
					if (!isFree(read(level, bx, by, bz), near)) {
						return false;
					}
				}
				int ground = height(level, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz);
				if (ground < y - 1 && (!isFree(read(level, bx, ground, bz), near) || !isFree(read(level, bx, ground + 1, bz), near))) {
					return false;
				}
			}
		}
		return true;
	}

	private static boolean isFree(BlockState state, boolean near) {
		Kind kind = kind(state);
		return kind != Kind.BUILT && !(near && (kind == Kind.LOG || isSapling(state.getBlock())));
	}

	/** Whether each of the eight fields round a low plant is natural ground or water, a step up or down counted. */
	private boolean isNaturalAround(ServerLevel level, int x, int y, int z) {
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				if ((dx != 0 || dz != 0) && !isNaturalField(level, x + dx, y, z + dz)) {
					return false;
				}
			}
		}
		return true;
	}

	/**
	 * Whether nobody has built within {@value #PLANTS_FROM_BUILT_BLOCKS} blocks to each side, at whatever height: a garden, a
	 * path's edge, a field stay as they were planted. It looks at the top of each column and, under a crown, at the ground, and
	 * in every second column under the soil, so that it finds each roof under turf that is two blocks wide.
	 */
	private boolean isAwayFromBuilt(ServerLevel level, int x, int z) {
		for (int dx = -PLANTS_FROM_BUILT_BLOCKS; dx <= PLANTS_FROM_BUILT_BLOCKS; dx++) {
			for (int dz = -PLANTS_FROM_BUILT_BLOCKS; dz <= PLANTS_FROM_BUILT_BLOCKS; dz++) {
				int bx = x + dx;
				int bz = z + dz;
				int top = height(level, Heightmap.Types.WORLD_SURFACE, bx, bz);
				int ground = height(level, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz);
				BlockState soil = read(level, bx, ground, bz);
				// only under turf and earth: the sand of a shore has sandstone under it
				if (kind(soil) == Kind.BUILT || top > ground && isBuilt(level, bx, top, bz)
						|| top > ground + 1 && isBuilt(level, bx, ground + 1, bz)
						|| dx % 2 == 0 && dz % 2 == 0 && soil.is(BlockTags.DIRT) && isBuiltUnder(level, bx, ground, bz)) {
					return false;
				}
			}
		}
		return true;
	}

	/** Whether something built lies close under this ground: a roof under turf, a cellar. A log under soil is one of a wall. */
	private boolean isBuiltUnder(ServerLevel level, int x, int ground, int z) {
		for (int y = ground - 1; y >= ground - BUILT_UNDER_SOIL_BLOCKS; y--) {
			Kind under = kind(read(level, x, y, z));
			if (under == Kind.BUILT || under == Kind.LOG) {
				return true;
			}
		}
		return false;
	}

	private boolean isBuilt(ServerLevel level, int x, int y, int z) {
		return kind(read(level, x, y, z)) == Kind.BUILT;
	}

	private boolean isNaturalField(ServerLevel level, int x, int y, int z) {
		Kind kind = Kind.OPEN;
		for (int by = y; by >= y - 2 && kind != Kind.GROUND; by--) {
			kind = kind(read(level, x, by, z));
			if (kind == Kind.BUILT || kind == Kind.LOG) {
				return false;
			}
		}
		return kind == Kind.GROUND || kind == Kind.WATER;
	}

	/** Blocks of a kind round the place, up to {@code heights} above and below its height, the place itself left out. */
	private int count(ServerLevel level, int x, int y, int z, int reach, int heights, Predicate<BlockState> kind) {
		int found = 0;
		for (int dx = -reach; dx <= reach; dx++) {
			for (int dz = -reach; dz <= reach; dz++) {
				for (int dy = -heights; dy <= heights; dy++) {
					if ((dx != 0 || dz != 0) && kind.test(read(level, x + dx, y + dy, z + dz))) {
						found++;
					}
				}
			}
		}
		return found;
	}

	private static Kind kind(BlockState state) {
		// a layer of snow hides what it lies on
		if (state.isAir() || state.getBlock() instanceof SnowLayerBlock) {
			return Kind.OPEN;
		}
		// leaves that somebody has set last: a hedge
		if (state.getBlock() instanceof LeavesBlock) {
			return state.hasProperty(LeavesBlock.PERSISTENT) && state.getValue(LeavesBlock.PERSISTENT) ? Kind.BUILT : Kind.PLANT;
		}
		if (state.is(NATURAL_GROUND)) {
			return Kind.GROUND;
		}
		if (state.is(Blocks.WATER) || state.is(Blocks.BUBBLE_COLUMN)) {
			return Kind.WATER;
		}
		if (isPlant(state)) {
			return Kind.PLANT;
		}
		return isNaturalLog(state) ? Kind.LOG : Kind.BUILT;
	}

	private static boolean isPlant(BlockState state) {
		Block block = state.getBlock();
		return state.is(WILD_PLANTS) || block instanceof BushBlock && !(block instanceof CropBlock
				|| block instanceof StemBlock || block instanceof AttachedStemBlock || block instanceof NetherWartBlock
				|| state.is(BlockTags.CROPS));
	}

	// The game lists its own trunks. A trunk of another mod can only be told from what has been worked on by the tags for that.
	private static boolean isNaturalLog(BlockState state) {
		return state.is(BlockTags.OVERWORLD_NATURAL_LOGS) || state.is(BlockTags.LOGS)
				&& !state.is(Tags.Blocks.STRIPPED_LOGS) && !state.is(Tags.Blocks.STRIPPED_WOODS)
				&& !BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE);
	}

	private static boolean isLowPlant(BlockState state) {
		return isPlant(state) && !(state.getBlock() instanceof LeavesBlock) && !isUpperHalf(state);
	}

	private static boolean isTallPlant(BlockState state) {
		return state.getBlock() instanceof DoublePlantBlock && !isUpperHalf(state);
	}

	private static boolean isUpperHalf(BlockState state) {
		return state.hasProperty(DoublePlantBlock.HALF) && state.getValue(DoublePlantBlock.HALF) == DoubleBlockHalf.UPPER;
	}

	private static boolean isMushroom(BlockState state) {
		return state.is(Blocks.BROWN_MUSHROOM) || state.is(Blocks.RED_MUSHROOM);
	}

	private static boolean isSapling(Block block) {
		return block instanceof SaplingBlock || block.defaultBlockState().is(BlockTags.SAPLINGS);
	}

	private static boolean isOpen(BlockState state) {
		return state.isAir() || state.is(Blocks.SNOW) && state.getValue(SnowLayerBlock.LAYERS) == 1;
	}

	private static boolean isSource(BlockState state) {
		return state.is(Blocks.WATER) && state.getFluidState().isSource();
	}

	private static boolean needsFour(Block sapling) {
		return sapling instanceof SaplingBlock
				&& ((Grower) (Object) ((SaplingBlockAccessor) sapling).jojo_ripples$treeGrower()).jojo_ripples$needsFour();
	}

	@Nullable
	private static Block saplingOf(ServerLevel level, Block leaves) {
		Block own = SAPLINGS.get(leaves);
		return own != null ? own
				: FOREIGN_SAPLINGS.computeIfAbsent(leaves, kind -> Optional.ofNullable(droppedSapling(level, kind))).orElse(null);
	}

	/** The sapling these leaves may drop by their loot table, null if none. Server thread. */
	@Nullable
	public static Block droppedSapling(ServerLevel level, Block leaves) {
		var registries = level.getServer().reloadableRegistries();
		var table = LootTable.DIRECT_CODEC.encodeStart(registries.get().createSerializationContext(JsonOps.INSTANCE),
				registries.getLootTable(leaves.getLootTable()));
		table.ifError(error -> LogOnce.warn(JojoMod.getLogger(), leaves, "Could not read what {} drop, they seed no wood: {}",
				leaves, error.message()));
		return table.result().map(NaturalFlora::namedSapling).orElse(null);
	}

	/** The first item of a loot table that plants a sapling. */
	@Nullable
	private static Block namedSapling(JsonElement part) {
		if (part.isJsonArray()) {
			for (JsonElement entry : part.getAsJsonArray()) {
				Block found = namedSapling(entry);
				if (found != null) {
					return found;
				}
			}
		}
		else if (part.isJsonObject()) {
			for (var entry : part.getAsJsonObject().entrySet()) {
				Block found = entry.getKey().equals("name") && entry.getValue().isJsonPrimitive()
						? plantedBy(ResourceLocation.tryParse(entry.getValue().getAsString())) : namedSapling(entry.getValue());
				if (found != null) {
					return found;
				}
			}
		}
		return null;
	}

	@Nullable
	private static Block plantedBy(@Nullable ResourceLocation item) {
		return item != null && BuiltInRegistries.ITEM.getOptional(item).orElse(null) instanceof BlockItem planted
				&& isSapling(planted.getBlock()) ? planted.getBlock() : null;
	}

	private BlockState read(ServerLevel level, int x, int y, int z) {
		LevelChunk chunk = reads++ < MAX_READS_PER_TICK ? level.getChunkSource().getChunkNow(x >> 4, z >> 4) : null;
		return chunk == null ? UNKNOWN : chunk.getBlockState(cursor.set(x, y, z));
	}

	/** The highest block of the column that this height map counts; far below the world where it cannot be read. */
	private int height(ServerLevel level, Heightmap.Types type, int x, int z) {
		LevelChunk chunk = reads++ < MAX_READS_PER_TICK ? level.getChunkSource().getChunkNow(x >> 4, z >> 4) : null;
		return chunk == null ? level.getMinBuildHeight() - 1 : chunk.getHeight(type, x, z);
	}

	/**
	 * Asked before every write. Whether time runs faster at the very place, nobody keeps the block as it is, and its
	 * neighbours' updates reach no missing chunk.
	 */
	private static boolean mayChange(ServerLevel level, BlockPos pos) {
		for (int cx = (pos.getX() - 2) >> 4; cx <= (pos.getX() + 2) >> 4; cx++) {
			for (int cz = (pos.getZ() - 2) >> 4; cz <= (pos.getZ() + 2) >> 4; cz++) {
				if (level.getChunkSource().getChunkNow(cx, cz) == null) {
					return false;
				}
			}
		}
		LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
		return chunk != null && rate(level, chunk) > 1.0F && !level.isOutsideBuildHeight(pos)
				&& !chunk.getBlockState(pos).is(Sampler.EXEMPT_BLOCKS)
				&& !TimeImmunities.exemptFromRewind(level, pos, BEFORE_EVERY_BLOCK);
	}

	private static boolean canStand(ServerLevel level, BlockPos pos, BlockState plant) {
		return !plant.hasBlockEntity() && mayChange(level, pos) && plant.canSurvive(level, pos);
	}

	private void place(ServerLevel level, int x, int y, int z, BlockState plant) {
		BlockPos pos = new BlockPos(x, y, z);
		if (canStand(level, pos, plant)) {
			write(level, pos, plant);
		}
	}

	/** A plant of the ground: it comes up only at a distance from what somebody has built, which takes the most reads and is asked last. */
	private void sow(ServerLevel level, int x, int y, int z, BlockState plant) {
		BlockPos pos = new BlockPos(x, y, z);
		if (canStand(level, pos, plant) && isAwayFromBuilt(level, x, z)) {
			write(level, pos, plant);
		}
	}

	private void placeTall(ServerLevel level, int x, int y, int z, Block plant) {
		BlockPos pos = new BlockPos(x, y, z);
		BlockState lower = plant.defaultBlockState();
		if (writes + 2 <= MAX_WRITES_PER_TICK && canStand(level, pos, lower) && mayChange(level, pos.above())
				&& isAwayFromBuilt(level, x, z)) {
			writes += 2;
			DoublePlantBlock.placeAt(level, lower, pos, Block.UPDATE_CLIENTS);
		}
	}

	private void write(ServerLevel level, BlockPos pos, BlockState state) {
		writes++;
		level.setBlock(pos, state, Block.UPDATE_ALL);
	}
}
