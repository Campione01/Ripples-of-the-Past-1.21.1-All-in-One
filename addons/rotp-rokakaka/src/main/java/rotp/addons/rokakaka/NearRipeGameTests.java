package rotp.addons.rokakaka;

import static rotp.addons.rokakaka.PlantBlock.*;

import java.util.ArrayList;
import java.util.Set;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(RokakakaAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NearRipeGameTests {
    private static final String LOUPE = "message.rotp_rokakaka.loupe.";

    private static PlantEntity graft(GameTestHelper test) {
        BlockPos pos = test.absolutePos(new BlockPos(2, 2, 2));
        return ScarcityAndGraftingGameTests.graft(test.getLevel(), pos, pos.asLong());
    }

    @GameTest(template = "empty")
    public static void nearRipeOnlyDuringFinalTenth(GameTestHelper test) {
        var level = test.getLevel();
        PlantEntity plant = graft(test);
        BlockPos pos = plant.getBlockPos();
        long now = level.getGameTime();
        for (int ticks : new int[] {7201, 7200, 1, 0, -1}) {
            plant.harvestDeadlineGameTime = now + ticks;
            test.assertTrue(Plants.nearRipe(level, pos) == (ticks > 0 && ticks <= 7200),
                    "Wrong near-ripe boundary at " + ticks + " ticks");
        }
        test.assertTrue(plant.getBlockState().getValue(STATE) == Stage.MUTATING && plant.remainingFruits == 0,
                "Reading the countdown advanced growth");
        level.removeBlock(pos, false);
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void nearRipeRequiresMutatingGraft(GameTestHelper test) {
        var level = test.getLevel();
        PlantEntity owner = graft(test);
        BlockPos pos = owner.getBlockPos().south(2);
        PlantEntity ordinary = ScarcityAndGraftingGameTests.graft(level, pos, owner.site);
        ordinary.harvestDeadlineGameTime = level.getGameTime() + 100;
        test.assertTrue(!ordinary.mutated && !Plants.nearRipe(level, pos)
                && Plants.appraise(level, pos).getContents() instanceof TranslatableContents text
                && text.getKey().equals(LOUPE + "graft"), "Ordinary graft offered sap");
        level.removeBlock(pos, false);
        level.removeBlock(owner.getBlockPos(), false);
        test.assertTrue(!Plants.nearRipe(level, pos), "Missing branch showed a countdown");
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void loupeShowsTimedGraftChoice(GameTestHelper test) {
        var level = test.getLevel();
        PlantEntity plant = graft(test);
        BlockPos pos = plant.getBlockPos();
        long now = level.getGameTime();
        int[] ticks = {7200, 1201, 1200, 1};
        String[] times = {"6:00", "1:01", "1:00", "0:01"};
        for (int i = 0; i < ticks.length; i++) {
            plant.harvestDeadlineGameTime = now + ticks[i];
            test.assertTrue(Plants.appraise(level, pos).getContents() instanceof TranslatableContents text
                    && text.getKey().equals(LOUPE + "near_ripe") && text.getArgs().length == 1
                    && times[i].equals(text.getArgs()[0]), "Missing sap/fruit choice at " + times[i]);
        }
        plant.harvestDeadlineGameTime = now;
        test.assertTrue(Plants.appraise(level, pos).getContents() instanceof TranslatableContents text
                && text.getKey().equals(LOUPE + "graft") && plant.remainingFruits == 2
                && !Plants.nearRipe(level, pos), "The loupe still offered a countdown after both fruit ripened");
        level.removeBlock(pos, false);
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void graftChunkTagExposesDeadlineOnly(GameTestHelper test) {
        var level = test.getLevel();
        PlantEntity plant = graft(test);
        plant.harvestDeadlineGameTime = level.getGameTime() + 7200;
        var tag = plant.getUpdateTag(level.registryAccess());
        PlantEntity copy = new PlantEntity(plant.getBlockPos(), plant.getBlockState());
        copy.handleUpdateTag(tag, level.registryAccess());
        test.assertTrue(tag.getAllKeys().equals(Set.of("harvestDeadlineGameTime"))
                && copy.harvestDeadlineGameTime == plant.harvestDeadlineGameTime && copy.nearRipe(level.getGameTime()),
                "A new chunk watcher needs only the absolute deadline");
        level.removeBlock(plant.getBlockPos(), false);
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void graftAccelerationNotifiesChunkWatchers(GameTestHelper test) {
        try (var scene = new FusionScene(test)) {
            var level = scene.level;
            PlantEntity plant = graft(test);
            BlockPos pos = plant.getBlockPos();
            var stage = plant.getBlockState();
            plant.harvestDeadlineGameTime = level.getGameTime() + 21_600;
            var watcher = scene.player(1, 0);
            var updates = new ArrayList<ClientboundBlockEntityDataPacket>();
            var listener = watcher.connection;
            watcher.connection = new ServerGamePacketListenerImpl(level.getServer(), listener.getConnection(), watcher,
                    CommonListenerCookie.createInitial(watcher.getGameProfile(), false)) {
                @Override
                public void send(Packet<?> packet) {
                    if (packet instanceof ClientboundBlockEntityDataPacket data && data.getPos().equals(pos)) {
                        updates.add(data);
                    }
                }
            };
            try {
                var chunk = level.getChunkAt(pos);
                var holder = level.getChunkSource().chunkMap.getVisibleChunkIfPresent(chunk.getPos().toLong());
                // Flush placement first so that it cannot mask a missing same-state notification.
                holder.broadcastChanges(chunk);
                updates.clear();
                test.assertTrue(plant.accelerate(level, true) && plant.getBlockState() == stage,
                        "Expected acceleration without a stage transition");
                holder.broadcastChanges(chunk);
                test.assertTrue(updates.size() == 1, "Expected a deadline update for the tracking player");
                PlantEntity copy = new PlantEntity(pos, stage);
                var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
                try {
                    ClientboundBlockEntityDataPacket.STREAM_CODEC.encode(buffer, updates.getFirst());
                    copy.onDataPacket(null, ClientboundBlockEntityDataPacket.STREAM_CODEC.decode(buffer), level.registryAccess());
                } finally {
                    buffer.release();
                }
                test.assertTrue(copy.harvestDeadlineGameTime == level.getGameTime() + 7200
                        && copy.nearRipe(level.getGameTime()), "Watcher did not enter the sap window");
            } finally {
                watcher.connection = listener;
                level.removeBlock(pos, false);
            }
        }
        test.succeed();
    }
}
