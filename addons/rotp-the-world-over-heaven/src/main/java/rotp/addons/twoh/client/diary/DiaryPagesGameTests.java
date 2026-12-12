package rotp.addons.twoh.client.diary;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.diary.DiaryNotes.Stage;
import rotp.addons.twoh.client.diary.DiaryProse.Phrase;
import rotp.addons.twoh.client.diary.DiaryProse.Reading;
import rotp.addons.twoh.client.diary.ProseLayout.Run;

/** The diary's phrase pages and its sixth page (P-15), read in the Chinese text the owner reads. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DiaryPagesGameTests {
    private static final String HOW = "gui.rotp_twoh.diary.v4.how.jojo_ripples.jojo.stand_kill_stand";

    private DiaryPagesGameTests() {}

    @GameTest(template = "empty", batch = "twoh_diary_pages")
    public static void theServersHintWinsOverTheDiarysOldLine(GameTestHelper helper) {
        helper.assertValueEqual(DiaryProse.how("Kill a vampire", "Kill Coco Jumbo"), "Kill a vampire",
                "the server's hint");
        helper.assertValueEqual(DiaryProse.how(null, "Kill Coco Jumbo"), "Kill Coco Jumbo", "the diary's line");
        helper.assertTrue(DiaryProse.how(" ", null) == null, "nothing to say");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_diary_pages")
    public static void phrasesCarryTheirHintsAcrossTwoPages(GameTestHelper helper) {
        DiaryProse.Lang lang = lang();
        List<Phrase> phrases = new ArrayList<>();
        for (int n = 1; n <= DiaryNotes.PHRASES; n++) {
            // the longest hint the diary has under every phrase not yet done: the worst page there is
            phrases.add(new Phrase(n, lang.t("gui.rotp_twoh.diary.phrase." + n), "", n == 1, lang.t(HOW)));
        }
        Reading r = reading(DiaryPath.OVER_HEAVEN, phrases, true);
        List<String> three = texts(DiaryProse.page(3, r, lang));
        List<String> four = texts(DiaryProse.page(4, r, lang));
        String first = lang.t("gui.rotp_twoh.diary.v4.phrases.line", 1, phrases.get(0).words())
                + lang.t("gui.rotp_twoh.diary.v4.phrases.done");
        helper.assertTrue(three.size() > 1 && three.get(1).equals(DiaryProse.tidy(first)),
                "A done phrase reads number, words and its mark: " + three);
        int second = three.indexOf(DiaryProse.tidy(lang.t("gui.rotp_twoh.diary.v4.phrases.line", 2,
                phrases.get(1).words())));
        helper.assertTrue(second > 0 && three.get(second + 1).equals(DiaryProse.tidy(lang.t(HOW))),
                "An unfinished phrase's hint stands right under it: " + three);
        helper.assertTrue(three.size() == 1 + 1 + 2 * 6 && four.size() == 2 * 7,
                "Phrases 1 to 7 on page 3 after the lead, 8 to 14 on page 4: " + three.size() + ", " + four.size());
        Tally tally = Tally.of("zh_cn");
        for (int page = 3; page <= 4; page++) {
            ProseLayout.Laid laid = ProseLayout.layout(DiaryProse.page(page, r, lang),
                    DiaryPagesGameTests::width, tally, 7L * page + 4);
            helper.assertTrue(laid.fits(), "Page " + page + " must hold its phrases and hints: " + laid.bottom());
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_diary_pages")
    public static void noRecordRulesOrInstallNotes(GameTestHelper helper) {
        DiaryProse.Lang lang = lang();
        Reading oh = reading(DiaryPath.OVER_HEAVEN, List.of(), true);
        List<String> six = texts(DiaryProse.page(6, oh, lang));
        helper.assertTrue(six.size() == 1, "Page 6 holds the owner alone: " + six);
        Reading ws = reading(DiaryPath.WHITESNAKE, List.of(), false);
        helper.assertTrue(DiaryProse.page(1, ws, lang).isEmpty() && DiaryProse.page(2, ws, lang).isEmpty(),
                "Without Way to Heaven nothing is said of it");
        helper.succeed();
    }

    /** The game font's advance: 9 for a Chinese character, 6 for the rest, a little wide on purpose. */
    private static int width(String text) {
        int w = 0;
        for (int i = 0; i < text.length(); i++) {
            w += text.charAt(i) >= 0x2E80 ? 9 : 6;
        }
        return w;
    }

    private static List<String> texts(List<List<Run>> page) {
        List<String> out = new ArrayList<>();
        for (List<Run> para : page) {
            StringBuilder b = new StringBuilder();
            para.forEach(run -> b.append(run.text()));
            out.add(b.toString());
        }
        return out;
    }

    private static Reading reading(DiaryPath path, List<Phrase> phrases, boolean wayToHeaven) {
        return new Reading(path, false, true, null, 32, 0, 30, false, phrases, false, false, 0, 0, null, false, -1,
                false, false, 0, false, false, false, List.of(), -1, "Dio", wayToHeaven,
                path == DiaryPath.WHITESNAKE ? Stage.WHITESNAKE : Stage.UNKNOWN, false, 0, 4, 64, 320,
                List.of("Whitesnake", "C-Moon", "Made in Heaven"), "phrases", "singularity", new boolean[11]);
    }

    private static DiaryProse.Lang lang() {
        Map<String, String> map = new HashMap<>();
        try (InputStream in = DiaryPagesGameTests.class.getResourceAsStream(
                "/assets/rotp_twoh/lang/zh_cn.json")) {
            if (in == null) {
                throw new GameTestAssertException("zh_cn.json is not on the class path");
            }
            for (Map.Entry<String, JsonElement> e : JsonParser.parseReader(new InputStreamReader(in,
                    StandardCharsets.UTF_8)).getAsJsonObject().entrySet()) {
                map.put(e.getKey(), e.getValue().getAsString());
            }
        }
        catch (java.io.IOException e) {
            throw new GameTestAssertException("zh_cn.json: " + e);
        }
        return new DiaryProse.Lang() {
            @Override
            public String t(String key, Object... args) {
                return String.format(Locale.ROOT, map.getOrDefault(key, key), args);
            }

            @Override
            public boolean has(String key) {
                return map.containsKey(key);
            }
        };
    }
}
