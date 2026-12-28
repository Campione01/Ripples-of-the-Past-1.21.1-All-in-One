package rotp.addons.echoes.gametest;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.echoes.client.EchoesNarration;
import rotp.addons.echoes.client.EchoesSoundIndex;
import rotp.addons.echoes.client.EchoesSoundIndex.Filter;
import rotp.addons.echoes.client.EchoesSoundIndex.Row;
import rotp.addons.echoes.client.EchoesSoundLayout;
import rotp.addons.echoes.state.EchoesOnomatopoeia;
import rotp.core.client.ui.utils.ScrollPaging;
import rotp.core.client.ui.utils.SearchQuery;

/**
 * R775: ACT1's sound list in the Hamon window. Every registered sound is listed once, under its mod's heading; the search
 * finds a sound by the name its row shows, by its id, and by its mod with {@code mod:}; the filters keep what they kept;
 * a folded mod keeps its heading alone, and a list of more than 200 rows opens folded; a list longer than the window
 * scrolls so every row can be brought into sight and clicked, and Page Down reaches its end a page at a time.
 */
@GameTestHolder("rotp_echoes_pilot")
@PrefixGameTestTemplate(false)
public final class EchoesSoundListGameTests {
    private static final int[][] SCREENS = {{768, 480}, {640, 400}, {427, 240}, {320, 240}};
    private static final Map<String, String> SHOWN = Map.of(
            "entity.cat.purr", "Kitty hums",
            "entity.bee.loop", "Bee buzzes",
            "block.stone.break", "Rock cracks",
            "ambient.cave", "Eerie noise",
            "weather.rain", "Rain falls",
            "item.armor.equip_iron", "Iron clanks",
            "player.burp", "Burp",
            "music.game", "music - game");
    private static final Function<ResourceLocation, String> SHOWN_NAME = id -> SHOWN.getOrDefault(id.getPath(), id.getPath());
    private static final Function<String, String> MOD_NAME = namespace -> namespace.equals("minecraft") ? "Minecraft"
            : namespace.equals("jojo_ripples") ? "Ripples of the Past" : namespace;
    private static final Logger LOGGER = LogUtils.getLogger();
    /** A large pack: this many mods of this many sounds each, on top of the registry the test runs with. */
    private static final int PACK_MODS = 40;
    private static final int PACK_SOUNDS = 200;

    private EchoesSoundListGameTests() {}

    private static List<ResourceLocation> sounds() {
        List<ResourceLocation> sounds = new ArrayList<>();
        for (String path : SHOWN.keySet()) {
            sounds.add(ResourceLocation.withDefaultNamespace(path));
        }
        // a mod's sound of the same path, listed under its own mod
        sounds.add(ResourceLocation.fromNamespaceAndPath("jojo_ripples", "entity.cat.purr"));
        return sounds;
    }

    private static List<String> paths(String search, Filter filter, Set<ResourceLocation> favorites,
            Map<String, Boolean> folds) {
        return paths(EchoesSoundIndex.of(sounds(), SHOWN_NAME, MOD_NAME)
                .rows(filter, favorites::contains, SearchQuery.parse(search), folds));
    }

    private static List<String> paths(List<Row> rows) {
        List<String> paths = new ArrayList<>();
        for (Row row : rows) {
            ResourceLocation id = row.sound();
            paths.add(id == null ? (row.folded() ? "+" : "#") + row.modName()
                    : id.getNamespace().equals("minecraft") ? id.getPath() : id.toString());
        }
        return paths;
    }

