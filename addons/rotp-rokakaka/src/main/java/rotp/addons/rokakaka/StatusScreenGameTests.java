package rotp.addons.rokakaka;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.client.ui.hamonkit.HamonLayout.Box;

/**
 * The status overview in the Hamon window (R775, owner 2026-12-13): on the owner's 768x480 and 640x400 it is 330 x 290
 * and holds every zone with its stage word, and the rock disease, brain stone and fusion lines, in all three languages
 * above its bottom margin; on a 427x240 GUI the Chinese texts still fit the inside. Text widths as the core contract
 * counts them, 6 per ASCII glyph and 9 per CJK glyph, which is wider than the forced Unicode font draws.
 */
@GameTestHolder(RokakakaAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StatusScreenGameTests {
    private StatusScreenGameTests() {}

    private static final int[][] OWNER_SIZES = {{768, 480}, {640, 400}};
    private static final int[] SMALL = {427, 240};

    private static int width(String text) {
        return text.codePoints().map(c -> c < 0x2E80 ? 6 : 9).sum();
    }

    /** Greedy wrapping at spaces, and between any two CJK glyphs, as CjkText breaks a line. */
    private static int lines(String text, int room) {
        List<String> tokens = new ArrayList<>();
        StringBuilder word = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == ' ' || c >= 0x2E80) {
                if (!word.isEmpty()) tokens.add(word.toString());
                word.setLength(0);
                tokens.add(String.valueOf(c));
            }
            else {
                word.append(c);
            }
        }
        if (!word.isEmpty()) tokens.add(word.toString());
        int count = 1;
        int used = 0;
        for (String token : tokens) {
            int w = width(token);
            if (used + w > room && used > 0 && !token.equals(" ")) {
                count++;
                used = 0;
            }
            if (used > 0 || !token.equals(" ")) used += w;
        }
        return count;
    }

    private static JsonObject lang(String locale) throws IOException {
        try (var in = StatusScreenGameTests.class.getResourceAsStream("/assets/rotp_rokakaka/lang/" + locale + ".json")) {
            if (in == null) throw new IOException("no " + locale + " lang");
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    private static String text(JsonObject lang, String key, String... values) {
        String text = lang.get(key).getAsString();
        for (int i = 0; i < values.length; i++) {
            text = text.replace("%" + (i + 1) + "$s", values[i]);
        }
        for (String value : values) text = text.replaceFirst("%s", value);
        return text;
    }

    @GameTest(template = "empty")
    public static void statusFitsTheWindow(GameTestHelper test) {
        try {
            for (String locale : List.of("en_us", "zh_cn", "zh_tw")) {
                JsonObject lang = lang(locale);
                for (int[] size : OWNER_SIZES) check(test, lang, locale, size, true);
                if (!locale.equals("en_us")) check(test, lang, locale, SMALL, false);
            }
        }
        catch (IOException e) {
            test.fail(e.getMessage());
        }
        var layout = StatusLayout.forScreen(SMALL[0], SMALL[1]);
        test.assertTrue(layout.brainY() == layout.linesY() + StatusLayout.ICON_LINE
                && layout.fusionY(false) == layout.brainY() && layout.fusionY(true) == layout.brainY() + StatusLayout.ICON_LINE,
                "The fusion line does not follow the rock disease line, or the brain stone line when there is one");
        test.succeed();
    }

    private static void check(GameTestHelper test, JsonObject lang, String locale, int[] size, boolean owner) {
        var layout = StatusLayout.forScreen(size[0], size[1]);
        Box window = layout.window();
        Box inside = layout.inside();
        String at = locale + " at " + size[0] + "x" + size[1];
        test.assertTrue(!owner || window.width() == 330 && window.height() == 290, "The window is not 330 x 290 at " + at);
        test.assertTrue(layout.figureX() >= inside.x() && layout.figureX() + StatusLayout.FIGURE_WIDTH < layout.gridLeft()
                && layout.figureY() >= inside.y() && layout.figureY() + StatusLayout.FIGURE_HEIGHT <= layout.linesY(),
                "The figure leaves the inside or runs into the zones at " + at);
        test.assertTrue(layout.cellX(0) == layout.gridLeft()
                && layout.cellX(1) >= layout.cellX(0) + layout.cellWidth() + StatusLayout.GAP
                && layout.cellX(1) + layout.cellWidth() <= layout.right() && layout.right() <= inside.right()
                && layout.cellY(StatusLayout.ZONES - 1) + StatusLayout.SLOT <= layout.linesY(),
                "The zones overlap or leave the inside at " + at);
        test.assertTrue(layout.textRoom(true) + StatusLayout.ICON + 2 == layout.textRoom(false),
                "The temporary limb's icon has no room of its own at " + at);
        for (int zone = 0; zone < StatusLayout.ZONES; zone++) {
            for (int stage = 0; stage <= 2; stage++) {
                String words = text(lang, "screen.rotp_rokakaka." + Presentation.ZONES[zone],
                        text(lang, "screen.rotp_rokakaka.stage." + stage));
                test.assertTrue(lines(words, layout.textRoom(zone < 4)) <= 2, "Zone " + Presentation.ZONES[zone]
                        + " at stage " + stage + " needs more than two lines beside its slot at " + at);
            }
        }
        for (String line : List.of(text(lang, "screen.rotp_rokakaka.disease", "4"),
                text(lang, "screen.rotp_rokakaka.disease.none"), text(lang, "screen.rotp_rokakaka.brain", "5"),
                text(lang, "screen.rotp_rokakaka.fused"), text(lang, "screen.rotp_rokakaka.partner", "W".repeat(16)))) {
            test.assertTrue(width(line) <= layout.lineRoom(), "An icon line is cut at " + at + ": " + line);
        }
        // all three icon lines: rock disease, brain stone, fusion
        int end = layout.fusionY(true) + StatusLayout.ICON_LINE;
        test.assertTrue(end <= (owner ? layout.bottom() : inside.bottom()),
                "The icon lines run past the window's bottom at " + at + ": " + end);
    }
}
