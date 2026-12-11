package rotp.addons.twoh;

import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.net.OverwriteClientPayloads;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.rewind.TwohRewindJournal;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.RewindTransaction;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohOverwriteRewindGameTests {
    private static final float MARK_HEALTH = 4;
    private static final float HEALED_HEALTH = 8;

    private TwohOverwriteRewindGameTests() {}

    @GameTest(template = "empty", batch = "twoh_overwrite_rewind", timeoutTicks = 100)
    public static void a48SuccessfulOverwriteSurvivesCoreRewind(GameTestHelper helper) {
        var scene = new Scene(helper);
        var player = new TwohMockPlayer(helper);
        var stand = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(player);
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(stand)).applied()
                        && stand.summon(player, power), "A48 fixture could not summon TWOH");
        TwohSoulEnergy.set(player, 100);

        var server = scene.level.getServer();
        var opened = WorldHistory.openWholeWorld(server,
                WholeWorldRequest.of(TheWorldOverHeavenAddon.id("gametest_overwrite_rewind"), null)
                        .keepSavedData(TwohRewindJournal.DATA_NAME));
        helper.assertTrue(opened.opened(), "A48 fixture could not open world history: " + opened.refusal());
        scene.history = opened.session();

        helper.runAfterDelay(1, () -> {
            helper.assertTrue(scene.history.state() == HistorySession.State.OPEN
                            && scene.level.getGameTime() > scene.history.markGameTime(),
                    "A48 fixture must take the history mark before charging");
            helper.assertTrue(OverwriteMarks.contact(player, scene.overwritten), "A48 fixture could not mark the cow");
            var runtime = new TwohOverwriteRuntime();
            var data = TwohOverwriteRuntime.state(player);
            helper.assertTrue(runtime.openPage(player), "A48 fixture could not open the overwrite page");
            var page = data.session.open(player, data);
            helper.assertTrue(page.marks().size() == 1 && page.marks().getFirst().entityId() == scene.overwritten.getId(),
                    "A48 fixture expected exactly the intended marked cow");
            var row = new TargetRef(TargetKind.MARK, page.marks().getFirst().row());
            var order = new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("heal"), TargetMode.CROSSHAIR,
                    HEALED_HEALTH - MARK_HEALTH, "", "normal", false, null);
            TwohOverwriteRuntime.arm(player, new OverwriteClientPayloads.Arm(page.nonce(), row, order.wire(-1), -1));
            helper.assertTrue(data.assignments.size() == 1 && runtime.startCharge(player),
                    "A48 fixture could not charge the armed heal");

            helper.runAfterDelay(55, () -> {
                runtime.releaseCharge(player, true);
                helper.assertTrue(scene.overwritten.getHealth() == HEALED_HEALTH && TwohSoulEnergy.get(player) < 100
                                && data.assignments.isEmpty(), "A48 fixture did not complete a paid overwrite");
                scene.control.setHealth(HEALED_HEALTH);
                rewind(helper, scene);
            });
        });
    }

    private static void rewind(GameTestHelper helper, Scene scene) {
        var result = new RewindTransaction[1];
        helper.assertTrue(WorldHistory.runAtSafePoint(scene.level.getServer(), () -> {
            var transaction = scene.history.prepareRewind(RewindRequest.EVERYTHING.respectingTimeImmunities());
            result[0] = transaction;
            transaction.run();
        }), "A48 fixture could not queue the core rewind");

        helper.runAfterDelay(1, () -> {
            var transaction = result[0];
            helper.assertTrue(transaction != null, "A48 core rewind did not reach its safe point");
            helper.assertTrue(transaction.ready(), "A48 core rewind was refused: " + transaction.refusal());
            helper.assertTrue(transaction.committed(), "A48 core rewind did not commit");
            helper.assertTrue(scene.level.getEntity(scene.control.getUUID()) instanceof Cow restored
                            && restored != scene.control && restored.getHealth() == MARK_HEALTH,
                    "A48 core rewind did not restore the cow changed outside overwrite");
            helper.assertTrue(scene.level.getEntity(scene.overwritten.getUUID()) == scene.overwritten
                            && scene.overwritten.getHealth() == HEALED_HEALTH,
                    "A48 core rewind replaced or unhealed the successfully overwritten cow");
            helper.succeed();
        });
    }

    private static final class Scene implements GameTestListener {
        private final ServerLevel level;
        private final Cow overwritten;
        private final Cow control;
        private WholeWorldSession history;

        private Scene(GameTestHelper helper) {
            level = helper.getLevel();
            overwritten = cow(helper, new BlockPos(2, 2, 2));
            control = cow(helper, new BlockPos(4, 2, 2));
            helper.testInfo.addListener(this);
        }

        private static Cow cow(GameTestHelper helper, BlockPos position) {
            var cow = helper.spawnWithNoFreeWill(EntityType.COW, position);
            cow.setNoGravity(true);
            cow.setHealth(MARK_HEALTH);
            return cow;
        }

        private void close() {
            if (history != null) {
                history.close();
            }
            discard(overwritten.getUUID());
            discard(control.getUUID());
        }

        private void discard(UUID id) {
            var entity = level.getEntity(id);
            if (entity != null) {
                entity.discard();
            }
        }

        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) { close(); }
    }
}
