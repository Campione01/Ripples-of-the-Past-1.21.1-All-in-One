package rotp.addons.twoh.client.overwrite.race;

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
import rotp.addons.twoh.client.overwrite.OwCodes.ResultCode;
import rotp.addons.twoh.client.overwrite.race.RaceModel.Code;
import rotp.addons.twoh.client.overwrite.race.RaceModel.Phase;

/**
 * UF4-DS-D01 (R773f4, the real client): a write the server would not start or finish said nothing once the page was
 * closed, since only the page read the status. The refusal now also goes to the action bar, in the page's own words
 * (RaceText.code, the lock band's), and only when it is a refusal and the page is not there to say it. A charge that
 * was interrupted (the player was hurt) says so the same way, in the words any other charge says it with.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RaceFeedbackGameTests {
    private static final List<String> LANGS = List.of("en_us", "zh_tw", "zh_cn");
    private static final String INTERRUPTED = "overwrite.rotp_twoh.result.interrupted";
    private static final Map<Code, String> KEYS = Map.ofEntries(
            Map.entry(Code.UNAVAILABLE, "overwrite.rotp_twoh.race.code.unavailable"),
            Map.entry(Code.TARGET_LOST, "overwrite.rotp_twoh.state.target_lost"),
            Map.entry(Code.NEEDS_MARK, "overwrite.rotp_twoh.race.code.needs_mark"),
            Map.entry(Code.OUT_OF_REACH, "overwrite.rotp_twoh.state.out_of_reach"),
            Map.entry(Code.WRONG_POWER, "overwrite.rotp_twoh.race.code.wrong_power"),
            Map.entry(Code.CORPSE_LIMIT, "overwrite.rotp_twoh.state.corpse_limit"),
            Map.entry(Code.PVP_OFF, "overwrite.rotp_twoh.state.pvp_off"),
            Map.entry(Code.IMMUNE, "overwrite.rotp_twoh.state.immune"),
            Map.entry(Code.NO_CHANGE, "overwrite.rotp_twoh.race.code.no_change"),
            Map.entry(Code.OWNED_RECORD, "overwrite.rotp_twoh.race.code.owned_record"),
            Map.entry(Code.PROTECTED, "overwrite.rotp_twoh.state.protected"),
            Map.entry(Code.NOT_ENOUGH_SOULS, "overwrite.rotp_twoh.race.code.not_enough_souls"),
            Map.entry(Code.QUOTE_CHANGED, "overwrite.rotp_twoh.race.code.quote_changed"));

    private RaceFeedbackGameTests() {}

    private static String key(Component line) {
        return line != null && line.getContents() instanceof TranslatableContents translatable ? translatable.getKey() : null;
    }

    @GameTest(template = "empty", batch = "twohRaceFeedback")
    public static void aWriteThatEndedRefusedIsToldWithTheReasonOfThePage(GameTestHelper helper) {
        helper.assertTrue(KEYS.size() == Code.values().length - 1, "D01 the table of refusals lacks a code of the server: " + KEYS.keySet());
        for (Code code : Code.values()) {
            if (code == Code.OK) {
                continue;
            }
            Component line = RaceFeedback.line(Phase.END, code, false);
            helper.assertTrue(KEYS.get(code).equals(key(line)), "D01 a write that ended " + code + " was told as " + key(line));
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohRaceFeedback")
    public static void aChargeThatLostItsTargetOrWasInterruptedIsToldAndAnyOtherEndOfItIsNot(GameTestHelper helper) {
        helper.assertTrue(KEYS.get(Code.TARGET_LOST).equals(key(RaceFeedback.line(Phase.CANCELLED, Code.TARGET_LOST, false))),
                "D01 a charge cancelled by the loss of its target was not told");
        helper.assertTrue(RaceFeedback.line(Phase.CANCELLED, Code.OK, false) == null,
                "D01 a charge the player let go of early was told as a refusal");
        helper.assertTrue(RaceFeedback.line(Phase.END, Code.OK, false) == null, "D01 a write that was done was told as a refusal");
        helper.assertTrue(INTERRUPTED.equals(ResultCode.INTERRUPTED.key()),
                "D01 the charge that was interrupted is told in other words than the other charges' interrupted: " + ResultCode.INTERRUPTED.key());
        Component line = RaceFeedback.line(Phase.INTERRUPTED, Code.OK, false);
        helper.assertTrue(INTERRUPTED.equals(key(line)),
                "D01 a charge that was interrupted said nothing once the page was closed, or said it in other words: " + key(line));
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohRaceFeedback")
    public static void aQuoteOrAStepOfTheChargeIsNotARefusalToTell(GameTestHelper helper) {
        for (Phase phase : new Phase[] {Phase.QUOTE, Phase.ARMED, Phase.DISARMED, Phase.START, Phase.UPDATE}) {
            for (Code code : Code.values()) {
                helper.assertTrue(RaceFeedback.line(phase, code, false) == null,
                        "D01 the page's own live " + phase + " with " + code + " was put on the action bar");
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohRaceFeedback")
    public static void theOpenPageSaysItItselfAndTheActionBarStaysEmpty(GameTestHelper helper) {
        for (Phase phase : Phase.values()) {
            for (Code code : Code.values()) {
                helper.assertTrue(RaceFeedback.line(phase, code, true) == null,
                        "D01 " + phase + " with " + code + " was told twice: on the open page and on the action bar");
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohRaceFeedback")
    public static void everyReasonToldHasATextInEveryLanguage(GameTestHelper helper) {
        for (String lang : LANGS) {
            Map<String, String> names = names(lang);
            for (Code code : Code.values()) {
                if (code == Code.OK) {
                    continue;
                }
                String key = key(RaceFeedback.line(Phase.END, code, false));
                String text = key == null ? null : names.get(key);
                helper.assertTrue(text != null && !text.isBlank() && !text.equals(key),
                        "D01 " + lang + " has no text for the refusal " + code + " (" + key + "): " + text);
            }
            String broken = key(RaceFeedback.line(Phase.INTERRUPTED, Code.OK, false));
            String brokenText = broken == null ? null : names.get(broken);
            helper.assertTrue(brokenText != null && !brokenText.isBlank() && !brokenText.equals(broken),
                    "D01 " + lang + " has no text for the charge that was interrupted (" + broken + "): " + brokenText);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohRaceFeedback")
    public static void onlyARefusedEndOrALostTargetIsARefusalThePageKeepsOnShow(GameTestHelper helper) {
        for (Phase phase : Phase.values()) {
            for (Code code : Code.values()) {
                boolean expected = phase == Phase.END && code != Code.OK || phase == Phase.CANCELLED && code == Code.TARGET_LOST;
                helper.assertTrue(RaceFeedback.refusal(phase, code) == expected,
                        "D01 " + phase + " with " + code + " was " + (expected ? "not " : "") + "a refusal the page keeps on show");
                helper.assertTrue(!RaceFeedback.refusal(phase, code) || RaceFeedback.line(phase, code, false) != null,
                        "D01 a refusal (" + phase + " with " + code + ") the page keeps on show was not told on the action bar when it is not there");
            }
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
