package rotp.addons.echoes.gametest;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;
import javax.imageio.ImageIO;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.echoes.RotpEchoes;
import rotp.addons.echoes.client.EchoesWordColors;
import rotp.addons.echoes.init.EchoesStands;
import rotp.addons.echoes.state.EchoesOnomatopoeia;
import rotp.core.client.ui.hamonkit.HamonColors;
import rotp.core.client.ui.hamonkit.HamonGrain;
import rotp.core.client.ui.hamonkit.HamonTheme;

/**
 * R775: ACT2's words on its Hamon window keep their hue. On ACT2's dark inside each word reads at 4.5:1 on every tone
 * of it, or else its kind is drawn with the heavier shadow and the word still reads at 3:1; no word turns another hue,
 * and none fades toward white past a quarter of its colour (or past 0.12 of OKLCH chroma, for the most vivid ones). On a
 * light inside the words darken as the theme's own text does. ACT1's and ACT2's windows are the jade of the owner's
 * approved sheet, each in its own green.
 */
@GameTestHolder("rotp_echoes_pilot")
@PrefixGameTestTemplate(false)
public final class EchoesWordColorGameTests {
    private static final String ACT1 = EchoesStands.ECHOES_ACT1.getId().getPath();
    private static final String ACT2 = EchoesStands.ECHOES_ACT2.getId().getPath();
    /** The approved sheet's swatches of ACT1: frame, inside, accent, text. */
    private static final String SHEET = "E4EDE4 445544 B6FFB6 FFFFFF";
    private static final double MAX_HUE_TURN = Math.toRadians(10);
    private static final double VIVID = 0.12;

    private EchoesWordColorGameTests() {}

