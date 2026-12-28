package rotp.addons.twoh.client.overwrite;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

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
import rotp.addons.twoh.client.overwrite.OwModel.Result;
import rotp.addons.twoh.net.OverwriteWire;
import rotp.addons.twoh.net.OverwriteWire.ChargeSkip;
import rotp.addons.twoh.overwrite.OverwriteAvailability;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.overwrite.individualtime.IndividualTimePolicy;

/**
 * UF4-DS-D02 (R773f4, the real client): the page told a refused individual time with the words of another thing. A
 * Stand or a stack no Stand may touch read as "special or unique, cannot be created" (the creation's refusal), and the
 * rate the target already had read as "already in this world". Each reads as what it is now, on the page and in the
 * line a charge's start or end gives; the creation's words stay for the operations that create. The same rate has words
 * of its own in each language, and a row of another player is not locked for an individual time by the facts' reading of
 * a harm alone: whether it lowers the clock the target has now is the server's to say.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class IndividualTimeReasonGameTests {
    private static final String TIME = "individual_time";
    private static final String ALREADY_EXISTS = "overwrite.rotp_twoh.result.already_exists";
    private static final String SAME_RATE = "overwrite.rotp_twoh.state.same_rate";
    private static final String STAND_PROOF = "overwrite.rotp_twoh.state.stand_proof";
    private static final List<String> LANGS = List.of("en_us", "zh_cn", "zh_tw");
    private static final Map<String, String> SAME_RATE_WORDS = Map.of("en_us", "Already at this speed",
            "zh_cn", "已经是这个速度", "zh_tw", "已經是這個速度");

    private IndividualTimeReasonGameTests() {}

    private static String key(Component line) {
        return line != null && line.getContents() instanceof TranslatableContents t ? t.getKey() : null;
    }

    private static ChargeSkip skip(Code code) {
        var target = new OverwriteWire.TargetDescriptor(new OverwriteWire.TargetRef(OverwriteWire.TargetKind.CROSSHAIR, -1),
                7, Component.literal("B"), null);
        return new ChargeSkip(target, code, null);
    }

    private static Result result(Code code, String path, TargetKind kind) {
        return StartRefusal.result(skip(code), kind, Component.literal("B"),
                new StartRefusal.Op(3, path, Group.TIME, CorpseCaps.Entry.NONE), 0);
    }

    @GameTest(template = "empty", batch = "twohIndividualTimeReason")
    public static void aProtectedThingIsToldAsSomethingNoStandCanTouch(GameTestHelper helper) {
        for (TargetKind kind : new TargetKind[] {TargetKind.SELF, TargetKind.CROSSHAIR, TargetKind.MARK}) {
            helper.assertValueEqual(OwCodes.inContext(StateCode.SPECIAL, kind, TIME), StateCode.STAND_PROOF,
                    "D02 a refused individual time on " + kind + " did not read as stand_proof");
        }
        helper.assertValueEqual(OwCodes.special(TargetKind.CROSSHAIR, TIME), StateCode.STAND_PROOF,
                "D02 the special reading of an individual time is not stand_proof");
        helper.assertValueEqual(OwCodes.inContext(StateCode.SPECIAL, TargetKind.CROSSHAIR, "form"), StateCode.SPECIAL,
                "D02 a form's result lost the creation's words");
        helper.assertValueEqual(OwCodes.inContext(StateCode.SPECIAL, TargetKind.CROSSHAIR, null), StateCode.SPECIAL,
                "D02 a refusal of no known operation lost the creation's words");
        helper.assertValueEqual(OwCodes.inContext(StateCode.SPECIAL, TargetKind.CROSSHAIR, "erase"), StateCode.STAND_PROOF,
                "D02 an erase lost its stand_proof reading");
        helper.assertValueEqual(OwCodes.inContext(StateCode.SPECIAL, TargetKind.HELD, "form"), StateCode.STAND_PROOF,
                "D02 a held stack lost its stand_proof reading");
        helper.assertValueEqual(key(StateCode.STAND_PROOF.label()), STAND_PROOF, "D02 stand_proof names another line");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohIndividualTimeReason")
    public static void theRateTheTargetAlreadyHasIsToldAsTheSameRate(GameTestHelper helper) {
        for (TargetKind kind : new TargetKind[] {TargetKind.SELF, TargetKind.CROSSHAIR, TargetKind.MARK}) {
            helper.assertValueEqual(OwCodes.inContext(StateCode.ALREADY_EXISTS, kind, TIME), StateCode.SAME_RATE,
                    "D02 an individual time at the rate already held on " + kind + " did not read as the same rate");
        }
        helper.assertValueEqual(key(StateCode.SAME_RATE.label()), SAME_RATE, "D02 the same rate names another line");
        helper.assertTrue(!SAME_RATE.equals(key(StateCode.ALREADY_EXISTS.label())),
                "D02 the same rate has the line of a creation that exists");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohIndividualTimeReason")
    public static void everythingElseKeepsItsOwnReading(GameTestHelper helper) {
        for (String path : new String[] {"revive", null}) {
            helper.assertValueEqual(OwCodes.inContext(StateCode.ALREADY_EXISTS, TargetKind.DEAD, path),
                    StateCode.ALREADY_EXISTS, "The 'already in this world' of " + path + " was read as another reason");
            helper.assertTrue(!OwCodes.alreadySo(ResultCode.ALREADY_EXISTS, path),
                    "The result of " + path + " was read as a refusal");
        }
        for (var said : Map.of("form", StateCode.ALREADY_SO, "harm", StateCode.ALREADY_SO, "flight", StateCode.ALREADY_SO,
                "restore_truth", StateCode.NOTHING_TO_RESTORE).entrySet()) {
            helper.assertValueEqual(OwCodes.inContext(StateCode.ALREADY_EXISTS, TargetKind.SELF, said.getKey()),
                    said.getValue(), "The reason of a " + said.getKey() + " that would change nothing");
            helper.assertTrue(OwCodes.alreadySo(ResultCode.ALREADY_EXISTS, said.getKey()),
                    "A " + said.getKey() + " that would change nothing was not read as a refusal");
        }
        helper.assertValueEqual(OwCodes.inContext(StateCode.POSITION_UNSAFE, TargetKind.CROSSHAIR, "form"), StateCode.NO_ROOM,
                "The reason of a form that cannot stand there");
        helper.assertValueEqual(OwCodes.inContext(StateCode.POSITION_UNSAFE, TargetKind.CROSSHAIR, "restore_truth"),
                StateCode.NO_ROOM, "The reason of a thing that finds no place in the chest it goes back to");
        helper.assertValueEqual(OwCodes.inContext(StateCode.NO_ROOM, TargetKind.CELL, "cell_take"), StateCode.BAG_FULL,
                "The reason of a thing that finds no place in his bag");
        helper.assertValueEqual(OwCodes.inContext(StateCode.POSITION_UNSAFE, TargetKind.SELF, "pos_banish"),
                StateCode.POSITION_UNSAFE, "The reason of a destination nobody can stand on");
        helper.assertValueEqual(OwCodes.inContext(StateCode.CORPSE_THRESHOLD, TargetKind.MARK, "corpse_passive_suppression"),
                StateCode.FEWER_PARTS, "The reason where the other holds as many parts as he does");
        helper.assertValueEqual(OwCodes.inContext(StateCode.CORPSE_THRESHOLD, TargetKind.MARK, "erase"),
                StateCode.CORPSE_THRESHOLD, "The reason of a part that is missing");
        for (StateCode state : StateCode.values()) {
            if (state == StateCode.SPECIAL || state == StateCode.ALREADY_EXISTS) {
                continue;
            }
            helper.assertValueEqual(OwCodes.inContext(state, TargetKind.SELF, TIME), state,
                    "D02 an individual time's " + state + " was read as another reason");
        }
        for (ResultCode code : ResultCode.values()) {
            helper.assertTrue(OwCodes.alreadySo(code, TIME) == (code == ResultCode.ALREADY_EXISTS),
                    "D02 an individual time's " + code + " was read as a rate");
        }
        helper.assertTrue(!OwCodes.alreadySo(null, TIME), "D02 no result was read as a rate");
        helper.assertValueEqual(OwCodes.state(Code.PART_OF_WHOLE.name()), StateCode.PART_OF_WHOLE,
                "the page's reading of the refusal of one cell of a larger store");
        helper.assertValueEqual(OwCodes.state("ALREADY_EXISTS"), StateCode.ALREADY_EXISTS,
                "D02 the server's name no longer reads as ALREADY_EXISTS");
        helper.assertValueEqual(OwCodes.state("SPECIAL"), StateCode.SPECIAL,
                "D02 the server's name no longer reads as SPECIAL");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohIndividualTimeReason")
    public static void aStartThatCannotBeginSaysTheSameReasons(GameTestHelper helper) {
        Result same = result(Code.ALREADY_EXISTS, TIME, TargetKind.CROSSHAIR);
        helper.assertTrue(same.code() == ResultCode.REFUSED && same.reason() == StateCode.SAME_RATE,
                "D02 a start at the rate the target has was not a refusal for its rate: " + same);
        Component sameLine = OwFeedback.line(List.of(same));
        helper.assertTrue(SAME_RATE.equals(key(sameLine)), "D02 the action bar line is not 'the same rate': " + sameLine);
        Result special = result(Code.SPECIAL, TIME, TargetKind.CROSSHAIR);
        Component specialLine = OwFeedback.line(List.of(special));
        helper.assertTrue(special.code() == ResultCode.REFUSED && special.reason() == StateCode.STAND_PROOF
                        && STAND_PROOF.equals(key(specialLine)),
                "D02 a start on something no Stand can touch did not say so: " + specialLine);
        Result created = result(Code.ALREADY_EXISTS, "revive", TargetKind.DEAD);
        Component createdLine = OwFeedback.line(List.of(created));
        helper.assertTrue(created.code() == ResultCode.ALREADY_EXISTS && created.reason() == null
                        && ALREADY_EXISTS.equals(key(createdLine)),
                "D02 a creation that exists lost its own result: " + created);
        Result noOp = StartRefusal.result(skip(Code.ALREADY_EXISTS), TargetKind.CROSSHAIR, Component.literal("B"),
                StartRefusal.Op.NONE, 0);
        helper.assertTrue(noOp.code() == ResultCode.ALREADY_EXISTS,
                "D02 a refusal of no known operation was read as a rate: " + noOp);
        Result permission = result(Code.NO_PERMISSION, TIME, TargetKind.CROSSHAIR);
        helper.assertTrue(permission.code() == ResultCode.REFUSED && permission.reason() == StateCode.NO_PERMISSION,
                "D02 a refusal of another reason was read as a rate: " + permission);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohIndividualTimeReason")
    public static void theSameRateHasItsWordsInEveryLanguage(GameTestHelper helper) {
        for (String lang : LANGS) {
            Map<String, String> names = names(lang);
            helper.assertValueEqual(names.get(SAME_RATE), SAME_RATE_WORDS.get(lang), "the words of the same rate in " + lang);
            for (StateCode state : StateCode.values()) {
                String key = key(state.label());
                String text = names.get(key);
                helper.assertTrue(text != null && !text.isBlank() && !text.equals(key),
                        "D02 " + lang + " has no words for the refusal " + state + " (" + key + "): " + text);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohIndividualTimeReason")
    public static void aPlayerRowIsNotLockedForAnIndividualTimeByTheFactsReadingOfAHarmAlone(GameTestHelper helper) {
        var catalogue = OverwriteDefinitions.current();
        var time = catalogue.operation(IndividualTimePolicy.ID);
        var harm = catalogue.operation(TheWorldOverHeavenAddon.id("harm"));
        helper.assertTrue(time != null && harm != null, "D02 the catalogue holds no individual time or no harm");
        var facts = new OverwriteAvailability.Facts(OverwriteOperationDefinition.Target.PLAYER, false, false, false, Code.OK);
        var rules = OverwriteAvailability.Rules.DEFAULT;
        OwRows.put(TargetKind.CROSSHAIR, 41, facts);
        try {
            for (double rate : new double[] {0.5, 1, 2}) {
                helper.assertValueEqual(OwRows.check(time, rules, TargetKind.CROSSHAIR, 41, rate, -1), Code.OK,
                        "the page's reading of x" + rate + " on a player row where players cannot be harmed");
            }
            helper.assertValueEqual(OwRows.check(harm, rules, TargetKind.CROSSHAIR, 41, harm.defaultMagnitude(), -1), Code.PVP_OFF,
                    "the page's reading of a harm on a player row where players cannot be harmed");
        }
        finally {
            OwRows.remove(TargetKind.CROSSHAIR, 41);
        }
        helper.succeed();
    }

    private static Map<String, String> names(String lang) {
        String path = "/assets/rotp_twoh/lang/" + lang + ".json";
        try (InputStream in = TheWorldOverHeavenAddon.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("No language file " + path);
            }
            JsonObject json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            Map<String, String> names = new HashMap<>();
            json.entrySet().forEach(entry -> names.put(entry.getKey(), entry.getValue().getAsString()));
            return names;
        }
        catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
