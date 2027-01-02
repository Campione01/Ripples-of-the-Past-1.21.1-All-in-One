package rotp.addons.bdth;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.locks.LockSupport;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.bdth.data.GhostCrackLocation;
import rotp.addons.bdth.entity.GhostCrackEntity;
import rotp.addons.bdth.room.GhostCracks;
import rotp.addons.bdth.room.GhostRoomWorldData;
import rotp.addons.bdth.room.GhostTransitions;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.uniqueness.StandUniqueness;

@GameTestHolder(BdthAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BdthExitGameTests {
    private BdthExitGameTests() {}

    @GameTest(template = "empty", templateNamespace = BdthAddon.MOD_ID, batch = "bdth_blocked_exit", timeoutTicks = 300)
    public static void theRoomKeyFindsTheFreeCellBesideABlockedExit(GameTestHelper helper) {
        leaveRoom(helper, false);
    }

    @GameTest(template = "empty", templateNamespace = BdthAddon.MOD_ID, batch = "bdth_cold_exit", timeoutTicks = 300)
    public static void theRoomKeyWaitsForTheGroundOfAColdExit(GameTestHelper helper) {
        leaveRoom(helper, true);
    }

    // A world that is played alone is loaded by its host under another name; a game test server has no host of its own.
    @GameTest(template = "empty", templateNamespace = BdthAddon.MOD_ID, batch = "bdth_host_renamed", timeoutTicks = 40)
    public static void theRoomStaysWithTheHostUnderAnotherName(GameTestHelper helper) {
        var scene = new BdthGameTests.Scene(helper);
        try {
            var data = GhostRoomWorldData.get(BdthCreatureVisitGameTests.fixtureGhostLevel(helper.getLevel()));
            ServerPlayer before = scene.user("bdth-host-old", true);
            GhostCrackEntity crack = GhostCracks.open(before, scene.wall(2, 3), Direction.NORTH);
            helper.assertTrue(crack != null, "setup: no crack");
            var room = data.getOrCreateRoom(before.getUUID());
            var entry = new GhostCrackLocation(before.level().dimension(), before.position(), Direction.NORTH, crack.getUUID());
            room.setEntry(before.getUUID(), entry);
            CompoundTag world = before.saveWithoutId(new CompoundTag());

            ServerPlayer host = scene.user("bdth-host-new", true);
            StandUniqueness.hostGoesOn(host, world);
            helper.assertTrue(data.getRoom(host.getUUID()) == room && data.getRoom(before.getUUID()) == null,
                    "The room and all that stands in it is still that of the name the host had before");
            helper.assertTrue(entry.equals(room.getEntry(host.getUUID())), "The way back out was forgotten");
            helper.assertTrue(!GhostCracks.isActiveCrack(crack), "A crack nobody can go through stayed open");
        }
        finally {
            scene.close();
        }
        helper.succeed();
    }

    private static void leaveRoom(GameTestHelper helper, boolean cold) {
        var scene = new BdthGameTests.Scene(helper);
        ServerLevel source = helper.getLevel();
        ServerLevel ghost = BdthCreatureVisitGameTests.fixtureGhostLevel(source);
        ServerPlayer player = scene.user("bdth-exit", true);
        var room = GhostRoomWorldData.get(ghost).getOrCreateRoom(player.getUUID());
        Set<ChunkPos> floor = BdthGameTests.roomChunks(room.getOrigin());
        Set<ChunkPos> forced = new HashSet<>();
        helper.testInfo.addListener(new BdthGameTests.SceneCleanup(scene,
                () -> forced.forEach(chunk -> ghost.setChunkForced(chunk.x, chunk.z, false))));
        for (ChunkPos chunk : floor) {
            if (ghost.setChunkForced(chunk.x, chunk.z, true)) {
                forced.add(chunk);
            }
        }

        BlockPos wall = scene.wall(2, 3);
        BlockPos exit = wall.north();
        // A buried return record one block below the GameTest world's flat surface, away from any player.
        BlockPos free = cold ? new BlockPos(100008, source.getMinBuildHeight() + 4, 100008) : exit.north();
        for (BlockPos pos : BlockPos.betweenClosed(exit.offset(-1, 0, -1), exit.offset(1, 0, 1))) {
            source.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
            var state = (pos.equals(exit) || pos.equals(exit.north()) ? Blocks.AIR : Blocks.STONE).defaultBlockState();
            source.setBlockAndUpdate(pos, state);
            source.setBlockAndUpdate(pos.above(), state);
        }
        player.moveTo(Vec3.atBottomCenterOf(exit));
        scene.aim(player, new ActionTarget(wall, Direction.NORTH));
        helper.assertTrue(scene.press(player, BdthAddon.OPEN_CRACK), "Opening the crack failed");
        GhostCrackEntity crack = scene.cracks(player).getFirst();
        float health = player.getHealth();
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(floor.stream().allMatch(chunk ->
                        ghost.getChunkSource().getChunkNow(chunk.x, chunk.z) != null && ghost.areEntitiesLoaded(chunk.toLong())),
                        "The room floor is not ready"))
                .thenExecute(() -> {
                    crack.interact(player, InteractionHand.MAIN_HAND);
                    helper.assertTrue(GhostTransitions.isInTransition(player), "The crack did not start the visit");
                })
                .thenWaitUntil(() -> helper.assertTrue(player.level() == ghost, "The player never entered the room"))
                .thenExecute(() -> {
                    var saved = room.getEntry(player.getUUID());
                    helper.assertTrue(saved != null && BlockPos.containing(saved.exitPos()).equals(exit), "Wrong exit recorded");
                    source.setBlockAndUpdate(exit, Blocks.STONE.defaultBlockState());
                    source.setBlockAndUpdate(exit.above(), Blocks.STONE.defaultBlockState());
                })
                .thenWaitUntil(() -> helper.assertTrue(crack.isRemoved(), "The blocked crack remained open"))
                .thenExecute(() -> {
                    if (cold) {
                        helper.assertTrue(!source.hasChunkAt(free), "The far exit is already loaded");
                        room.setEntry(player.getUUID(), new GhostCrackLocation(source.dimension(),
                                Vec3.atBottomCenterOf(free.below()).add(0, 0, 0.9), Direction.NORTH, null));
                    }
                    helper.assertTrue(scene.press(player, BdthAddon.ENTER_ROOM), "The room key failed");
                })
                .thenWaitUntil(() -> {
                    if (cold && player.level() != source) LockSupport.parkNanos(25_000_000L);
                    helper.assertTrue(player.level() == source, "The player never returned");
                })
                .thenIdle(2)
                .thenExecute(() -> {
                    helper.assertTrue(player.blockPosition().equals(free) && source.noCollision(player, player.getBoundingBox())
                            && (cold ? !source.noBlockCollision(player, player.getBoundingBox().move(0, -0.01, 0))
                                    : source.getBlockState(free.below()).is(Blocks.STONE)), "Returned to " + player.position());
                    helper.assertTrue(player.getHealth() == health, "The player was hurt on the way out");
                })
                .thenSucceed();
    }
}
