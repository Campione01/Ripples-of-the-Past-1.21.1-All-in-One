package rotp.addons.weatherreport.gametest;

import java.util.List;

import com.mojang.logging.LogUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.weatherreport.WeatherReportAddon;
import rotp.addons.weatherreport.WeatherReportBloodEvents;

@GameTestHolder("rotp_wr_reach")
@PrefixGameTestTemplate(false)
public final class WeatherReportLandGameTests {
    private static final int FAR_CHUNKS = 300;
    // One drop in five makes a puddle.
    private static final int DROPS = 100;

    private WeatherReportLandGameTests() {}

    @GameTest(template = "empty", batch = "wr_unfinished_land", timeoutTicks = 40)
    public static void bloodFallsOnFinishedLandAndWaitsForNoOther(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var chunks = level.getChunkSource();
        ChunkPos home = new ChunkPos(helper.absolutePos(BlockPos.ZERO));
        BlockPos spot = home.getMiddleBlockPosition(helper.absolutePos(BlockPos.ZERO).getY() + 10);
        BlockPos.betweenClosed(spot.offset(-1, -1, -1), spot.offset(1, -1, 1))
                .forEach(pos -> level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState()));
        bleed(level, Vec3.atBottomCenterOf(spot));
        boolean puddle = false;
        for (BlockPos pos : BlockPos.betweenClosed(spot.offset(-1, 0, -1), spot.offset(1, 0, 1))) {
            puddle |= level.getBlockState(pos).is(WeatherReportAddon.BLOOD_PUDDLE.get());
            level.removeBlock(pos, false);
        }
        BlockPos.betweenClosed(spot.offset(-1, -1, -1), spot.offset(1, -1, 1)).forEach(pos -> level.removeBlock(pos, false));
        helper.assertTrue(puddle, "On finished land the blood makes puddles as before");

        ChunkPos far = new ChunkPos(home.x + FAR_CHUNKS, home.z);
        BlockPos there = far.getMiddleBlockPosition(spot.getY());
        chunks.addRegionTicket(TicketType.PORTAL, far, 0, there);
        try {
            // Takes note of the ticket. The land itself is made by others, and nothing of it is done before this test returns.
            chunks.tick(() -> false, false);
            helper.assertTrue(chunks.hasChunk(far.x, far.z) && chunks.getChunkNow(far.x, far.z) == null,
                    "Setup: the chunk must have its ticket and not be finished");
            bleed(level, Vec3.atBottomCenterOf(there));
            helper.assertTrue(chunks.getChunkNow(far.x, far.z) == null, "The server stood still until the land was made");
        }
        finally {
            chunks.removeRegionTicket(TicketType.PORTAL, far, 0, there);
        }
        LogUtils.getLogger().info("R777_WR_LAND_PASS unfinished_land ");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "wr_blood_dries", timeoutTicks = 40)
    public static void puddlesOfBloodDryAndSpikesStay(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos spot = helper.absolutePos(new BlockPos(1, 2, 1));
        BlockPos beside = spot.east();
        try {
            for (BlockPos pos : List.of(spot, beside)) {
                level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(pos, WeatherReportAddon.BLOOD_PUDDLE.get().defaultBlockState());
            }
            helper.assertTrue(level.getBlockTicks().hasScheduledTick(spot, WeatherReportAddon.BLOOD_PUDDLE.get()),
                    "A fresh puddle does not begin to dry");
            // what the cold wind does to a puddle that has begun to dry
            level.setBlockAndUpdate(beside, WeatherReportAddon.BLOOD_SPIKES.get().defaultBlockState());
            helper.assertTrue(!level.getBlockTicks().hasScheduledTick(beside, WeatherReportAddon.BLOOD_SPIKES.get()),
                    "Blood spikes begin to dry");
            for (BlockPos pos : List.of(spot, beside)) {
                level.getBlockState(pos).tick(level, pos, level.getRandom());
            }
            helper.assertTrue(level.getBlockState(spot).isAir()
                            && level.getBlockState(beside).is(WeatherReportAddon.BLOOD_SPIKES.get()),
                    "The puddle did not dry, or the spikes went with it");
        }
        finally {
            for (BlockPos pos : List.of(spot, beside)) {
                level.removeBlock(pos, false);
                level.removeBlock(pos.below(), false);
            }
        }
        LogUtils.getLogger().info("R777_WR_LAND_PASS blood_dries ");
        helper.succeed();
    }

    private static void bleed(ServerLevel level, Vec3 at) {
        Cow cow = EntityType.COW.create(level);
        cow.setPos(at);
        RandomSource random = RandomSource.create(7L);
        for (int i = 0; i < DROPS; i++) {
            WeatherReportBloodEvents.emitBloodDroplet(level, cow, 0.0D, random);
        }
    }
}
