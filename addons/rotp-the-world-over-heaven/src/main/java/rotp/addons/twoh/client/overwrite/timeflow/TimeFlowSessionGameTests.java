package rotp.addons.twoh.client.overwrite.timeflow;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.CorpsePower;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.OwRows;
import rotp.addons.twoh.client.overwrite.timeflow.TimeFlowSession.Asked;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.timeflow.TimeFlowPayloads;
import rotp.addons.twoh.timeflow.TimeFlowPayloads.Purpose;
import rotp.addons.twoh.timeflow.TimeFlowSpec;
import rotp.addons.twoh.timeflow.TimeFlowSpec.Thought;
import rotp.addons.twoh.timeflow.TwohTimeFlow;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;

/** What the time-flow page allows and says before the server is asked. Pure classes, so they run on the GameTest server. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TimeFlowSessionGameTests {
    private static final String BATCH = "twoh_client_time_flow";

    private TimeFlowSessionGameTests() {}

    private static TwohTimeFlow.Limits limits(int absorbed) {
        boolean whole = absorbed == CorpsePower.PART_COUNT;
        return new TwohTimeFlow.Limits(true, 1, whole, whole, false, 0, 8, absorbed);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void d17ATimeFlowHeCannotPayIsNotAskedFor(GameTestHelper helper) {
        var session = new TimeFlowSession(new TimeFlowDraft());
        var nonce = UUID.randomUUID();
        session.accept(nonce, limits(2), null, null, List.of(), 0);
        var preview = session.preview(4);
        helper.assertFalse(session.canWrite(Long.MAX_VALUE), "Settings the server has not priced can be written");
        session.accept(nonce, limits(2), null, new TimeFlowPayloads.Reply(preview.revision(), false, preview.spec(), Code.OK, 60),
                List.of(), 5);
        helper.assertTrue(!session.canWrite(59) && session.ask(Purpose.WRITE, 6, 59) == null && session.asked() == Asked.NONE,
                "One soul short must send nothing");
        var write = session.ask(Purpose.WRITE, 6, 60);
        helper.assertTrue(write != null && write.purpose() == Purpose.WRITE && write.spec().equals(preview.spec())
                && !session.canWrite(60), "One press must ask once for the settings he sees: " + write);
        session.accept(nonce, limits(2), null, new TimeFlowPayloads.Reply(write.revision(), false, write.spec(), Code.OK, 60),
                List.of(), 8);
        helper.assertTrue(session.asked() == Asked.REFUSED && session.refusal() == Code.OK && session.canWrite(60),
                "A refusal the settings are not to blame for must be told and leave them writable");
        session.tick(6 + TimeFlowSession.TOLD_TICKS);
        helper.assertTrue(session.asked() == Asked.NONE && session.refusal() == null, "An old refusal is still told");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aYoungerWorldIsPricedAtOnce(GameTestHelper helper) {
        var session = new TimeFlowSession(new TimeFlowDraft());
        session.owner("old world");
        session.accept(UUID.randomUUID(), limits(2), null, null, List.of(), 100_000);
        session.preview(100_000);
        session.owner("young world");
        session.accept(UUID.randomUUID(), limits(2), null, null, List.of(), 50);
        helper.assertTrue(session.wantsPreview(50), "The price waits for the game time of the world he left");
        session.preview(50);
        session.clear();
        session.owner("young world");
        session.accept(UUID.randomUUID(), limits(2), null, null, List.of(), 20);
        helper.assertTrue(session.wantsPreview(20), "The price waits for the time at which he left this world");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void d5AnAreaIsAimedOnlyOnceTheServerTookIt(GameTestHelper helper) {
        var session = new TimeFlowSession(new TimeFlowDraft());
        var nonce = UUID.randomUUID();
        session.accept(nonce, limits(2), null, null, List.of(), 0);
        var preview = session.preview(4);
        session.accept(nonce, limits(2), null, new TimeFlowPayloads.Reply(preview.revision(), false, preview.spec(), Code.OK, 60),
                List.of(), 5);
        var aim = session.ask(Purpose.AIM, 6, 60);
        helper.assertTrue(aim != null && !session.mayAim(), "He may not aim before the server has the settings");
        session.accept(nonce, limits(2), aim.spec(), new TimeFlowPayloads.Reply(aim.revision(), true, aim.spec(), Code.OK, 60),
                List.of(), 8);
        helper.assertTrue(session.mayAim() && aim.spec().equals(session.aimed()), "The area the server took cannot be aimed");
        session.accept(nonce, limits(2), null, null, List.of(), 20);
        helper.assertTrue(!session.mayAim() && session.aimed() == null, "A written area can still be aimed");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void hisAnswerIsAskedForInHisOwnDarkDimensionOnlyAndForOnePage(GameTestHelper helper) {
        var draft = new TimeFlowDraft();
        var inside = new TwohTimeFlow.Limits(true, 1, true, true, true, 0, 8, CorpsePower.PART_COUNT);
        try {
            OwRows.realm(true, 0.1);
            draft.applyLimits(inside);
            helper.assertTrue(draft.scope() == Scope.REALM && draft.realmSwitches().size() == 1
                    && draft.realmSwitches().getFirst().on() && !draft.spec().permanent(), "It does not start switched on");
            draft.turnRealmAnswer();
            helper.assertTrue(!draft.realmSwitches().getFirst().on() && draft.spec().permanent(), "Switched off, it is not sent");
            draft.setScope(Scope.DIMENSION);
            helper.assertTrue(draft.realmSwitches().isEmpty() && !draft.spec().permanent(), "It is asked for a whole dimension");
            draft.setScope(Scope.AREA);
            helper.assertTrue(draft.spec().permanent(), "An area in his own has lost the answer");
            draft.forgetRealmAnswer();
            helper.assertTrue(draft.realmSwitches().getFirst().on() && !draft.spec().permanent(), "The next page starts switched off");
        } finally {
            OwRows.realm(false, 1);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void anAreaInHisListIsMeasuredInBlocks(GameTestHelper helper) {
        var area = new TimeFlowSpec(Scope.AREA, 3, 2F, Thought.DEFAULT, Map.of(), Map.of());
        helper.assertValueEqual(TimeFlowText.summary(area), Component.translatable("gui.rotp_twoh.timeflow.field.line",
                Component.translatable("gui.rotp_twoh.timeflow.scope.area_r", 48), "×2"), "An area of three chunks around his own");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void d26TheLocksCountThePartsTheServerCounts(GameTestHelper helper) {
        for (var expected : Map.of(10, "all_nine", 11, "not_here").entrySet()) {
            for (var scope : List.of(Scope.DIMENSION, Scope.UNIVERSE)) {
                helper.assertValueEqual(TimeFlowText.lockKey(scope, limits(expected.getKey())),
                        "gui.rotp_twoh.timeflow.lock." + expected.getValue(), scope + " with " + expected.getKey() + " parts absorbed");
            }
        }
        helper.assertValueEqual(TimeFlowText.lockKey(Scope.REALM, limits(9)), "gui.rotp_twoh.timeflow.lock.realm", "Outside his realm");
        helper.assertValueEqual(TimeFlowText.lockKey(Scope.UNIVERSE, TimeFlowDraft.NONE), "gui.rotp_twoh.timeflow.code.disabled",
                "With time flow switched off");
        helper.succeed();
    }
}