    @GameTest(template = "empty", templateNamespace = "rotp_echoes_pilot", timeoutTicks = 20)
    public static void theSearchFindsASoundByItsNameItsIdAndItsMod(GameTestHelper helper) {
        List<String> wrong = new ArrayList<>();
        Set<ResourceLocation> none = Set.of();
        expect(wrong, "everything", paths("", Filter.ALL, none, Map.of()), List.of("#Minecraft", "ambient.cave",
                "block.stone.break", "entity.bee.loop", "entity.cat.purr", "item.armor.equip_iron", "music.game",
                "player.burp", "weather.rain", "#Ripples of the Past", "jojo_ripples:entity.cat.purr"));
        expect(wrong, "the shown name", paths("hums", Filter.ALL, none, Map.of()), List.of("#Minecraft",
                "entity.cat.purr", "#Ripples of the Past", "jojo_ripples:entity.cat.purr"));
        expect(wrong, "the id, any case", paths("STONE.BR", Filter.ALL, none, Map.of()),
                List.of("#Minecraft", "block.stone.break"));
        expect(wrong, "the full id", paths("minecraft:weather", Filter.ALL, none, Map.of()),
                List.of("#Minecraft", "weather.rain"));
        expect(wrong, "the mod and a name", paths("mod:minecraft buzz", Filter.ALL, none, Map.of()),
                List.of("#Minecraft", "entity.bee.loop"));
        expect(wrong, "another mod by its name", paths("mod:ripples", Filter.ALL, none, Map.of()),
                List.of("#Ripples of the Past", "jojo_ripples:entity.cat.purr"));
        expect(wrong, "another mod by its id", paths("mod:jojo_ purr", Filter.ALL, none, Map.of()),
                List.of("#Ripples of the Past", "jojo_ripples:entity.cat.purr"));
        expect(wrong, "nothing found", paths("zzz", Filter.ALL, none, Map.of()), List.of());
        helper.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "rotp_echoes_pilot", timeoutTicks = 20)
    public static void theFiltersKeepTheirSoundsAndAFoldedModItsHeading(GameTestHelper helper) {
        List<String> wrong = new ArrayList<>();
        Set<ResourceLocation> none = Set.of();
        expect(wrong, "entity", paths("", Filter.ENTITY, none, Map.of()), List.of("#Minecraft", "entity.bee.loop",
                "entity.cat.purr", "#Ripples of the Past", "jojo_ripples:entity.cat.purr"));
        expect(wrong, "block", paths("", Filter.BLOCK, none, Map.of()), List.of("#Minecraft", "block.stone.break"));
        expect(wrong, "ambient", paths("", Filter.AMBIENT, none, Map.of()),
                List.of("#Minecraft", "ambient.cave", "weather.rain"));
        expect(wrong, "item", paths("", Filter.ITEM, none, Map.of()),
                List.of("#Minecraft", "item.armor.equip_iron", "player.burp"));
        expect(wrong, "favourites", paths("", Filter.FAVORITES,
                Set.of(ResourceLocation.withDefaultNamespace("player.burp")), Map.of()), List.of("#Minecraft", "player.burp"));
        expect(wrong, "no favourites", paths("", Filter.FAVORITES, none, Map.of()), List.of());
        expect(wrong, "folded", paths("", Filter.ALL, none, Map.of("minecraft", true)),
                List.of("+Minecraft", "#Ripples of the Past", "jojo_ripples:entity.cat.purr"));
        helper.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "rotp_echoes_pilot", timeoutTicks = 20)
    public static void aLongSoundListScrollsToEveryRowAndPagesToItsEnd(GameTestHelper helper) {
        // about the game's sounds under the Entity filter
        int rows = 900;
        List<String> wrong = new ArrayList<>();
        for (int[] screen : SCREENS) {
            EchoesSoundLayout layout = EchoesSoundLayout.of(screen[0], screen[1], rows);
            String at = screen[0] + "x" + screen[1] + ": ";
            double max = layout.maxScroll();
            if (max != rows * EchoesSoundLayout.PITCH - layout.viewport()) {
                wrong.add(at + "the list scrolls " + max + " for " + rows + " rows in " + layout.viewport());
            }
            double scroll = 0;
            for (int row = 0; row < rows; row++) {
                scroll = layout.reveal(row, scroll);
                int y = layout.rowY(row, scroll);
                if (y < layout.listTop() || y + EchoesSoundLayout.PITCH > layout.listBottom()) {
                    wrong.add(at + "row " + row + " revealed at " + y + ", outside " + layout.listTop() + "-"
                            + layout.listBottom());
                    break;
                }
                if (layout.row(layout.listX() + EchoesSoundLayout.NAME_X, y + 1, scroll) != row
                        || layout.row(layout.rowRight() - 1, y + EchoesSoundLayout.PITCH - 1, scroll) != row) {
                    wrong.add(at + "row " + row + " in sight does not take its click");
                    break;
                }
            }
            if (layout.reveal(0, scroll) != 0) {
                wrong.add(at + "the first row does not bring the list back to its top");
            }
            if (layout.row(layout.scrollX(), layout.listTop() + 1, 0) != -1
                    || layout.row(layout.listX() + 1, layout.listTop() - 1, 0) != -1
                    || layout.row(layout.listX() + 1, layout.listBottom(), 0) != -1) {
                wrong.add(at + "the scroll bar, the search field or the space under the list took a row");
            }
            double page = ScrollPaging.page(layout.viewport());
            int presses = 0;
            double paged = 0;
            while (paged < max && presses <= rows) {
                paged = ScrollPaging.keyTarget(ScrollPaging.KEY_PAGE_DOWN, paged, max, page, true);
                presses++;
            }
            if (paged != max || presses != (int) Math.ceil(max / page)) {
                wrong.add(at + "Page Down reached " + paged + " of " + max + " in " + presses + " presses");
            }
            if (layout.listRight() > layout.filterX() || layout.listBottom() > layout.inside().bottom()
                    || layout.clearY() < layout.filterY(Filter.values().length - 1) + EchoesSoundLayout.CONTROL) {
                wrong.add(at + "the list, the filters and Clear Sound overlap or leave the window");
            }
        }
        EchoesSoundLayout few = EchoesSoundLayout.of(640, 400, 5);
        if (few.maxScroll() != 0 || few.reveal(4, 0) != 0 || few.row(few.listX() + 1, few.rowY(5, 0), 0) != -1) {
            wrong.add("five rows scroll " + few.maxScroll() + " or the space under them takes a click");
        }
        helper.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        helper.succeed();
    }

