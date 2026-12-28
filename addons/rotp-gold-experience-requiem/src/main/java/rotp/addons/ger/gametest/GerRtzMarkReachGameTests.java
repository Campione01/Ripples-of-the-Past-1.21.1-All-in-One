package rotp.addons.ger.gametest;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.ability.GerReturnToZeroAbility;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Actor;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Sequence;
import rotp.addons.ger.network.GerRtzPayloads.RunningPayload;
import rotp.addons.ger.state.GerRtzRewindService;
import rotp.core.gametest.NoGameTestChunkMargin;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;

/**
 * Where the first use of Return to Zero is taken, what its user is told of it, and that the second reaches what lies in a
 * chunk nobody holds loaded any more.
 */
@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerRtzMarkReachGameTests {
    /** Stands for another player's ticket: it holds a chunk far from the scene, and is taken away. */
    private static final TicketType<ChunkPos> OTHERS =
            TicketType.create("rotp_ger_gametest_others", Comparator.comparingLong(ChunkPos::toLong));
    private static final int STEP_LIMIT_TICKS = 6000;

    private GerRtzMarkReachGameTests() {}

    private static void blockedFirstUse(GameTestHelper helper, Actor owner) {
        var skill = owner.power().getAbility(GoldExperienceRequiemAddon.GER_RETURN_TO_ZERO_NAME);
        helper.assertTrue(skill.checkConditions(owner.power()).isPositive(), "The skill must be usable before entry");
        try (var ignored = GerBlockedDimension.block(helper.getLevel())) {
            helper.assertTrue(!skill.checkConditions(owner.power()).isPositive(),
                    "A blocked dimension offered the key");
            BufferingState input = BufferingState.clickOnly();
            skill.onKeyPress(helper.getLevel(), owner.user(), null, InputMethod.CLICK, 0, input);
            helper.assertTrue(!input.isActionSuccess && owner.stand().getCurStandAction() == null,
                    "A cached press started an action after entry");
            GerRtzRewindService.begin(helper.getLevel(), owner.user());
            helper.assertTrue(!GerRtzRewindService.isRunning(owner.user()),
                    "A first use on its way was taken after entry");
        }
    }

    @GameTest(template = "empty", batch = "ger_rtz_mark_feedback", timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS)
    public static void theFirstUseIsRefusedInABlockedLevelAndTellsItsUserOnlyThatItRuns(GameTestHelper helper) {
        new Sequence(helper, "rtz/first-use", 50) {
            private Actor owner;
            private GerRtzUses uses;
            private int receivedBefore;

            @Override
            boolean step() {
                if (owner == null) {
                    owner = scene.actor();
                    uses = new GerRtzUses(scene, owner);
                    blockedFirstUse(helper, owner);
                    receivedBefore = owner.received().size();
                }
                if (!uses.begun()) {
                    return false;
                }
                List<Object> since = owner.received().subList(receivedBefore, owner.received().size());
                long messages = since.stream().filter(ClientboundSystemChatPacket.class::isInstance).count();
                helper.assertTrue(messages == 0, "The first use sent " + messages + " messages");
                List<RunningPayload> told = since.stream()
                        .filter(RunningPayload.class::isInstance).map(RunningPayload.class::cast).toList();
                helper.assertTrue(told.size() == 1
                                && told.get(0).owner().equals(owner.user().getUUID())
                                && told.get(0).endsAt() > scene.level.getGameTime()
                                && told.get(0).endsAt() <= scene.level.getGameTime()
                                        + GerReturnToZeroAbility.DURATION_TICKS
                                && owner.user().chunkPosition().equals(told.get(0).center())
                                && scene.level.dimension().equals(told.get(0).level()),
                        "The user's client learned of the first use: " + told);
                return true;
            }
        }.start();
    }

    // Every step waits for a chunk or its entities to come or go, which takes a few ticks on an idle machine and many
    // on a busy one (the server ticks without pause): the limit is wide and never reached in passing.
    @NoGameTestChunkMargin
    @GameTest(template = "empty", timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + STEP_LIMIT_TICKS + 100,
            batch = "ger_rtz_mark_reach")
    public static void aThingWhoseChunkHasUnloadedGoesBackAllTheSame(GameTestHelper helper) {
        new Sequence(helper, "rtz/mark-reach", STEP_LIMIT_TICKS) {
            private GerRtzUses uses;
            private ChunkPos far;
            private Vec3 at;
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
                        Actor owner = scene.actor();
                        uses = new GerRtzUses(scene, owner);
                        ChunkPos own = owner.user().chunkPosition();
                        far = new ChunkPos(own.x + GerReturnToZeroAbility.CHUNK_RADIUS, own.z);
                        hold(level);
                        stage = 1;
                    }
                    case 1 -> {
                        // A ticket's level says "loaded" before the chunk and what stands in it have arrived.
                        if (level.getChunkSource().getChunkNow(far.x, far.z) == null
                                || !level.areEntitiesLoaded(far.toLong())) {
                            return false;
                        }
                        at = Vec3.atCenterOf(far.getBlockAt(8, BlockPos.containing(scene.origin).getY(), 8));
                        ItemEntity dropped = new ItemEntity(level, at.x, at.y, at.z, new ItemStack(Items.DIAMOND));
                        dropped.setNoGravity(true);
                        dropped.setDeltaMovement(Vec3.ZERO);
                        level.addFreshEntity(dropped);
                        thing = dropped.getUUID();
                        stage = 2;
                    }
                    case 2 -> {
                        Entity lying = level.getEntity(thing);
                        if (lying == null || !uses.begun()) {
                            return false;
                        }
                        lying.setPos(at.add(3, 0, 0));
                        letGo(level);
                        stage = 3;
                    }
                    case 3 -> {
                        if (level.isLoaded(far.getWorldPosition()) || level.getEntity(thing) != null
                                || !uses.zeroed()) {
                            return false;
                        }
                        hold(level);
                        stage = 4;
                    }
                    default -> {
                        // The thing comes back into the level with its chunk.
                        if (level.getEntity(thing) == null) {
                            return false;
                        }
                        List<ItemEntity> there = level.getEntitiesOfClass(ItemEntity.class, new AABB(at, at).inflate(6.0D),
                                item -> item.getItem().is(Items.DIAMOND));
                        List<Vec3> places = there.stream().map(Entity::position).toList();
                        // Nothing of this test stays in the world for a later batch.
                        there.forEach(Entity::discard);
                        letGo(level);
                        helper.assertTrue(places.size() == 1 && places.get(0).distanceTo(at) < 1.0D,
                                scene.id + ": a thing whose chunk had unloaded lies once where it lay at the first use, "
                                        + at + ": " + places);
                        return true;
                    }
                }
                return false;
            }
        }.start();
    }
}
