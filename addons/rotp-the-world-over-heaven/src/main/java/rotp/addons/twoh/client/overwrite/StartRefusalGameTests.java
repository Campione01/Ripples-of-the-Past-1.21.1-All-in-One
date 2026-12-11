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
import rotp.addons.twoh.client.hud.CorpsePart;
import rotp.addons.twoh.client.overwrite.OwCodes.Group;
import rotp.addons.twoh.client.overwrite.OwCodes.ResultCode;
import rotp.addons.twoh.client.overwrite.OwCodes.StateCode;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwModel.Result;
import rotp.addons.twoh.net.OverwriteWire;
import rotp.addons.twoh.net.OverwriteWire.ChargeSkip;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;

/**
 * US-D27 (R773f2: nine parts of the Saint's Corpse and an erase of another player; the server refused it, the client
 * made an empty priced charge of the refusal and the action bar said only "0 · short 0"): a START that carries refusals
 * and no entry says why, in the line a charge's end gives, and a corpse refusal names what it takes.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StartRefusalGameTests {
    private static final String REFUSED = "overwrite.rotp_twoh.result.refused";
    private static final String NEEDS_ALL = "message.rotp_twoh.corpse.needs_all";
    private static final int NINE_PARTS = CorpsePart.ALL & ~CorpsePart.LEFT_EYE.bit();
    private static final int SPINE_ONLY = CorpsePart.SPINE.bit();
    private static final CorpseCaps.Need THREE_WITH_SPINE = new CorpseCaps.Need(3, CorpsePart.SPINE.bit());
    private static final CorpseCaps.Need SIX = new CorpseCaps.Need(6, 0);

    private StartRefusalGameTests() {}

    private static ChargeSkip skip(Code code, Double number) {
        var target = new OverwriteWire.TargetDescriptor(new OverwriteWire.TargetRef(OverwriteWire.TargetKind.CROSSHAIR, -1),
                7, Component.literal("B"), null);
        return new ChargeSkip(target, code, number);
    }

    private static Result result(Code code, StartRefusal.Op op, int mask) {
        return StartRefusal.result(skip(code, null), TargetKind.CROSSHAIR, Component.literal("B"), op, mask);
    }

    private static StartRefusal.Op op(String path, CorpseCaps.Entry corpse) {
        return new StartRefusal.Op(3, path, Group.VITAL, corpse);
    }

    private static String key(Component line) {
        return line != null && line.getContents() instanceof TranslatableContents t ? t.getKey() : null;
    }

    private static Component argument(Component line) {
        return line != null && line.getContents() instanceof TranslatableContents t && t.getArgs().length > 0
                && t.getArgs()[0] instanceof Component c ? c : null;
    }

    @GameTest(template = "empty", batch = "twoh_start_refusal")
    public static void anEraseOfAnotherPlayerWithNinePartsSaysItNeedsAllTen(GameTestHelper helper) {
        Result refused = result(Code.CORPSE_ALL_NINE_REQUIRED, op("erase", CorpseCaps.Entry.NONE), NINE_PARTS);
        helper.assertTrue(refused.code() == ResultCode.REFUSED && refused.reason() == StateCode.CORPSE_THRESHOLD,
                "US-D27: the refusal is not a corpse refusal: " + refused);
        helper.assertTrue(CorpseCaps.Need.ALL.equals(refused.need()), "US-D27: the refusal does not name all ten parts: "
                + refused.need());
        Component line = OwFeedback.line(List.of(refused));
        helper.assertTrue(REFUSED.equals(key(line)) && NEEDS_ALL.equals(key(argument(line))),
                "US-D27: the action bar line is not 'refused: needs all ten parts': " + line);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_start_refusal")
    public static void aThresholdOfAnotherShapeIsNamedFromTheOperationsOwn(GameTestHelper helper) {
        var boss = new CorpseCaps.Entry(List.of(), null, Map.of("boss", THREE_WITH_SPINE, "player", CorpseCaps.Need.ALL));
        helper.assertTrue(THREE_WITH_SPINE.equals(StartRefusal.need(Code.CORPSE_SPINE_AND_THREE_REQUIRED, boss, 0)),
                "US-D27: the erase of a boss does not name three parts with the spine");
        helper.assertTrue(CorpseCaps.Need.ALL.equals(StartRefusal.need(Code.CORPSE_ALL_NINE_REQUIRED, boss, 0)),
                "US-D27: the code for all ten did not name all ten");
        helper.assertTrue(CorpseCaps.Need.ALL.equals(StartRefusal.need(Code.CORPSE_ALL_NINE_REQUIRED,
                CorpseCaps.Entry.NONE, 0)), "US-D27: all ten is named only when the operation has such a threshold");
        var sixParts = new CorpseCaps.Entry(List.of(), SIX);
        helper.assertTrue(SIX.equals(StartRefusal.need(Code.CORPSE_SPINE_AND_THREE_REQUIRED, sixParts, SPINE_ONLY)),
                "US-D27: a gate of six parts was not named by its own number");
        var eye = new CorpseCaps.Entry(List.of(), CorpseCaps.Need.part(CorpsePart.RIGHT_EYE));
        helper.assertTrue(CorpseCaps.Need.part(CorpsePart.RIGHT_EYE).equals(StartRefusal.need(Code.CORPSE_PART_REQUIRED,
                eye, 0)), "US-D27: a gate of one part was not named");
        helper.assertTrue(StartRefusal.need(Code.CORPSE_PART_REQUIRED, eye, CorpsePart.RIGHT_EYE.bit()) == null,
                "US-D27: a threshold he meets was named as what he lacks");
        var two = new CorpseCaps.Entry(List.of(), THREE_WITH_SPINE, Map.of("x", SIX));
        helper.assertTrue(StartRefusal.need(Code.CORPSE_SPINE_AND_THREE_REQUIRED, two, 0) == null,
                "US-D27: two thresholds of one kind were not left to the plain words");
        helper.assertTrue(StartRefusal.need(Code.CORPSE_SPINE_AND_THREE_REQUIRED, CorpseCaps.Entry.NONE, 0) == null,
                "US-D27: a threshold the operation does not have was named");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_start_refusal")
    public static void everyOtherRefusalSaysItsOwnReason(GameTestHelper helper) {
        StartRefusal.Op erase = op("erase", CorpseCaps.Entry.NONE);
        Result wrong = result(Code.WRONG_TARGET, erase, 0);
        Component wrongLine = OwFeedback.line(List.of(wrong));
        helper.assertTrue(wrong.code() == ResultCode.REFUSED && wrong.reason() == StateCode.WRONG_TARGET
                        && "overwrite.rotp_twoh.state.wrong_target".equals(key(argument(wrongLine))),
                "US-D27: a wrong target did not say so: " + wrongLine);
        Result lost = result(Code.TARGET_LOST, erase, 0);
        helper.assertTrue(lost.code() == ResultCode.TARGET_LOST && "overwrite.rotp_twoh.result.target_lost".equals(
                key(OwFeedback.line(List.of(lost)))), "US-D27: a lost target did not say so: " + lost);
        Result special = result(Code.SPECIAL, erase, 0);
        helper.assertTrue(special.reason() == StateCode.STAND_PROOF,
                "US-D27: an erase of something no Stand can touch was not told so: " + special.reason());
        Result far = StartRefusal.result(skip(Code.OUT_OF_REACH, 3.5), TargetKind.CROSSHAIR, Component.literal("B"),
                erase, 0);
        helper.assertTrue(far.code() == ResultCode.OUT_OF_REACH && far.number() == 3.5,
                "US-D27: a target out of reach lost its distance: " + far);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_start_refusal")
    public static void onlyAStartWithRefusalsAndNoEntryIsARefusal(GameTestHelper helper) {
        ChargeSkip skipped = skip(Code.CORPSE_ALL_NINE_REQUIRED, null);
        helper.assertTrue(StartRefusal.refusedAll(List.of(), List.of(skipped)),
                "US-D27: a START with refusals and no entry was shown as a charge");
        helper.assertTrue(!StartRefusal.refusedAll(List.of(1), List.of(skipped)),
                "US-D27: a charge with an entry and a refusal was not shown as a charge");
        helper.assertTrue(!StartRefusal.refusedAll(List.of(), List.of()), "US-D27: a START with nothing was a refusal");
        helper.assertTrue(StartRefusal.toldByServer(Code.OUT_OF_REACH, false),
                "US-D27: a quick charge out of reach is said by the server and was said twice");
        helper.assertTrue(!StartRefusal.toldByServer(Code.OUT_OF_REACH, true),
                "US-D27: a waiting assignment out of reach is not said by the server");
        helper.assertTrue(!StartRefusal.toldByServer(Code.CORPSE_ALL_NINE_REQUIRED, false),
                "US-D27: the corpse refusal is not said by the server");
        helper.succeed();
    }
}