    // R775: a row the keys lit stays the one in sight when the list pages away from it, so Enter never takes a row the
    // player cannot see
    @GameTest(template = "empty", templateNamespace = "rotp_echoes_pilot", timeoutTicks = 20)
    public static void theLitRowIsKeptInSightWhenTheListPagesAway(GameTestHelper helper) {
        int rows = 900;
        List<String> wrong = new ArrayList<>();
        for (int[] screen : SCREENS) {
            EchoesSoundLayout layout = EchoesSoundLayout.of(screen[0], screen[1], rows);
            String at = screen[0] + "x" + screen[1] + ": ";
            double page = ScrollPaging.page(layout.viewport());
            for (double scroll : new double[] {0, page, page * 3 + 5, layout.maxScroll()}) {
                for (int lit : new int[] {0, 7, rows / 2, rows - 1}) {
                    int kept = layout.inView(lit, scroll);
                    int y = layout.rowY(kept, scroll);
                    if (kept < 0 || y < layout.listTop() || y + EchoesSoundLayout.PITCH > layout.listBottom()) {
                        wrong.add(at + "row " + lit + " at scroll " + scroll + " was kept as " + kept + ", out of sight");
                    }
                    int seen = layout.rowY(lit, scroll);
                    boolean inSight = seen >= layout.listTop() && seen + EchoesSoundLayout.PITCH <= layout.listBottom();
                    if (inSight && kept != lit) {
                        wrong.add(at + "row " + lit + " in sight at scroll " + scroll + " moved to " + kept);
                    }
                }
            }
            if (layout.inView(-1, 0) != -1) {
                wrong.add(at + "no lit row became one");
            }
        }
        helper.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "rotp_echoes_pilot", timeoutTicks = 100)
    public static void everyRegisteredSoundIsListedAndALongListOpensFolded(GameTestHelper helper) {
        List<String> wrong = new ArrayList<>();
        Set<ResourceLocation> registry = BuiltInRegistries.SOUND_EVENT.keySet();
        List<ResourceLocation> sounds = new ArrayList<>(registry);
        Set<String> namespaces = new HashSet<>();
        int vanilla = 0;
        for (ResourceLocation id : registry) {
            namespaces.add(id.getNamespace());
            vanilla += id.getNamespace().equals("minecraft") ? 1 : 0;
        }
        for (int mod = 0; mod < PACK_MODS; mod++) {
            String namespace = String.format("pack_%02d", mod);
            namespaces.add(namespace);
            for (int sound = 0; sound < PACK_SOUNDS; sound++) {
                sounds.add(ResourceLocation.fromNamespaceAndPath(namespace, String.format("entity.beast.s%03d", sound)));
            }
        }
        long start = System.nanoTime();
        EchoesSoundIndex index = EchoesSoundIndex.of(sounds, id -> id.getPath().replace('.', ' '), MOD_NAME);
        double buildMs = (System.nanoTime() - start) / 1e6;
        if (index.size() != sounds.size()) {
            wrong.add("the index lists " + index.size() + " of " + sounds.size() + " sounds");
        }
        List<Row> all = List.of();
        for (int pass = 0; pass < 5; pass++) {
            all = index.rows(Filter.ALL, id -> false, SearchQuery.EMPTY, Map.of());
        }
        int passes = 20;
        start = System.nanoTime();
        for (int pass = 0; pass < passes; pass++) {
            index.rows(Filter.ALL, id -> false, SearchQuery.parse("beast s1" + pass % 10), Map.of());
        }
        double passMs = (System.nanoTime() - start) / 1e6 / passes;
        LOGGER.info("Echoes sound list: {} registered sounds ({} Minecraft's) in {} mods, {} with the test pack; "
                + "built in {} ms, a search in {} ms", registry.size(), vanilla, namespaces.size() - PACK_MODS,
                sounds.size(), String.format("%.1f", buildMs), String.format("%.2f", passMs));
        if (all.size() != namespaces.size() || !all.stream().allMatch(row -> row.heading() && row.folded())) {
            wrong.add("the whole list opens as " + all.size() + " rows, not its " + namespaces.size() + " folded mods");
        }
        List<Row> open = index.rows(Filter.ALL, id -> false, SearchQuery.EMPTY, Map.of("minecraft", false));
        if (open.size() != namespaces.size() + vanilla || open.get(0).folded()
                || !"minecraft".equals(open.get(0).namespace())) {
            wrong.add("Minecraft opened by the player shows " + (open.size() - namespaces.size()) + " of its " + vanilla
                    + " sounds");
        }
        // ten mods of ten sounds each: 110 rows, open
        List<String> few = paths(index.rows(Filter.ALL, id -> false, SearchQuery.parse("mod:pack_0 s01"), Map.of()));
        if (few.size() != 110 || !few.get(0).equals("#pack_00") || !few.get(1).equals("pack_00:entity.beast.s010")
                || few.stream().anyMatch(row -> row.startsWith("+"))) {
            wrong.add("a search of 110 rows does not open its mods: " + few.subList(0, Math.min(3, few.size())));
        }
        List<String> chosen = paths(index.rows(Filter.ALL, id -> false, SearchQuery.parse("mod:pack_0 s01"),
                Map.of("pack_03", true)));
        if (chosen.size() != 100 || !chosen.contains("+pack_03")) {
            wrong.add("a mod the player folded opens with the short list: " + chosen.size() + " rows");
        }
        // forty mods of ten: 440 rows, folded
        List<Row> many = index.rows(Filter.ALL, id -> false, SearchQuery.parse("mod:pack_ s01"), Map.of());
        if (many.size() != PACK_MODS || !many.stream().allMatch(Row::folded)) {
            wrong.add("a search of 440 rows opens as " + many.size() + " rows");
        }
        if (passMs > 16) {
            wrong.add("a search over " + sounds.size() + " sounds takes " + passMs + " ms, more than a frame");
        }
        helper.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        helper.succeed();
    }

