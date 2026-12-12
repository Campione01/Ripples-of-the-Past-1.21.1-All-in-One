package rotp.addons.twoh.client.overwrite;

import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.OwCodes.Group;
import rotp.addons.twoh.client.overwrite.OwCodes.ResultCode;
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

    @GameTest(template = "empty", batch = "twoh_write_receipts")
    public static void aBatchKeepsOnlyItsRefusedRowsTicked(GameTestHelper helper) {
        List<WriteReceipts.Line> lines = List.of(mark(0, ResultCode.SUCCESS, "Zombie"),
                mark(4, ResultCode.OUT_OF_REACH, "Golem"), mark(7, ResultCode.CLAMPED, "Wolf"));
        helper.assertTrue(WriteReceipts.writtenMarks(lines).equals(List.of(0, 7)),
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
}
