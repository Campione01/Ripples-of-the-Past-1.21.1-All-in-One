package rotp.addons.twoh.client.overwrite.page;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.OwCodes;
import rotp.addons.twoh.client.overwrite.OwCodes.Group;
import rotp.addons.twoh.client.overwrite.OwCodes.ResultCode;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwModel;
import rotp.addons.twoh.client.overwrite.OwRequests;
import rotp.addons.twoh.client.overwrite.WriteReceipts;
import rotp.addons.twoh.client.overwrite.race.RaceModel;
import rotp.addons.twoh.client.overwrite.race.RaceStore;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;

/** One press on the page is one write, and once that is done the page has nothing against it. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PagePressGameTests {
    private PagePressGameTests() {}

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void aHeldEnterIsOnePress(GameTestHelper helper) {
        var enter = new OnePress();
        helper.assertTrue(enter.begins() && !enter.begins() && !enter.begins(), "The repeats of a held key press again");
        enter.released();
        helper.assertTrue(enter.begins(), "The next press is lost");
        enter.shown(true);
        helper.assertFalse(enter.begins(), "The press that opened a screen presses on it as well");
        enter.shown(false);
        helper.assertTrue(enter.begins(), "A key let go of in another screen stays down for this one");
        helper.succeed();
    }

    /** His own writes, newest first: he takes back 7, and 6 moves up under the pointer. */
    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void aDoubleClickOnRestoreTakesBackOneWrite(GameTestHelper helper) {
        var rows = new RowGuard();
        rows.show("mine", List.of(7L, 6L, 5L), 100);
        helper.assertTrue(rows.takes(7, 100), "A list just opened takes no press");
        rows.press(7, 100);
        rows.show("mine", List.of(7L, 6L, 5L), 101);
        helper.assertTrue(!rows.takes(7, 101) && rows.takes(6, 101), "The second press before the answer, or another row's");
        rows.show("mine", List.of(6L, 5L), 104);
        helper.assertFalse(rows.takes(6, 104), "The second click falls on the row that moved up");
        rows.show("mine", List.of(6L, 5L), 120);
        helper.assertTrue(rows.takes(6, 120), "The row that moved up takes no press any more");
        rows.press(6, 120);
        rows.refused(6);
        helper.assertTrue(rows.takes(6, 121), "A write that was not taken back takes no second press");
        rows.press(6, 121);
        rows.show("mine", List.of(6L, 5L), 121 + OwRequests.ANSWER_TICKS);
        helper.assertTrue(rows.takes(6, 121 + OwRequests.ANSWER_TICKS), "A press that is never answered shuts the row for good");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void theSearchHidesWritesButForgetsNone(GameTestHelper helper) {
        var defs = new OwModel.Defs(0, List.of(op(0, "some_mod:deep_calm"), op(1, "other_mod:sharp_edge")));
        var ledger = List.of(new OwModel.LedgerEntry(7, 0, Component.literal("Cow"), Component.literal("Overworld 1 64 1"), false),
                new OwModel.LedgerEntry(6, 1, Component.literal("Pig"), Component.literal("Nether 5 70 5"), true),
                new OwModel.LedgerEntry(5, 0, Component.literal("Someone"), null, false));
        Map.of("", List.of(7L, 6L, 5L), "calm", List.of(7L, 5L), "pig", List.of(6L), "nether", List.of(6L),
                "sharp_edge", List.of(6L), "mod:other_mod ", List.of(6L), "creeper", List.<Long>of()).forEach((typed, found) -> {
            var rows = LedgerRows.of(ledger, defs, typed, namespace -> namespace);
            helper.assertValueEqual(rows.shown().stream().map(OwModel.LedgerEntry::id).toList(), found, "Found by '" + typed + "'");
            helper.assertValueEqual(rows.ids(), List.of(7L, 6L, 5L), "The writes that still stand, with '" + typed + "' typed");
        });
        helper.succeed();
    }

    private static OwModel.OpDef op(int index, String id) {
        return new OwModel.OpDef(index, ResourceLocation.parse(id), Group.VITAL, OwCodes.Kind.EVENT, OwModel.T_SELF, null, List.of());
    }

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void whatHeWroteStandsUntilHePicksSomethingElse(GameTestHelper helper) {
        var answers = new ArrayList<WriteReceipts.Receipt>();
        var wrote = new WrittenChoice(seq -> answers.stream().filter(answer -> answer.seq() > seq).toList());
        answers.add(answer(ResultCode.SUCCESS, 1));
        helper.assertFalse(wrote.stands("five"), "Nothing was pressed");
        wrote.pressed(TargetKind.SELF, -1, 3, "five", 1, 0);
        helper.assertFalse(wrote.stands("five"), "The answer to an earlier press was taken for this one");
        answers.add(answer(ResultCode.SUCCESS, 2));
        helper.assertTrue(wrote.stands("five") && wrote.stands("five"), "Right after the write the page has something against it");
        helper.assertFalse(wrote.stands("six"), "Another amount hides its reason");
        helper.assertFalse(wrote.stands("five"), "Picked anew, the same amount hides its reason");

        wrote.pressed(TargetKind.SELF, -1, 3, "seven", 2, 0);
        answers.add(answer(ResultCode.NO_SOULS, 3));
        helper.assertFalse(wrote.stands("seven"), "A refused write counts as written");

        wrote.pressed(TargetKind.SELF, -1, 3, "a cow", 3, 0);
        answers.add(answer(ResultCode.SUCCESS, 4));
        helper.assertTrue(wrote.stands("a cow"), "The change of form is not known as written");
        wrote.moved(TargetKind.MARK, 2, "a cow, by its new row");
        helper.assertTrue(wrote.stands("a cow, by its new row"), "What it became has something against it at once");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void aDoubleClickOnInscribeIsOneWrite(GameTestHelper helper) {
        var answers = new ArrayList<WriteReceipts.Receipt>();
        var wrote = new WrittenChoice(seq -> answers.stream().filter(answer -> answer.seq() > seq).toList());
        helper.assertTrue(wrote.takes(TargetKind.SELF, -1, 3, 100), "A button nobody has pressed is shut");
        wrote.pressed(TargetKind.SELF, -1, 3, "five", 0, 100);
        helper.assertTrue(!wrote.takes(TargetKind.SELF, -1, 3, 119) && wrote.takes(TargetKind.SELF, -1, 3, 120),
                "A press without an answer shuts the button for more or less than a second");
        helper.assertTrue(wrote.takes(TargetKind.SELF, -1, 4, 101), "Another button waits for the answer too");

        // alone in his world the answer is there within a tick or two, before the second click
        answers.add(answer(ResultCode.SUCCESS, 1));
        helper.assertTrue(!wrote.takes(TargetKind.SELF, -1, 3, 104) && wrote.takes(TargetKind.SELF, -1, 3, 110),
                "The second click after a quick answer writes again, or he cannot write the same once more");

        wrote.pressed(TargetKind.SELF, -1, 3, "a cow", 1, 150);
        answers.add(answer(ResultCode.SUCCESS, 2));
        helper.assertTrue(wrote.stands("a cow"), "The change of form is not known as written");
        wrote.moved(TargetKind.MARK, 2, "a cow, by its new row");
        helper.assertTrue(!wrote.takes(TargetKind.MARK, 2, 3, 152) && wrote.takes(TargetKind.MARK, 2, 3, 160),
                "The second click falls on what the target became");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void aDoubleClickOnARaceIsOneWrite(GameTestHelper helper) {
        var nonce = new SessionNonce(5, 6);
        try {
            var first = priced(nonce, 100);
            helper.assertTrue(RaceStore.takes(first, 101), "A price nobody has pressed for takes no press");
            RaceStore.pressed(first, 101);
            helper.assertTrue(!RaceStore.takes(first, 120) && RaceStore.takes(first, 121),
                    "A press without an answer shuts the button for more or less than a second");
            RaceStore.acceptQuote(nonce, TargetKind.SELF, -1, race(RaceModel.Phase.END));
            helper.assertFalse(RaceStore.takes(RaceStore.quote(nonce, TargetKind.SELF, -1), 200),
                    "What is written takes a press before it has a new price");
            var second = priced(nonce, 103);
            helper.assertTrue(!RaceStore.takes(second, 104) && RaceStore.takes(second, 111),
                    "The second click falls on the price after the write");
        } finally {
            RaceStore.reset();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void aRaceIsPricedAgainOnceItsTargetIsNear(GameTestHelper helper) {
        var nonce = new SessionNonce(7, 8);
        try {
            var price = priced(nonce, 100);
            RaceStore.nearAgain(nonce, TargetKind.SELF, -1, 101);
            helper.assertTrue(RaceStore.quote(nonce, TargetKind.SELF, -1) == price && !RaceStore.lost(101),
                    "A price that stands is asked for again");
            RaceStore.previewSent(nonce, TargetKind.SELF, -1, 102);
            RaceStore.acceptQuote(nonce, TargetKind.SELF, -1, new RaceModel.Quote(RaceModel.Phase.QUOTE,
                    RaceModel.Code.OUT_OF_REACH, 0, false, false, false, Map.of()));
            helper.assertFalse(RaceStore.lost(103), "It is asked for again while he is still too far away");
            RaceStore.nearAgain(nonce, TargetKind.SELF, -1, 103);
            helper.assertTrue(RaceStore.quote(nonce, TargetKind.SELF, -1) == null && RaceStore.lost(103),
                    "What was refused for the distance stays refused beside him");
        } finally {
            RaceStore.reset();
        }
        helper.succeed();
    }

    private static RaceModel.Quote priced(SessionNonce nonce, long now) {
        RaceStore.previewSent(nonce, TargetKind.SELF, -1, now);
        RaceStore.acceptQuote(nonce, TargetKind.SELF, -1, race(RaceModel.Phase.QUOTE));
        return RaceStore.quote(nonce, TargetKind.SELF, -1);
    }

    private static RaceModel.Quote race(RaceModel.Phase phase) {
        return new RaceModel.Quote(phase, RaceModel.Code.OK, 40, true, false, false, Map.of());
    }

    private static WriteReceipts.Receipt answer(ResultCode code, long seq) {
        return new WriteReceipts.Receipt(List.of(new WriteReceipts.Line(TargetKind.SELF, -1,
                new OwModel.Result(code, null, 3, Component.literal("DIO"), 0, Group.VITAL, 0))), false, 0, seq);
    }
}
