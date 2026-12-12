package rotp.addons.ger.gametest;

import java.util.Comparator;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.ability.GerReturnToZeroMarkAbility;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Actor;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Sequence;
import rotp.addons.ger.state.GerRtzRewindService;
import rotp.core.gametest.NoGameTestChunkMargin;
import rotp.core.powersystem.ability.controls.InputMethod;

/**
 * Why a test's mark keeps to the scene's own chunks (GerMeleeGameTestScene.MARK_CHUNK_RADIUS). A mark holds every
 * thing of its chunks, and Return to Zero refuses while one of them stands in a chunk that is no longer loaded. Over
 * the ability's 8 chunks that is whatever lies around a test cell, in chunks that other players' tickets hold and
 * let go: a test with such a mark passed or failed by what happened to be loaded in the tick of its mark.
 */
@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerRtzMarkReachGameTests {
    /** Stands for another player's ticket: it holds a chunk far from the scene, and is taken away. */
    private static final TicketType<ChunkPos> OTHERS =
            TicketType.create("rotp_ger_gametest_others", Comparator.comparingLong(ChunkPos::toLong));
    /** Past the scene's tickets and its player's, inside the ability's mark. */
    private static final int FAR_CHUNKS = 6;
    private static final int STEP_LIMIT_TICKS = 6000;

    private GerRtzMarkReachGameTests() {}

    @GameTest(template = "empty", batch = "ger_rtz_mark_feedback", timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS)
    public static void settingTheMarkAcknowledgesSuccessInTheActionBar(GameTestHelper helper) {
        new Sequence(helper, "rtz/mark-feedback", 50) {
            private Actor owner;

            @Override
            boolean step() {
                if (owner == null) {
                    owner = scene.actor();
                    String name = GoldExperienceRequiemAddon.GER_RETURN_TO_ZERO_MARK_NAME;
                    scene.press(owner, null, name, name, InputMethod.CLICK, GerMeleeGameTestScene.SPECIAL);
                    return false;
                }
                if (!GerRtzRewindService.hasMark(owner.user())) {
                    return false;
                }
                long acknowledgments = owner.received().stream()
                        .filter(packet -> packet instanceof ClientboundSystemChatPacket chat && chat.overlay()
                                && chat.content().getContents() instanceof TranslatableContents message
                                && message.getKey().equals("geraddon.return_to_zero.marked"))
                        .count();
                helper.assertTrue(acknowledgments == 1,
                        "Setting the Return to Zero mark sent " + acknowledgments + " action-bar confirmations");
                return true;
            }
        }.start();
    }

    // Every step waits for a chunk or its entities to come or go, which takes a few ticks on an idle machine and many
    // on a busy one (the server ticks without pause): the limit is wide and never reached in passing.
    @NoGameTestChunkMargin
    @GameTest(template = "empty", timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + STEP_LIMIT_TICKS + 100,
            batch = "ger_rtz_mark_reach")
    public static void aThingWhoseChunkUnloadsStopsAMarkOfEightChunksAndNotAMarkOfTheScenesOwn(GameTestHelper helper) {
        new Sequence(helper, "rtz/mark-reach", STEP_LIMIT_TICKS) {
            private Actor owner;
            private ChunkPos far;
            private UUID thing;
            private int stage;

            private void hold(ServerLevel level) {
                level.getChunkSource().addRegionTicket(OTHERS, far, 0, far);
            }

            private void letGo(ServerLevel level) {
                level.getChunkSource().removeRegionTicket(OTHERS, far, 0, far);
            }

            @Override
            boolean step() {
                ServerLevel level = scene.level;
                switch (stage) {
                    case 0 -> {
                        GerRtzRewindService.clear(level.getServer());
                        owner = scene.actor();
                        ChunkPos own = owner.user().chunkPosition();
                        far = new ChunkPos(own.x + FAR_CHUNKS, own.z);
                        hold(level);
                        stage = 1;
                    }
                    case 1 -> {
                        // A ticket's level says "loaded" before the chunk and what stands in it have arrived.
                        if (level.getChunkSource().getChunkNow(far.x, far.z) == null
                                || !level.areEntitiesLoaded(far.toLong())) {
                            return false;
                        }
                        Vec3 at = Vec3.atCenterOf(far.getBlockAt(8, BlockPos.containing(scene.origin).getY(), 8));
                        ItemEntity dropped = new ItemEntity(level, at.x, at.y, at.z, new ItemStack(Items.DIAMOND));
                        dropped.setNoGravity(true);
                        dropped.setDeltaMovement(Vec3.ZERO);
                        level.addFreshEntity(dropped);
                        thing = dropped.getUUID();
                        stage = 2;
                    }
                    case 2 -> {
                        if (level.getEntity(thing) == null) {
                            return false;
                        }
                        scene.premise(GerRtzRewindService.setMark(level, owner.user(), GerMeleeGameTestScene.MARK_CHUNK_RADIUS)
                                        == GerRtzRewindService.Result.SUCCESS,
                                "the mark of the scene's own chunks is set");
                        letGo(level);
                        stage = 3;
                    }
                    case 3 -> {
                        if (level.isLoaded(far.getWorldPosition())) {
                            return false;
                        }
                        String refusal = GerRtzRewindService.stagingRefusalForTests(level, owner.user(), owner.stand());
                        helper.assertTrue(refusal.isEmpty(), scene.id
                                + ": a mark of the scene's own chunks is refused for what unloaded outside them: " + refusal);
                        hold(level);
                        stage = 4;
                    }
                    case 4 -> {
                        // The thing comes back into the level with its chunk.
                        if (level.getEntity(thing) == null) {
                            return false;
                        }
                        scene.premise(GerRtzRewindService.setMark(level, owner.user(),
                                        GerReturnToZeroMarkAbility.MARK_CHUNK_RADIUS)
                                        == GerRtzRewindService.Result.SUCCESS,
                                "the mark of the ability's 8 chunks is set");
                        letGo(level);
                        stage = 5;
                    }
                    case 5 -> {
                        if (level.isLoaded(far.getWorldPosition())) {
                            return false;
                        }
                        String refusal = GerRtzRewindService.stagingRefusalForTests(level, owner.user(), owner.stand());
                        helper.assertTrue(refusal.startsWith(GerRtzRewindService.Result.UNLOADED_TARGET + ": ")
                                        && refusal.contains("is no longer in the level"),
                                scene.id + ": a mark of 8 chunks whose thing unloaded with its chunk is not refused"
                                        + " for it: " + refusal);
                        GerRtzRewindService.Result result = GerRtzRewindService.rewind(
                                level, owner.user(), owner.stand(), owner.power(), 0);
                        helper.assertTrue(result == GerRtzRewindService.Result.UNLOADED_TARGET
                                        && GerRtzRewindService.hasMark(owner.user()),
                                scene.id + ": the press was not refused with its mark kept: " + result + " "
                                        + GerRtzRewindService.lastRefusalForTests());
                        hold(level);
                        stage = 6;
                    }
                    default -> {
                        // Nothing of this test stays in the world for a later batch's mark.
                        Entity back = level.getEntity(thing);
                        if (back == null) {
                            return false;
                        }
                        back.discard();
                        letGo(level);
                        GerRtzRewindService.clear(level.getServer());
                        return true;
                    }
                }
                return false;
            }
        }.start();
    }
}
