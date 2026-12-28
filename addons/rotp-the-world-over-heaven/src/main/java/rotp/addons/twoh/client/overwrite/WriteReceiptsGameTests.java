package rotp.addons.twoh.client.overwrite;

import java.util.List;
import java.util.Map;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.OwCodes.Group;
import rotp.addons.twoh.client.overwrite.OwCodes.ResultCode;
import rotp.addons.twoh.client.overwrite.OwCodes.StateCode;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WriteReceiptsGameTests {
    private WriteReceiptsGameTests() {}

    private static WriteReceipts.Line mark(int row, ResultCode code, String name) {
        return new WriteReceipts.Line(TargetKind.MARK, row,
                new OwModel.Result(code, null, 3, Component.literal(name), 0, Group.VITAL, 0));
    }

    @GameTest(template = "empty", batch = "twoh_write_receipts")
    public static void anInstantWriteIsAnsweredWithoutACharge(GameTestHelper helper) {
        helper.assertTrue(WriteReceipts.shown(false, 0), "A write's answer came with no charge and was dropped");
        helper.assertTrue(WriteReceipts.shown(true, 60), "Over Heaven's end must be told");
        helper.assertFalse(WriteReceipts.shown(false, 60), "A charged end whose charge is gone must stay quiet");
        helper.succeed();
    }

    /** Plain writes stay possible while he speaks: their answer must not take the running charge off the HUD. */
    @GameTest(template = "empty", batch = "twoh_write_receipts")
    public static void onlyItsOwnEndTakesTheChargeAway(GameTestHelper helper) {
        helper.assertTrue(WriteReceipts.endsCharge(41) && !WriteReceipts.endsCharge(0),
                "A write made while he speaks ended the charge on the HUD");
        helper.succeed();
    }

    /** He sees what he has written and what comes back, and he knows what he has stopped; only a refusal needs words. */
    @GameTest(template = "empty", batch = "twoh_write_receipts")
    public static void onlyWhatDidNotGoThroughHasALine(GameTestHelper helper) {
        for (var code : List.of(ResultCode.SUCCESS, ResultCode.CLAMPED, ResultCode.CLAMPED_BY_TARGET, ResultCode.RUNNING,
                ResultCode.CANCELLED)) {
            helper.assertTrue(OwFeedback.line(List.of(mark(0, code, "Cow").result())) == null,
                    code + " was announced to the one who did it");
        }
        helper.assertTrue(OwFeedback.line(List.of(mark(0, ResultCode.SUCCESS, "Cow").result(),
                mark(1, ResultCode.TARGET_LOST, "Wolf").result())) != null, "A refusal among written rows was not told");
        helper.succeed();
    }

    /** He pressed to stop what was on his screen; he cannot have seen in time that it had just ended. */
    @GameTest(template = "empty", batch = "twoh_write_receipts")
    public static void aPressJustAfterTheEndIsStillAStop(GameTestHelper helper) {
        var spoken = new SpokenShown();
        helper.assertFalse(spoken.stops(1_000), "A press with nothing on the screen is no stop");
        spoken.show(true, 1_000);
        spoken.show(true, 2_000);
        helper.assertTrue(spoken.stops(3_000), "A press while the write is on the screen is a stop");
        spoken.show(false, 3_000);
        spoken.show(false, 3_100);
        helper.assertTrue(spoken.stops(3_000 + SpokenShown.REACTION_MILLIS - 1)
                && !spoken.stops(3_000 + SpokenShown.REACTION_MILLIS), "The end is known after a moment, not at once and not never");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_write_receipts")
    public static void aWorldWritesRefusalShowsOnlyWhereItWasAsked(GameTestHelper helper) {
        var rule = new WriteReceipts.Receipt(List.of(world(-1)), false, 0, 1);
        var area = new WriteReceipts.Receipt(List.of(world(4)), false, 0, 1);
        helper.assertTrue(WriteReceipts.lineFor(rule, TargetKind.WORLD, -1, -1) != null
                && WriteReceipts.lineFor(area, TargetKind.WORLD, -1, 4) != null, "A world write's refusal was lost");
        helper.assertTrue(WriteReceipts.lineFor(rule, TargetKind.WORLD, -1, 4) == null
                        && WriteReceipts.lineFor(area, TargetKind.WORLD, -1, -1) == null
                        && WriteReceipts.lineFor(area, TargetKind.WORLD, -1, 3) == null,
                "A world write's refusal shows on another world write");
        helper.succeed();
    }

    private static WriteReceipts.Line world(int operation) {
        return new WriteReceipts.Line(TargetKind.WORLD, -1, new OwModel.Result(ResultCode.NO_SOULS, null, operation,
                Component.literal("World"), 0, Group.TIME, 0));
    }

    @GameTest(template = "empty", batch = "twoh_write_receipts")
    public static void onlyTheAnswerToThisPressCounts(GameTestHelper helper) {
        var book = new ReceiptBook(100);
        book.add(List.of(held(0, ResultCode.SUCCESS)), false, 1);
        long pressed = book.last();
        helper.assertTrue(WriteReceipts.answer(book.after(pressed), TargetKind.HELD, 0) == null,
                "The answer of an earlier write was taken for this press");
        book.add(List.of(held(1, ResultCode.NO_SOULS)), false, 5);
        helper.assertTrue(WriteReceipts.answer(book.after(pressed), TargetKind.HELD, 0) == null,
                "The other hand's answer was taken for this press");
        var mine = held(0, ResultCode.NO_SOULS);
        book.add(List.of(mine), false, 6);
        helper.assertTrue(WriteReceipts.answer(book.after(pressed), TargetKind.HELD, 0) == mine,
                "The answer to this press must reach the editor");
        helper.succeed();
    }

    /** More marks than one request takes: the server answers each request, and both answers come within one tick. */
    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void eachAnswerToALongBatchIsRead(GameTestHelper helper) {
        var book = new ReceiptBook(100);
        long pressed = book.last();
        book.add(List.of(mark(0, ResultCode.SUCCESS, "Zombie"), mark(1, ResultCode.OUT_OF_REACH, "Golem")), true, 5);
        book.add(List.of(mark(32, ResultCode.SUCCESS, "Wolf")), true, 5);
        var lines = book.after(pressed).stream().flatMap(receipt -> receipt.lines().stream()).toList();
        helper.assertValueEqual(WriteReceipts.writtenMarks(lines), List.of(0, 32), "The rows that lose their tick");
        helper.assertValueEqual(WriteReceipts.batchReasons(lines), Map.of(1, StateCode.OUT_OF_REACH.label()),
                "The rows that say why they stayed");
        helper.assertTrue(book.after(book.last()).isEmpty(), "An answer that was read is read again");
        helper.succeed();
    }

    private static WriteReceipts.Line held(int hand, ResultCode code) {
        return new WriteReceipts.Line(TargetKind.HELD, hand,
                new OwModel.Result(code, null, 3, Component.literal("Apple"), 0, Group.ITEM, 0));
    }

    @GameTest(template = "empty", batch = "twoh_write_receipts")
    public static void plainRefusalNeverSaysAvailable(GameTestHelper helper) {
        var refused = mark(0, ResultCode.REFUSED, "Cow").result();
        var noReason = Component.translatable("overwrite.rotp_twoh.result.not_applied");
        helper.assertTrue(noReason.equals(OwFeedback.line(List.of(refused))),
                "A plain refusal must stand alone without an availability label");
        var ok = new OwModel.Result(ResultCode.REFUSED, OwCodes.StateCode.OK, 3, refused.target(), 0, Group.VITAL, 0);
        helper.assertTrue(noReason.equals(OwFeedback.line(List.of(ok))),
                "An available operation is not a reason for refusal");
        var specific = new OwModel.Result(ResultCode.REFUSED, OwCodes.StateCode.NO_PERMISSION, 3, refused.target(),
                0, Group.VITAL, 0);
        helper.assertTrue(OwCodes.StateCode.NO_PERMISSION.label().equals(OwFeedback.line(List.of(specific))),
                "A specific refusal must say its reason alone");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_write_receipts")
    public static void aBatchKeepsOnlyItsRefusedRowsTicked(GameTestHelper helper) {
        List<WriteReceipts.Line> lines = List.of(mark(0, ResultCode.SUCCESS, "Zombie"),
                mark(4, ResultCode.OUT_OF_REACH, "Golem"), mark(7, ResultCode.CLAMPED, "Wolf"),
                mark(9, ResultCode.CLAMPED_BY_TARGET, "Vampire"));
        helper.assertTrue(WriteReceipts.writtenMarks(lines).equals(List.of(0, 7, 9)),
                "Written rows: " + WriteReceipts.writtenMarks(lines));
        Component failed = WriteReceipts.batchFailures(lines);
        helper.assertTrue(failed != null && failed.getContents() instanceof TranslatableContents words
                && words.getArgs().length == 2 && Integer.valueOf(1).equals(words.getArgs()[0])
                && words.getArgs()[1] instanceof Component names && names.getString().equals("Golem"),
                "The failure line must name only the refused row: " + failed);
        helper.assertTrue(WriteReceipts.batchFailures(List.of(mark(0, ResultCode.SUCCESS, "Zombie"))) == null,
                "A batch written in full names nothing");
        WriteReceipts.Receipt single = new WriteReceipts.Receipt(List.of(mark(4, ResultCode.OUT_OF_REACH, "Golem")),
                false, 0, 1);
        helper.assertTrue(WriteReceipts.lineFor(single, TargetKind.MARK, 4, 3) != null,
                "A single write's refusal must reach its row");
        helper.assertTrue(WriteReceipts.lineFor(single, TargetKind.MARK, 5, 3) == null,
                "Another row must not show it");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void aBatchSaysWhyEachRowStayed(GameTestHelper helper) {
        var reasons = WriteReceipts.batchReasons(List.of(mark(0, ResultCode.SUCCESS, "Zombie"),
                mark(4, ResultCode.OUT_OF_REACH, "Golem"), refused(5, StateCode.IMMUNE), refused(6, null),
                new WriteReceipts.Line(TargetKind.MARK, 7, new OwModel.Result(ResultCode.NO_SOULS, null, 3,
                        Component.literal("Cow"), 120, Group.VITAL, 0)),
                mark(8, ResultCode.REFUSED_PROTECTED, "Villager"), mark(9, ResultCode.CANCELLED, "Wolf"),
                mark(10, ResultCode.WAITS, "Cow"), mark(11, ResultCode.TRY_AGAIN, "Pig"),
                mark(12, ResultCode.OCCUPIED, "Sheep"), mark(13, ResultCode.RUNNING, "Horse")));
        Map<Integer, Component> expected = Map.of(4, StateCode.OUT_OF_REACH.label(), 5, StateCode.IMMUNE.label(),
                6, Component.translatable("overwrite.rotp_twoh.result.not_applied"),
                7, Component.translatable("overwrite.rotp_twoh.result.no_souls", "120"),
                8, StateCode.PROTECTED.label(), 10, Component.translatable("message.rotp_twoh.overwrite.form_waits"),
                11, Component.translatable("overwrite.rotp_twoh.result.try_again"),
                12, Component.translatable("gui.rotp_twoh.external.occupied"));
        helper.assertValueEqual(reasons, expected, "Why each row stayed as it was");
        helper.succeed();
    }

    private static WriteReceipts.Line refused(int row, StateCode reason) {
        return new WriteReceipts.Line(TargetKind.MARK, row, new OwModel.Result(ResultCode.REFUSED, reason, 3,
                Component.literal("Wither"), 0, Group.VITAL, 0));
    }

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void anAreaAnswersOnTheRowItWasWrittenOn(GameTestHelper helper) {
        var some = new WriteReceipts.Receipt(List.of(mark(4, ResultCode.REFUSED_PROTECTED, "Villager"),
                mark(4, ResultCode.SUCCESS, "Cow"), mark(4, ResultCode.SUCCESS, "Pig")), true, 0, 1);
        helper.assertTrue(WriteReceipts.lineFor(some, TargetKind.MARK, 4, 3) == some.lines().get(1),
                "What was written around the target must show on its row");
        var none = new WriteReceipts.Receipt(List.of(mark(4, ResultCode.REFUSED_PROTECTED, "Villager"),
                mark(4, ResultCode.OUT_OF_REACH, "Cow")), true, 0, 2);
        helper.assertTrue(WriteReceipts.lineFor(none, TargetKind.MARK, 4, 3) == none.lines().getFirst(),
                "An area where nothing was written must say why");
        var rows = new WriteReceipts.Receipt(List.of(mark(4, ResultCode.SUCCESS, "Cow"), mark(5, ResultCode.SUCCESS, "Pig")),
                true, 0, 3);
        helper.assertTrue(WriteReceipts.lineFor(rows, TargetKind.MARK, 4, 3) == null,
                "A batch over several rows answers in the batch");
        helper.succeed();
    }
}
