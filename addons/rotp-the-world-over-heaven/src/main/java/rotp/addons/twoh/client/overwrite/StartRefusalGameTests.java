package rotp.addons.twoh.client.overwrite;

import java.util.List;
import java.util.Map;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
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
import rotp.addons.twoh.overwrite.OverwriteAvailability;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Target;

/**
 * US-D27 (R773f2: nine parts of the Saint's Corpse and an erase of another player; the server refused it, the client
 * made an empty priced charge of the refusal and the action bar said only "0 · short 0"): a START that carries refusals
 * and no entry says why, in the line a charge's end gives, and a corpse refusal names what it takes.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StartRefusalGameTests {
    private static final String NEEDS_ALL = "message.rotp_twoh.corpse.needs_all";
    private static final int ONE_SHORT = CorpsePart.ALL & ~CorpsePart.LEFT_EYE.bit();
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

    @GameTest(template = "empty", batch = "twoh_start_refusal")
    public static void onlyLivingEraseShowsTheAscensionLockBeforeAQuote(GameTestHelper helper) {
        var erase = OverwriteDefinitions.current().operation(TheWorldOverHeavenAddon.id("erase"));
        var rules = OverwriteAvailability.Rules.DEFAULT;
        var facts = new OverwriteWire.TargetFacts(new OverwriteAvailability.Facts(Target.SELF));
        var snapshot = new OverwriteWire.LivingSnapshot(Component.literal("Writer"),
                ResourceLocation.withDefaultNamespace("player"), 20, 20, 0, 0, 0, List.of(), null, null, List.of(), 0);
        try {
            OwRows.self(new OverwriteWire.SelfRow(facts, snapshot, null, false));
            for (var type : List.of(Target.BLOCK, Target.ITEM_ENTITY, Target.PROJECTILE, Target.OBJECT)) {
                OwRows.put(TargetKind.CROSSHAIR, -1, new OverwriteAvailability.Facts(type));
                helper.assertValueEqual(OwRows.check(erase, rules, TargetKind.CROSSHAIR, -1, 0, 0), Code.OK,
                        "Ascension blocked erasing " + type);
            }
            for (var type : List.of(Target.MOB, Target.PLAYER)) {
                OwRows.put(TargetKind.MARK, 1, new OverwriteAvailability.Facts(type));
                OwRows.self(new OverwriteWire.SelfRow(facts, snapshot, null, false));
                helper.assertValueEqual(OwRows.check(erase, rules, TargetKind.MARK, 1, 0, 0), Code.ASCENSION_REQUIRED,
                        "The page must show the lock before any quote arrives");
                OwRows.self(new OverwriteWire.SelfRow(facts, snapshot, null, true));
                helper.assertValueEqual(OwRows.check(erase, rules, TargetKind.MARK, 1, 0, 0), Code.OK,
                        "The page kept the lock after Ascension");
            }
            var refused = result(Code.ASCENSION_REQUIRED, op("erase", CorpseCaps.Entry.NONE), 0);
            helper.assertTrue(refused.reason() == StateCode.ASCENSION_REQUIRED && "overwrite.rotp_twoh.state.ascension_required"
                    .equals(key(OwFeedback.line(List.of(refused)))), "The refusal lost the Ascension requirement");
        } finally {
            OwRows.clear();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_start_refusal")
    public static void anEraseOfAnotherPlayerWithAPartMissingSaysItNeedsAll(GameTestHelper helper) {
        Result refused = result(Code.CORPSE_ALL_NINE_REQUIRED, op("erase", CorpseCaps.Entry.NONE), ONE_SHORT);
        helper.assertTrue(refused.code() == ResultCode.REFUSED && refused.reason() == StateCode.CORPSE_THRESHOLD,
                "US-D27: the refusal is not a corpse refusal: " + refused);
        helper.assertTrue(CorpseCaps.Need.ALL.equals(refused.need()), "US-D27: the refusal does not name every part: "
                + refused.need());
        Component line = OwFeedback.line(List.of(refused));
        helper.assertTrue(NEEDS_ALL.equals(key(line)), "US-D27: the action bar line is not 'needs all eleven parts': " + line);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_start_refusal")
    public static void reviveRefusalNamesTheMissingPart(GameTestHelper helper) {
        var revive = op("revive", CorpseCaps.Entry.NONE);
        var ordinary = result(Code.CORPSE_PART_REQUIRED, revive, 0);
        var heart = Component.translatable("message.rotp_twoh.corpse.needs_parts",
                Component.translatable("gui.rotp_twoh.corpse.part.heart"));
        helper.assertTrue(ordinary.reason() != null && heart.equals(ordinary.reason().label())
                        && heart.equals(OwFeedback.line(List.of(ordinary))),
                "Revive must name the heart on both the fallen row and the action bar");
        var boss = result(Code.CORPSE_ALL_NINE_REQUIRED, revive, ONE_SHORT);
        helper.assertTrue(boss.reason() != null && NEEDS_ALL.equals(key(boss.reason().label()))
                        && NEEDS_ALL.equals(key(OwFeedback.line(List.of(boss)))),
                "A player or boss needs the full corpse, not just the heart");
        var unrelated = result(Code.CORPSE_PART_REQUIRED, op("erase", CorpseCaps.Entry.NONE), 0);
        helper.assertTrue(unrelated.reason() == StateCode.CORPSE_THRESHOLD && unrelated.need() == null,
                "A missing part on another operation must not be guessed from Revive");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_start_refusal")
    public static void aThresholdOfAnotherShapeIsNamedFromTheOperationsOwn(GameTestHelper helper) {
        var boss = new CorpseCaps.Entry(List.of(), null, Map.of("boss", THREE_WITH_SPINE, "player", CorpseCaps.Need.ALL));
        helper.assertTrue(THREE_WITH_SPINE.equals(StartRefusal.need(Code.CORPSE_SPINE_AND_THREE_REQUIRED, boss, 0)),
                "US-D27: the erase of a boss does not name three parts with the spine");
        helper.assertTrue(CorpseCaps.Need.ALL.equals(StartRefusal.need(Code.CORPSE_ALL_NINE_REQUIRED, boss, 0)),
                "US-D27: the code for every part did not name them all");
        helper.assertTrue(CorpseCaps.Need.ALL.equals(StartRefusal.need(Code.CORPSE_ALL_NINE_REQUIRED,
                CorpseCaps.Entry.NONE, 0)), "US-D27: every part is named only when the operation has such a threshold");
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
                        && "overwrite.rotp_twoh.state.wrong_target".equals(key(wrongLine)),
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