    /** N3 and R6: the drawn rows and words have no widgets, so the screens hand the narrator what the cursor is on. */
    @GameTest(template = "empty", templateNamespace = "rotp_echoes_pilot", timeoutTicks = 20)
    public static void theNarratorHearsTheSoundRowOrWordTheCursorIsOn(GameTestHelper helper) {
        List<String> wrong = new ArrayList<>();
        EchoesSoundIndex index = EchoesSoundIndex.of(sounds(), SHOWN_NAME, MOD_NAME);
        List<Row> rows = index.rows(Filter.ALL, id -> false, SearchQuery.parse(""), Map.of("jojo_ripples", true));
        Row purr = rows.stream().filter(row -> !row.heading() && row.sound().getPath().equals("entity.cat.purr"))
                .findFirst().orElseThrow();
        Row open = rows.stream().filter(row -> row.heading() && !row.folded()).findFirst().orElseThrow();
        Row folded = rows.stream().filter(row -> row.heading() && row.folded()).findFirst().orElseThrow();
        String said = EchoesNarration.soundRow(purr, index::shownName).getString();
        if (!said.equals("Kitty hums")) {
            wrong.add("a sound row is narrated as \"" + said + "\"");
        }
        if (!heading(EchoesNarration.soundRow(open, index::shownName), EchoesNarration.HEADING_OPEN, "Minecraft")
                || !heading(EchoesNarration.soundRow(folded, index::shownName), EchoesNarration.HEADING_FOLDED,
                        "Ripples of the Past")) {
            wrong.add("a mod heading is not narrated with its name and whether it is folded");
        }
        EchoesOnomatopoeia word = EchoesOnomatopoeia.values()[0];
        String spoken = EchoesNarration.word(word).getString();
        String kind = Component.translatable(EchoesNarration.kindKey(word.type())).getString();
        String name = Component.translatable(word.translationKey()).getString();
        if (!spoken.contains(kind) || !spoken.contains(name)) {
            wrong.add("a word is narrated as \"" + spoken + "\" without its kind or its name");
        }
        if (!(EchoesNarration.position(2, 9).getContents() instanceof TranslatableContents position)
                || !position.getKey().equals("narrator.position.list")
                || !List.of(position.getArgs()).equals(List.of(3, 9))) {
            wrong.add("the row's place is not narrated from one");
        }
        helper.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        helper.succeed();
    }

    private static boolean heading(Component said, String key, String modName) {
        return said.getContents() instanceof TranslatableContents translation && translation.getKey().equals(key)
                && List.of(translation.getArgs()).equals(List.of(modName));
    }

    private static void expect(List<String> wrong, String what, List<String> got, List<String> want) {
        if (!got.equals(want)) {
            wrong.add(what + ": " + got + " instead of " + want);
        }
    }
}