    @GameTest(template = "empty", templateNamespace = "rotp_echoes_pilot", timeoutTicks = 20)
    public static void actTwosWordsReadOnItsInsideAndKeepTheirHue(GameTestHelper helper) {
        HamonTheme theme = theme(HamonTheme.spec(skin(ACT2), json("ui_themes/" + ACT2 + ".json")));
        helper.assertTrue(!theme.lightInside, "ACT2's window is no longer dark inside");
        int[] tones = theme.tones();
        EchoesWordColors.Shown shown = EchoesWordColors.shown(theme);
        List<String> wrong = new ArrayList<>();
        for (EchoesOnomatopoeia word : EchoesOnomatopoeia.values()) {
            int color = shown.colors()[word.ordinal()];
            double contrast = HamonColors.worstContrast(color, tones);
            boolean heavy = shown.heavyKinds()[word.type().ordinal()];
            String at = word.id() + String.format(" #%06X->#%06X: ", word.color(), color);
            if (contrast < (heavy ? EchoesWordColors.FLOOR : EchoesWordColors.NEED)) {
                wrong.add(at + String.format("reads at %.2f%s", contrast, heavy ? " with the heavier shadow" : ""));
            }
            double[] was = EchoesWordColors.oklch(word.color());
            double[] now = EchoesWordColors.oklch(color);
            double turn = Math.abs(Math.IEEEremainder(now[2] - was[2], 2 * Math.PI));
            if (was[1] >= 0.03 && turn > MAX_HUE_TURN) {
                wrong.add(at + String.format("turns %.0f degrees", Math.toDegrees(turn)));
            }
            if (now[1] < Math.min(was[1] * EchoesWordColors.KEEP, VIVID) - 0.002) {
                wrong.add(at + String.format("keeps %.3f of its %.3f chroma", now[1], was[1]));
            }
        }
        helper.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "rotp_echoes_pilot", timeoutTicks = 20)
    public static void onALightInsideTheWordsDarkenAsTheThemesOwnText(GameTestHelper helper) {
        JsonObject override = new JsonObject();
        override.addProperty("inside", "#E6DDC8");
        HamonTheme theme = theme(HamonTheme.spec(skin(ACT2), override));
        helper.assertTrue(theme.lightInside, "an inside of #E6DDC8 is not light");
        int[] tones = theme.tones();
        EchoesWordColors.Shown shown = EchoesWordColors.shown(theme);
        List<String> wrong = new ArrayList<>();
        for (EchoesOnomatopoeia word : EchoesOnomatopoeia.values()) {
            int color = shown.colors()[word.ordinal()];
            int themes = theme.readable(word.color(), EchoesWordColors.NEED);
            double contrast = HamonColors.worstContrast(color, tones);
            if (color != themes || contrast < EchoesWordColors.NEED) {
                wrong.add(word.id() + String.format(" #%06X->#%06X, the theme's #%06X, reads at %.2f", word.color(),
                        color, themes, contrast));
            }
        }
        for (EchoesOnomatopoeia.Type kind : EchoesOnomatopoeia.Type.values()) {
            if (shown.heavyKinds()[kind.ordinal()]) {
                wrong.add(kind + " takes the heavier shadow on a light inside");
            }
        }
        helper.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "rotp_echoes_pilot", timeoutTicks = 20)
    public static void theSoundAndWordWindowsAreJadeInEachActsGreen(GameTestHelper helper) {
        List<String> wrong = new ArrayList<>();
        for (String act : List.of(ACT1, ACT2)) {
            HamonTheme.Spec spec = HamonTheme.spec(skin(act), json("ui_themes/" + act + ".json"));
            if (!spec.tile().equals(HamonTheme.pattern("jade")) || !spec.tinted()
                    || spec.grain() != HamonGrain.LEATHER) {
                wrong.add(act + ": the inside is " + spec.tile() + " and the frame's grain " + spec.grain());
                continue;
            }
            HamonTheme theme = theme(spec);
            if (HamonColors.contrastOnBody(HamonTheme.TITLE, theme.frame(), spec.grain().worst()) < 4.5) {
                wrong.add(act + ": the title does not read on the frame");
            }
            for (int words : new int[] {theme.text, theme.soft, theme.heading, theme.good, theme.wait, theme.bad}) {
                double worst = HamonColors.worstContrast(words, theme.tones());
                if (worst < 4.5) {
                    wrong.add(act + String.format(": #%06X reads at %.2f on the jade", words, worst));
                }
            }
            String drawn = String.format("%06X %06X %06X %06X", theme.frame(), theme.main, spec.accent(), theme.text);
            if (act.equals(ACT1) && !drawn.equals(SHEET)) {
                wrong.add("frame, inside, accent and text are " + drawn + ", the sheet's " + SHEET);
            }
        }
        helper.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        helper.succeed();
    }

    private static int skin(String act) {
        String color = json("stand_skins/" + act + "/skin.json").get("color").getAsString();
        return Integer.parseInt(color.substring(1), 16);
    }

    @Nullable
    private static JsonObject json(String asset) {
        Path path = file(RotpEchoes.MOD_ID, asset);
        if (!Files.exists(path)) {
            return null;
        }
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
        catch (IOException e) {
            throw new IllegalStateException("Could not read " + asset, e);
        }
    }

    private static Path file(String namespace, String asset) {
        return ModList.get().getModFileById(namespace).getFile()
                .findResource(("assets/" + namespace + "/" + asset).split("/"));
    }

    /** The theme as the client makes it: the spec over its tile's pixels. */
    private static HamonTheme theme(HamonTheme.Spec spec) {
        ResourceLocation tile = spec.tile();
        try (InputStream in = Files.newInputStream(file(tile.getNamespace(), tile.getPath()))) {
            BufferedImage image = ImageIO.read(in);
            int width = image.getWidth();
            return new HamonTheme(spec, image.getRGB(0, 0, width, image.getHeight(), null, 0, width), width);
        }
        catch (IOException e) {
            throw new IllegalStateException("Could not read the window's tile " + tile, e);
        }
    }
}
