package rotp.addons.d4c;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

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
import rotp.addons.d4c.client.D4CDimensionSearch;
import rotp.addons.d4c.client.D4CSlotList;
import rotp.core.client.ui.hamonkit.HamonColors;
import rotp.core.client.ui.hamonkit.HamonGrain;
import rotp.core.client.ui.hamonkit.HamonTheme;
import rotp.core.client.ui.utils.ScrollPaging;
import rotp.core.client.ui.utils.SearchQuery;

/**
 * R775: the dimension list in the Hamon window scrolls where the 1.21 port turned pages with two buttons. Every row of a
 * long list can be brought into sight and clicked, Page Down reaches the end a page at a time, a short list never
 * scrolls, and only a row's slot and name take a click; the search field under the rows takes none. The search finds a
 * dimension by its shown name and its id, and with {@code mod:} by its mod, a parallel world by its source's mod too.
 * The window is the twill cloth of the owner's approved sheet in every skin of D4C, and its words read on it.
 */
@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CSelectorListGameTests {
    // the payload's own limit is 256; 40 is past every screen's height
    private static final int LONG = 40;
    private static final int[][] SCREENS = {{768, 480}, {640, 400}, {427, 240}, {320, 240}};
    private static final List<String> SKINS = List.of("d4c", "skin1", "skin2", "skin3", "skin4");
    /** The approved sheet's swatches of D4C: frame, inside, accent, text. */
    private static final String SHEET = "D8EBED 3C5355 66F2FF FFFFFF";

    private D4CSelectorListGameTests() {}

    @GameTest(template = "empty", batch = "d4cSelectorList", timeoutTicks = 20)
    public static void aLongDimensionListScrollsToEveryRow(GameTestHelper helper) {
        List<String> wrong = new ArrayList<>();
        for (int[] screen : SCREENS) {
            D4CSlotList list = D4CSlotList.withSearch(screen[0], screen[1], D4CSlotList.BELOW_TEXT, LONG);
            String at = screen[0] + "x" + screen[1] + ": ";
            double max = list.maxScroll();
            if (list.fieldY() < list.bottom() || list.fieldY() + D4CSlotList.CONTROL > list.inside().bottom()
                    || list.fieldX() < list.inside().x() || list.fieldX() + list.fieldWidth() > list.inside().right()
                    || list.viewport() < 2 * D4CSlotList.PITCH) {
                wrong.add(at + "the search field overlaps the rows or leaves the window, or leaves under two rows");
            }
            if (list.rowAt(list.left() + 1, list.fieldY() + 1, max) != -1) {
                wrong.add(at + "a click on the search field took a row");
            }
            if (max != LONG * D4CSlotList.PITCH - (D4CSlotList.PITCH - D4CSlotList.SLOT) - list.viewport()) {
                wrong.add(at + "the list scrolls " + max + " for " + LONG + " rows in " + list.viewport());
            }
            double scroll = 0;
            for (int row = 0; row < LONG; row++) {
                scroll = list.reveal(row, scroll);
                int y = list.rowY(row, scroll);
                if (y < list.top() || y + D4CSlotList.SLOT > list.bottom()) {
                    wrong.add(at + "row " + row + " revealed at " + y + ", outside " + list.top() + "-" + list.bottom());
                }
                if (list.rowAt(list.left() + 1, y + D4CSlotList.SLOT / 2, scroll) != row
                        || list.rowAt(list.nameRight() - 1, y + 1, scroll) != row) {
                    wrong.add(at + "row " + row + " in sight does not take its click");
                }
            }
            if (list.reveal(0, scroll) != 0) {
                wrong.add(at + "the first row does not bring the list back to its top");
            }
            double page = ScrollPaging.page(list.viewport());
            int presses = 0;
            double paged = 0;
            while (paged < max && presses <= LONG) {
                paged = ScrollPaging.keyTarget(ScrollPaging.KEY_PAGE_DOWN, paged, max, page, true);
                presses++;
            }
            if (paged != max || presses != (int) Math.ceil(max / page)) {
                wrong.add(at + "Page Down reached " + paged + " of " + max + " in " + presses + " presses");
            }
        }
        helper.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "d4cSelectorList", timeoutTicks = 20)
    public static void theDimensionSearchFindsByNameIdAndMod(GameTestHelper helper) {
        // the owner's pack: 66 dimensions, Minecraft's three with their parallel worlds, D4C's own and the mods'
        List<ResourceLocation> targets = new ArrayList<>();
        Map<ResourceLocation, String> names = new HashMap<>();
        String[][] vanilla = {{"overworld", "Overworld"}, {"the_nether", "The Nether"}, {"the_end", "The End"}};
        for (String[] dimension : vanilla) {
            ResourceLocation id = ResourceLocation.withDefaultNamespace(dimension[0]);
            targets.add(id);
            names.put(id, dimension[1]);
        }
        for (String[] dimension : vanilla) {
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath("rotp_d4c", "parallel/minecraft/" + dimension[0]);
            targets.add(id);
            names.put(id, "Parallel World: " + dimension[1]);
        }
        ResourceLocation own = ResourceLocation.fromNamespaceAndPath("rotp_d4c", "parallel_world");
        targets.add(own);
        names.put(own, "Parallel World");
        String[] mods = {"twilightforest", "aether", "deeperdarker", "blue_skies", "undergarden", "pack_a"};
        for (int i = 0; targets.size() < 66; i++) {
            String mod = mods[i % mods.length];
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath(mod, String.format("dim_%02d", i));
            targets.add(id);
            names.put(id, "Realm " + i);
        }
        Function<String, String> modName = namespace -> namespace.equals("minecraft") ? "Minecraft"
                : namespace.equals("rotp_d4c") ? "RotP D4C" : namespace.equals("aether") ? "The Aether" : namespace;
        List<String> wrong = new ArrayList<>();
        Function<String, List<ResourceLocation>> search = text -> D4CDimensionSearch.kept(targets,
                SearchQuery.parse(text), names::get, modName);
        if (!search.apply("").equals(targets) || targets.size() != 66) {
            wrong.add("an empty search does not keep all 66 dimensions in their order");
        }
        expect(wrong, "a name", search.apply("nether"), List.of(ResourceLocation.withDefaultNamespace("the_nether"),
                ResourceLocation.fromNamespaceAndPath("rotp_d4c", "parallel/minecraft/the_nether")));
        expect(wrong, "an id", search.apply("DIM_08"), List.of(ResourceLocation.fromNamespaceAndPath("deeperdarker",
                "dim_08")));
        // D4C's own parallel world is the Overworld's, as its tooltip names it
        expect(wrong, "a mod and its parallel worlds", search.apply("mod:minecraft"), targets.subList(0, 7));
        expect(wrong, "D4C's own", search.apply("mod:d4c world"), targets.subList(3, 7));
        List<ResourceLocation> aether = search.apply("mod:aether");
        if (aether.size() != 10 || !aether.stream().allMatch(id -> id.getNamespace().equals("aether"))) {
            wrong.add("mod:aether keeps " + aether);
        }
        expect(wrong, "a mod by its name and a name", search.apply("mod:the realm 1"), List.of(
                ResourceLocation.fromNamespaceAndPath("aether", "dim_01"),
                ResourceLocation.fromNamespaceAndPath("aether", "dim_13"),
                ResourceLocation.fromNamespaceAndPath("aether", "dim_19")));
        expect(wrong, "nothing", search.apply("zzz"), List.of());
        helper.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        helper.succeed();
    }

    private static void expect(List<String> wrong, String what, List<ResourceLocation> got, List<ResourceLocation> want) {
        if (!got.equals(want)) {
            wrong.add(what + ": " + got + " instead of " + want);
        }
    }

    @GameTest(template = "empty", batch = "d4cSelectorList", timeoutTicks = 20)
    public static void aShortListStaysAndOnlyARowTakesAClick(GameTestHelper helper) {
        List<String> wrong = new ArrayList<>();
        for (int[] screen : SCREENS) {
            D4CSlotList list = D4CSlotList.withSearch(screen[0], screen[1], D4CSlotList.BELOW_TEXT, 4);
            String at = screen[0] + "x" + screen[1] + ": ";
            if (list.maxScroll() != 0 || list.reveal(3, 0) != 0) {
                wrong.add(at + "four dimensions scroll " + list.maxScroll());
            }
            int y = list.rowY(1, 0);
            if (list.rowAt(list.left() + 1, y - 1, 0) != -1 || list.rowAt(list.left() - 1, y + 1, 0) != -1
                    || list.rowAt(list.scrollX(), y + 1, 0) != -1 || list.rowAt(list.left() + 1, list.rowY(4, 0), 0) != -1) {
                wrong.add(at + "a click between rows, beside them or below the last took a row");
            }
            if (list.step(3, true) != 0 || list.step(0, false) != 3 || list.step(-1, true) != 0) {
                wrong.add(at + "the arrow keys do not wrap round the list");
            }
        }
        helper.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "d4cSelectorList", timeoutTicks = 20)
    public static void theWindowIsTwillClothInEverySkin(GameTestHelper helper) {
        List<String> wrong = new ArrayList<>();
        JsonObject file = json("ui_themes/" + D4CAddon.D4C.getId().getPath() + ".json");
        for (String skin : SKINS) {
            String color = json("stand_skins/" + skin + "/skin.json").get("color").getAsString();
            HamonTheme.Spec spec = HamonTheme.spec(Integer.parseInt(color.substring(1), 16), file);
            if (!spec.tile().equals(HamonTheme.pattern("cloth")) || !spec.tinted()
                    || spec.grain() != HamonGrain.CLOTH) {
                wrong.add(skin + ": the inside is " + spec.tile() + " and the frame's grain " + spec.grain());
                continue;
            }
            HamonTheme theme = theme(spec);
            if (HamonColors.contrastOnBody(HamonTheme.TITLE, theme.frame(), spec.grain().worst()) < 4.5) {
                wrong.add(skin + ": the title does not read on the frame");
            }
            for (int words : new int[] {theme.text, theme.soft, theme.heading, theme.good, theme.wait, theme.bad}) {
                double worst = HamonColors.worstContrast(words, theme.tones());
                if (worst < 4.5) {
                    wrong.add(skin + String.format(": #%06X reads at %.2f on the cloth", words, worst));
                }
            }
            String drawn = String.format("%06X %06X %06X %06X", theme.frame(), theme.main, spec.accent(), theme.text);
            if (skin.equals("d4c") && !drawn.equals(SHEET)) {
                wrong.add("frame, inside, accent and text are " + drawn + ", the sheet's " + SHEET);
            }
        }
        helper.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        helper.succeed();
    }

    @Nullable
    private static JsonObject json(String asset) {
        Path path = file(D4CAddon.MOD_ID, asset);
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

    /** The theme as the client makes it: the spec over its tile's pixels. */
    private static HamonTheme theme(HamonTheme.Spec spec) {
        try (InputStream in = Files.newInputStream(file(spec.tile().getNamespace(), spec.tile().getPath()))) {
            BufferedImage tile = ImageIO.read(in);
            int width = tile.getWidth();
            return new HamonTheme(spec, tile.getRGB(0, 0, width, tile.getHeight(), null, 0, width), width);
        }
        catch (IOException e) {
            throw new IllegalStateException("Could not read the window's tile " + spec.tile(), e);
        }
    }

    private static Path file(String namespace, String asset) {
        return ModList.get().getModFileById(namespace).getFile()
                .findResource(("assets/" + namespace + "/" + asset).split("/"));
    }
}
