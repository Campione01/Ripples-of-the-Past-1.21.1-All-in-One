package rotp.addons.ger.gametest;

import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.GoldExperienceRequiemGameEvents;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.ObservedCow;
import rotp.core.api.world.FinishedChunks;

/** Where the death loop lets its victim stand up again. The victim lives through its deaths here in one server tick. */
@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerUndieLandingGameTests {
    private static final int LAND_RADIUS_CHUNKS = 2;
    private static final int DEATHS = 6;
    /** One loop death with the wait before the next: 15 ticks of dying, 8 of being pulled back, 24 of life. */
    private static final int TICKS_PER_DEATH = 60;

    private GerUndieLandingGameTests() {}

    /** A cow in the loop, and the land around it, which is held until the test is over. */
    private static final class Victim implements AutoCloseable {
        final GameTestHelper helper;
        final ServerLevel level;
        final ObservedCow cow;
        private final ChunkPos land;
        private final UUID ticket = UUID.randomUUID();

        Victim(GameTestHelper helper, ServerLevel level, BlockPos place, int finishedRadius) {
            this.helper = helper;
            this.level = level;
            land = new ChunkPos(place);
            ServerChunkCache chunks = level.getChunkSource();
            for (int x = -finishedRadius; x <= finishedRadius; x++) {
                for (int z = -finishedRadius; z <= finishedRadius; z++) {
                    level.getChunk(land.x + x, land.z + z);
                }
            }
            chunks.addRegionTicket(GerMeleeGameTestScene.TICKET, land, LAND_RADIUS_CHUNKS, ticket);
            cow = new ObservedCow(level);
            cow.setNoAi(true);
        }

        void enter(Vec3 place) {
            cow.moveTo(place.x, place.y, place.z);
            helper.assertTrue(level.addFreshEntity(cow), "Setup: the victim did not come into the level");
            GoldExperienceRequiemGameEvents.armUndieLoop(cow, new ObservedCow(level));
            cow.hurt(level.damageSources().generic(), 1_000.0F);
        }

        /** The next death, up to the tick it stands up again. */
        void die() {
            int before = GerUndieGameTests.state(cow).undieDeaths();
            for (int tick = 0; tick < TICKS_PER_DEATH && GerUndieGameTests.state(cow).undieDeaths() == before; tick++) {
                level.tickNonPassenger(cow);
            }
            helper.assertTrue(GerUndieGameTests.state(cow).undieDeaths() == before + 1 && cow.isAlive(),
                    "The victim did not come back from death " + (before + 1));
        }

        void standsWell() {
            AABB body = cow.getBoundingBox();
            helper.assertTrue(level.noBlockCollision(cow, body)
                            && !level.noBlockCollision(cow, body.expandTowards(0.0D, -1.0D, 0.0D))
                            && !level.containsAnyLiquid(body) && level.getWorldBorder().isWithinBounds(body),
                    "The victim came back in no place to stand: " + cow.position());
        }

        @Override
        public void close() {
            cow.discard();
            level.getChunkSource().removeRegionTicket(GerMeleeGameTestScene.TICKET, land, LAND_RADIUS_CHUNKS, ticket);
        }
    }

    /** The heightmap of the Nether is its roof. */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "ger_undie_landing_nether")
    public static void aVictimInTheNetherComesBackUnderItsRoof(GameTestHelper helper) {
        ServerLevel nether = helper.getLevel().getServer().getLevel(Level.NETHER);
        BlockPos floor = new BlockPos(5_000, 40, 5_000);
        try (Victim victim = new Victim(helper, nether, floor, LAND_RADIUS_CHUNKS)) {
            // room for the near tries, whatever the land here is
            for (BlockPos pos : BlockPos.betweenClosed(floor.offset(-20, 0, -20), floor.offset(20, 3, 20))) {
                nether.setBlock(pos, (pos.getY() == floor.getY() ? Blocks.NETHERRACK : Blocks.AIR).defaultBlockState(),
                        Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
            Vec3 start = Vec3.atBottomCenterOf(floor.above());
            victim.enter(start);
            for (int death = 0; death < DEATHS; death++) {
                victim.die();
                victim.standsWell();
                helper.assertTrue(victim.cow.getBoundingBox().maxY <= nether.getMinBuildHeight() + nether.getLogicalHeight(),
                        "The victim came back on the roof: " + victim.cow.position());
            }
            helper.assertTrue(victim.cow.position().distanceTo(start) > 1.0D, "The loop left its victim where it was");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 200, batch = "ger_undie_landing_end")
    public static void aVictimOverTheVoidComesBackWhereItDied(GameTestHelper helper) {
        ServerLevel end = helper.getLevel().getServer().getLevel(Level.END);
        BlockPos place = new BlockPos(500, 80, 500);
        try (Victim victim = new Victim(helper, end, place, LAND_RADIUS_CHUNKS)) {
            helper.assertTrue(end.getHeight(Heightmap.Types.MOTION_BLOCKING, place.getX(), place.getZ())
                    == end.getMinBuildHeight(), "Setup: there is land under the victim");
            Vec3 start = Vec3.atBottomCenterOf(place);
            victim.enter(start);
            for (int death = 0; death < DEATHS; death++) {
                victim.die();
                helper.assertTrue(victim.cow.position().distanceTo(start) < 1.0E-3,
                        "The victim came back somewhere over the void: " + victim.cow.position());
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 200, batch = "ger_undie_landing_unfinished")
    public static void aVictimBesideUnfinishedLandDoesNotHoldTheServerUp(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos here = helper.absolutePos(BlockPos.ZERO);
        ChunkPos land = new ChunkPos(here.offset(0, 0, -65_536));
        BlockPos middle = land.getMiddleBlockPosition(here.getY());
        try (Victim victim = new Victim(helper, level, middle, 0)) {
            // asks for the land of a new ticket, as the next tick would
            level.getChunkSource().pollTask();
            helper.assertTrue(level.hasChunk(land.x + 1, land.z) && !FinishedChunks.isReady(level, land.x + 1, land.z),
                    "Setup: the land beside the victim must be asked for and not there yet");
            victim.enter(Vec3.atBottomCenterOf(middle.atY(
                    level.getHeight(Heightmap.Types.MOTION_BLOCKING, middle.getX(), middle.getZ()))));
            for (int death = 0; death < DEATHS; death++) {
                victim.die();
                victim.standsWell();
            }
            for (int x = -LAND_RADIUS_CHUNKS; x <= LAND_RADIUS_CHUNKS; x++) {
                for (int z = -LAND_RADIUS_CHUNKS; z <= LAND_RADIUS_CHUNKS; z++) {
                    helper.assertTrue(x == 0 && z == 0 || !FinishedChunks.isReady(level, land.x + x, land.z + z),
                            "The server waited for the land at " + x + ", " + z + " beside the victim");
                }
            }
        }
        helper.succeed();
    }
}
