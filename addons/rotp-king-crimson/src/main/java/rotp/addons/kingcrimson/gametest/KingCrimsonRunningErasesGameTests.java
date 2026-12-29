package rotp.addons.kingcrimson.gametest;

import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.network.TemporalStateSyncPayload;
import rotp.addons.kingcrimson.network.TimeEraseShiftPayload;
import rotp.addons.kingcrimson.state.KingCrimsonEraseReach;
import rotp.addons.kingcrimson.state.KingCrimsonTemporalState;
import rotp.addons.kingcrimson.state.KingCrimsonTemporalState.Mode;
import rotp.addons.kingcrimson.state.KingCrimsonTemporalStateService;

/**
 * Which erases the out-of-reach hooks take for running, and what data loaded onto a player in place, as Mandom's rewind
 * loads it, does to his erase. In a single-player game the client and the server share the class that keeps the erases.
 * Each test has a batch of its own and begins with none, since other tests' erases count too.
 */
@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonRunningErasesGameTests {
    private KingCrimsonRunningErasesGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_running_erases_sides")
    public static void aClientThatLeavesItsWorldEndsNothingForTheServer(GameTestHelper helper) {
        KingCrimsonEraseFixture fixture = new KingCrimsonEraseFixture(helper);
        ServerPlayer user = eraser(fixture, "kc-running-side");
        helper.runAfterDelay(2, () -> fixture.guarded(() -> {
            begin(helper, user);
            helper.assertTrue(!KingCrimsonTemporalState.anyErase(true), "The server's erase counts as one of the client");
            // the user's client as the sync payload leaves it
            KingCrimsonTemporalState seen = new KingCrimsonTemporalState(true);
            seen.applyClientSnapshot(Mode.TIME_ERASE.ordinal(), 100L, 300L, false, 0, false, 1L);
            helper.assertTrue(KingCrimsonTemporalState.anyErase(true), "The client does not count the erase it was told of");
            KingCrimsonTemporalState.forgetErases(true);
            helper.assertTrue(!KingCrimsonTemporalState.anyErase(true) && KingCrimsonEraseReach.isOutOfReach(user),
                    "A client that left its world put the user of an erase back within the world's reach on the server");
            KingCrimsonTemporalStateService.terminate(user);
            helper.assertTrue(!KingCrimsonTemporalState.anyErase(false), "An erase that has ended still counts as running");
            fixture.succeed();
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_running_erases_gone")
    public static void theEraseOfAPlayerWhoIsGoneNoLongerCounts(GameTestHelper helper) {
        KingCrimsonEraseFixture fixture = new KingCrimsonEraseFixture(helper);
        ServerPlayer user = eraser(fixture, "kc-running-gone");
        helper.runAfterDelay(2, () -> fixture.guarded(() -> {
            begin(helper, user);
            user.discard();
        }));
        helper.runAfterDelay(4, () -> fixture.guarded(() -> {
            helper.assertTrue(!KingCrimsonTemporalState.anyErase(false),
                    "A player who left the level in an erase leaves it counted as running");
            fixture.succeed();
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_running_erases_same")
    public static void dataFromInsideARunningEraseLeavesItAsItIs(GameTestHelper helper) {
        KingCrimsonEraseFixture fixture = new KingCrimsonEraseFixture(helper);
        ServerPlayer user = eraser(fixture, "kc-running-same");
        CompoundTag[] inside = new CompoundTag[1];
        KingCrimsonTemporalState[] running = new KingCrimsonTemporalState[1];
        helper.runAfterDelay(2, () -> fixture.guarded(() -> {
            begin(helper, user);
            running[0] = KingCrimsonEraseFixture.state(user);
            inside[0] = user.saveWithoutId(new CompoundTag());
        }));
        helper.runAfterDelay(8, () -> fixture.guarded(() -> {
            user.load(inside[0]);
            helper.assertTrue(KingCrimsonEraseFixture.state(user) == running[0] && KingCrimsonEraseFixture.erasing(user)
                            && fixture.decoys(user).size() == 1,
                    "Data from six ticks ago took the running erase's place, and what it had begun has nobody to end it");
        }));
        helper.runAfterDelay(10, () -> fixture.guarded(() -> {
            helper.assertTrue(KingCrimsonEraseReach.isOutOfReach(user), "The user of the running erase is within reach again");
            KingCrimsonTemporalStateService.terminate(user);
            helper.assertTrue(fixture.decoys(user).isEmpty(), "The erase that went on left its decoy behind");
            fixture.succeed();
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_running_erases_other")
    public static void aStateFromDataIsToldToItsPlayerAndLeavesNoEraseBehind(GameTestHelper helper) {
        KingCrimsonEraseFixture fixture = new KingCrimsonEraseFixture(helper);
        ServerPlayer user = eraser(fixture, "kc-running-other");
        helper.assertTrue(KingCrimsonEraseFixture.state(user).isIdle(), "Setup: the user is in an erase already");
        CompoundTag before = user.saveWithoutId(new CompoundTag());
        ServerPlayer other = fixture.player("kc-running-seen", 5.5D, 2.0D, 2.5D);
        Vec3 place = other.position();
        int[] sent = new int[1];
        helper.runAfterDelay(2, () -> fixture.guarded(() -> begin(helper, user)));
        helper.runAfterDelay(5, () -> fixture.guarded(() -> {
            fixture.decoys(user).forEach(fixture::track);
            helper.assertTrue(fixture.decoys(user).size() == 1 && !images(user, 0).isEmpty()
                            && !images(user, 0).getLast().images().isEmpty(),
                    "Setup: the erase has no decoy, or the other player no image in it");
            sent[0] = KingCrimsonEraseFixture.listener(user).sentCount();
            user.load(before);
            helper.assertTrue(!KingCrimsonEraseFixture.erasing(user), "Setup: the data did not end the erase");
        }));
        helper.runAfterDelay(7, () -> fixture.guarded(() -> {
            helper.assertTrue(fixture.decoys(user).isEmpty(), "The replaced erase left its decoy in the world");
            helper.assertTrue(!images(user, sent[0]).isEmpty() && images(user, sent[0]).getLast().images().isEmpty()
                            && other.position().equals(place),
                    "The user's client still shows the other player's image, or he was put on it");
            helper.assertTrue(!KingCrimsonTemporalState.anyErase(false),
                    "An erase whose state was replaced still counts as running, and holds on to its level");
            List<TemporalStateSyncPayload> told = KingCrimsonEraseFixture.listener(user)
                    .payloadsSince(sent[0], TemporalStateSyncPayload.class);
            helper.assertTrue(!told.isEmpty() && told.getLast().entityId() == user.getId()
                            && told.getLast().modeOrdinal() == Mode.IDLE.ordinal(),
                    "The user's client was not told that his erase is over: " + told);
            fixture.succeed();
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_running_erases_ended")
    public static void anEraseThatHasEndedDoesNotComeBackWithData(GameTestHelper helper) {
        KingCrimsonEraseFixture fixture = new KingCrimsonEraseFixture(helper);
        ServerPlayer user = eraser(fixture, "kc-running-ended");
        CompoundTag[] inside = new CompoundTag[1];
        helper.runAfterDelay(2, () -> fixture.guarded(() -> {
            begin(helper, user);
            inside[0] = user.saveWithoutId(new CompoundTag());
        }));
        helper.runAfterDelay(5, () -> fixture.guarded(() -> {
            KingCrimsonTemporalStateService.terminate(user);
            helper.assertTrue(!KingCrimsonEraseFixture.erasing(user), "Setup: the erase did not end");
            user.load(inside[0]);
            helper.assertTrue(KingCrimsonEraseFixture.erasing(user), "Setup: the data hold no erase");
        }));
        helper.runAfterDelay(7, () -> fixture.guarded(() -> {
            helper.assertTrue(!KingCrimsonEraseFixture.erasing(user) && !KingCrimsonTemporalState.anyErase(false)
                            && !user.hasEffect(KingCrimsonAddon.TIME_ERASE) && !user.hasEffect(MobEffects.INVISIBILITY)
                            && !KingCrimsonEraseReach.isOutOfReach(user),
                    "An erase that was over came back with the data, without a decoy");
            fixture.succeed();
        }));
    }

    private static List<TimeEraseShiftPayload> images(ServerPlayer user, int since) {
        return KingCrimsonEraseFixture.listener(user).payloadsSince(since, TimeEraseShiftPayload.class);
    }

    private static ServerPlayer eraser(KingCrimsonEraseFixture fixture, String name) {
        KingCrimsonTemporalState.forgetErases(false);
        KingCrimsonTemporalState.forgetErases(true);
        fixture.floor(12, 8);
        ServerPlayer user = fixture.player(name, 2.5D, 2.0D, 2.5D);
        fixture.kingCrimson(user, 4);
        return user;
    }

    private static void begin(GameTestHelper helper, ServerPlayer user) {
        helper.assertTrue(KingCrimsonTemporalStateService.beginTimeErase(user), "Setup: the erase did not begin");
        helper.assertTrue(KingCrimsonTemporalState.anyErase(false) && KingCrimsonEraseReach.isOutOfReach((Entity) user),
                "Setup: the user of a running erase is within reach");
    }
}
