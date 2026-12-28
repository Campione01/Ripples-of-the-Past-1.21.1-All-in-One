package rotp.addons.hermitpurple;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.hermitpurple.client.HermitTargetLayout;
import rotp.addons.hermitpurple.client.HermitTargetNames;
import rotp.addons.hermitpurple.client.HermitTargetRows;
import rotp.addons.hermitpurple.network.HermitTargetEntry;
import rotp.addons.hermitpurple.network.HermitTargetPayloads;

/**
 * The target picker in its 1.16 art (owner, R775): every part inside the screen and the box at every GUI size; every
 * target named in words, never by its id; the targets grouped by mod with Minecraft first, found by name and by mod:.
 */
@GameTestHolder("rotp_hp_lash")
@PrefixGameTestTemplate(false)
public final class HermitPickerGameTests {
    // the structures the core and the add-ons of this repository add, which the game test world does not load
    private static final List<String> MOD_STRUCTURES = List.of(
            "jojo_ripples:hamon_temple", "jojo_ripples:meteorite", "jojo_ripples:pillarman_temple",
            "rotp_anubis:buried_ruin", "rotp_d4c:devil_palm", "rotp_rokakaka:morioh_wall_eyes", "rotp_rokakaka:new_guinea_grove",
            "rotp_rokakaka:tg_hospital_field_lab", "rotp_sbr_extras:villager_camp", "rotp_sbr_extras:bandit_camp",
            "rotp_sbr_extras:abandoned_villager_camp", "rotp_sbr_extras:abandoned_bandit_camp",
            "rotp_sp:instructors_house", "rotp_sugarmountain:great_tree");

    private HermitPickerGameTests() {}

    @GameTest(template = "empty", templateNamespace = "rotp_hp_lash", timeoutTicks = 20, batch = "hp_picker")
    public static void pickerPartsStayInTheBox(GameTestHelper helper) {
        for (int width = 320; width <= 3840; width += 37) {
            for (int height = 240; height <= 1080; height++) {
                HermitTargetLayout layout = new HermitTargetLayout(width, height);
                int boxX = layout.boxX();
                int boxRight = boxX + HermitTargetLayout.BOX_WIDTH;
                String at = " at " + width + "x" + height;
                helper.assertTrue(boxX >= 0 && boxRight <= width && layout.randomY() + HermitTargetLayout.BUTTON_HEIGHT <= height,
                        "the box or Random leaves the screen" + at);
                helper.assertTrue(layout.listEnd() <= layout.boxBottom() - 8 && layout.randomY() >= layout.boxBottom(),
                        "the list leaves the box, or Random overlaps it" + at);
                helper.assertTrue(layout.tabX(0) > boxX && layout.tabX(HermitTargetLayout.TABS - 1)
                        + HermitTargetLayout.TAB_WIDTH <= boxRight && HermitTargetLayout.TAB_Y + HermitTargetLayout.TAB_HEIGHT
                        <= HermitTargetLayout.BOX_TOP, "the five tabs leave the top of the box" + at);
                helper.assertTrue(layout.rowLeft() > boxX && layout.pickX() + HermitTargetLayout.PICK <= layout.barX()
                        && layout.barX() + HermitTargetLayout.BAR_WIDTH < boxRight
                        && layout.searchX() + HermitTargetLayout.SEARCH_WIDTH < boxRight
                        && layout.nameWidth(true) >= 100, "a row, the bar or the search leaves the box" + at);
                helper.assertTrue(layout.viewport() >= 2 * HermitTargetLayout.ROW_HEIGHT, "fewer than two rows" + at);
            }
        }
        // the owner's 4K screen (3840x2400 at GUI scale 5): the 1.16 sizes, the box grown by 21 units
        HermitTargetLayout owner = new HermitTargetLayout(768, 480);
        helper.assertTrue(owner.units() == 21 && owner.boxX() == 268 && owner.listEnd() == 408 && owner.randomY() == 420
                && owner.rowLeft() == 286 && owner.barX() == 490 && owner.pickX() == 434 && owner.tabX(4) == 457,
                "the 768x480 layout drifted from 1.16's");
        helper.assertTrue(HermitTargetLayout.TITLE_COLOR == 0xFF55FF, "the title is not light purple");
        LogUtils.getLogger().info("R775_HP_PICKER_PASS {}", "layout_fit");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "rotp_hp_lash", timeoutTicks = 20, batch = "hp_picker")
    public static void everyTargetIsNamedInWords(GameTestHelper helper) {
        ServerPlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "hp-picker-test"));
        List<String> raw = new ArrayList<>();
        int named = 0;
        for (HermitTargetEntry entry : HermitTargetPayloads.createOpenPayload(player).entries()) {
            if (entry.mode() == HermitPurpleSpec.TARGET_MODE_RANDOM || entry.mode() == HermitPurpleSpec.TARGET_MODE_PLAYER) {
                continue;
            }
            String shown = HermitTargetNames.name(entry.mode(), entry.id()).getString();
            ResourceLocation id = ResourceLocation.parse(entry.id());
            if (shown.isBlank() || shown.contains(":") || shown.contains(id.getPath()) && id.getPath().contains("_")
                    || shown.startsWith(id.getNamespace() + ".") || shown.matches("^(entity|biome|structure|stand|rotp_zhp)\\..*")) {
                raw.add(entry.mode() + " " + entry.id() + " -> " + shown);
            }
            named++;
        }
        helper.assertTrue(named > 100 && raw.isEmpty(), "targets shown by id or key: " + raw);

        List<String> unnamed = new ArrayList<>();
        JsonObject zhCn = lang("zh_cn");
        JsonObject zhTw = lang("zh_tw");
        for (ResourceLocation structure : player.registryAccess().registryOrThrow(Registries.STRUCTURE).keySet()) {
            if (!structure.getNamespace().equals("minecraft")) {
                continue;
            }
            String key = HermitTargetNames.STRUCTURE_KEY + "minecraft." + structure.getPath();
            if (!Language.getInstance().has(key) || !chinese(zhCn, key) || !chinese(zhTw, key)
                    || !HermitTargetNames.name(HermitPurpleSpec.TARGET_MODE_STRUCTURE, structure.toString()).getString()
                            .equals(Language.getInstance().getOrDefault(key))) {
                unnamed.add(structure.toString());
            }
        }
        helper.assertTrue(unnamed.isEmpty(), "vanilla structures not shown by an en_us, zh_cn and zh_tw name: " + unnamed);
        List<String> modStructures = new ArrayList<>(MOD_STRUCTURES);
        for (ResourceLocation structure : player.registryAccess().registryOrThrow(Registries.STRUCTURE).keySet()) {
            if (!structure.getNamespace().equals("minecraft") && !modStructures.contains(structure.toString())) {
                modStructures.add(structure.toString());
            }
        }
        List<String> unnamedMods = new ArrayList<>();
        for (String id : modStructures) {
            ResourceLocation structure = ResourceLocation.parse(id);
            String key = HermitTargetNames.STRUCTURE_KEY + structure.getNamespace() + "." + structure.getPath();
            if (!Language.getInstance().has(key) || !named(zhCn, key) || !named(zhTw, key)
                    || !HermitTargetNames.name(HermitPurpleSpec.TARGET_MODE_STRUCTURE, id).getString()
                            .equals(Language.getInstance().getOrDefault(key))) {
                unnamedMods.add(id);
            }
        }
        helper.assertTrue(unnamedMods.isEmpty(),
                "structures other mods add not shown by an en_us, zh_cn and zh_tw name: " + unnamedMods);
        helper.assertTrue(HermitTargetNames.name(HermitPurpleSpec.TARGET_MODE_STRUCTURE, "rotp_gone:sunken_tower").getString()
                        .equals("Rotp Gone Sunken Tower")
                && HermitTargetNames.name(HermitPurpleSpec.TARGET_MODE_BIOME, "rotp_gone:glass_desert").getString()
                        .equals("Rotp Gone Glass Desert")
                && HermitTargetNames.name(HermitPurpleSpec.TARGET_MODE_ENTITY, "minecraft:pig").getString()
                        .equals(Language.getInstance().getOrDefault("entity.minecraft.pig")),
                "a target without a name is not its mod's name and its words in title case");
        LogUtils.getLogger().info("R775_HP_PICKER_PASS {}", "names");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "rotp_hp_lash", timeoutTicks = 20, batch = "hp_picker")
    public static void targetsAreGroupedByModAndFound(GameTestHelper helper) {
        int entity = HermitPurpleSpec.TARGET_MODE_ENTITY;
        List<HermitTargetEntry> entries = List.of(
                new HermitTargetEntry(entity, "rotp_gone:sand_crab", ""),
                new HermitTargetEntry(entity, "minecraft:zombie", ""),
                new HermitTargetEntry(entity, "minecraft:cow", ""),
                new HermitTargetEntry(HermitPurpleSpec.TARGET_MODE_PLAYER, "Steve", ""),
                new HermitTargetEntry(HermitPurpleSpec.TARGET_MODE_BIOME, "minecraft:plains", ""));
        Comparator<String> order = String.CASE_INSENSITIVE_ORDER;
        List<String> shown = HermitTargetRows.build(entries, entity, "", order).stream()
                .map(row -> (row.heading() ? "# " : "") + row.name().getString()).toList();
        String cow = Language.getInstance().getOrDefault("entity.minecraft.cow");
        String zombie = Language.getInstance().getOrDefault("entity.minecraft.zombie");
        helper.assertTrue(shown.equals(List.of("# Minecraft", cow, zombie, "# Rotp Gone", "Rotp Gone Sand Crab")),
                "the Entities tab is not Minecraft's group then the other mods', each by name: " + shown);
        helper.assertTrue(HermitTargetRows.height(HermitTargetRows.build(entries, entity, "", order))
                        == 2 * HermitTargetLayout.HEADING_HEIGHT + 3 * HermitTargetLayout.ROW_HEIGHT,
                "headings are not 16 pixels and rows 24");
        List<String> modded = HermitTargetRows.build(entries, entity, "mod:gone", order).stream()
                .filter(row -> !row.heading()).map(row -> row.entry().id()).toList();
        List<String> byName = HermitTargetRows.build(entries, entity, zombie.substring(0, 3), order).stream()
                .filter(row -> !row.heading()).map(row -> row.entry().id()).toList();
        List<String> players = HermitTargetRows.build(entries, HermitPurpleSpec.TARGET_MODE_PLAYER, "", order).stream()
                .map(row -> (row.heading() ? "# " : "") + row.name().getString()).toList();
        helper.assertTrue(modded.equals(List.of("rotp_gone:sand_crab")) && byName.equals(List.of("minecraft:zombie"))
                        && players.equals(List.of("Steve")),
                "mod: or the name search keeps the wrong targets, or players have headings: " + modded + byName + players);
        LogUtils.getLogger().info("R775_HP_PICKER_PASS {}", "rows");
        helper.succeed();
    }

    // 1.16's rows were buttons the keyboard reached: the up and down keys walk the targets over the mods' headings and
    // scroll each one wholly into sight, the first of a mod with its heading
    @GameTest(template = "empty", templateNamespace = "rotp_hp_lash", timeoutTicks = 20, batch = "hp_picker")
    public static void theArrowKeysWalkTheTargetsIntoSight(GameTestHelper helper) {
        int entity = HermitPurpleSpec.TARGET_MODE_ENTITY;
        List<HermitTargetEntry> entries = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            entries.add(new HermitTargetEntry(entity, "minecraft:target_" + (char) ('a' + i), ""));
            entries.add(new HermitTargetEntry(entity, "rotp_gone:target_" + (char) ('a' + i), ""));
        }
        List<HermitTargetRows.Row> rows = HermitTargetRows.build(entries, entity, "", String.CASE_INSENSITIVE_ORDER);
        helper.assertTrue(rows.size() == 26 && rows.get(0).heading() && rows.get(13).heading(),
                "fixture: not two mods of twelve targets under their headings");
        helper.assertTrue(HermitTargetRows.step(rows, -1, 1) == 1 && HermitTargetRows.step(rows, -1, -1) == 1
                        && HermitTargetRows.step(rows, 12, 1) == 14 && HermitTargetRows.step(rows, 14, -1) == 12
                        && HermitTargetRows.step(rows, 1, -1) == 1 && HermitTargetRows.step(rows, 25, 1) == 25
                        && HermitTargetRows.step(List.of(), -1, 1) == -1,
                "up and down land on a heading, leave the list or miss its first target");
        int viewport = new HermitTargetLayout(768, 480).viewport();
        int max = Math.max(0, HermitTargetRows.height(rows) - viewport);
        int focus = -1;
        double scroll = 0;
        for (int press = 0; press < 30; press++) {
            focus = HermitTargetRows.step(rows, focus, 1);
            scroll = Math.max(0, Math.min(max, HermitTargetRows.reveal(rows, focus, scroll, viewport)));
            int top = HermitTargetRows.top(rows, focus);
            if (top < scroll || top + HermitTargetLayout.ROW_HEIGHT > scroll + viewport) {
                helper.fail("down to row " + focus + " leaves it cut by the list's edge at scroll " + scroll);
                return;
            }
        }
        helper.assertTrue(focus == 25 && scroll == max, "thirty presses down end on row " + focus + " at scroll " + scroll);
        for (int press = 0; press < 30; press++) {
            focus = HermitTargetRows.step(rows, focus, -1);
            scroll = Math.max(0, Math.min(max, HermitTargetRows.reveal(rows, focus, scroll, viewport)));
        }
        helper.assertTrue(focus == 1 && scroll == 0, "back up, row " + focus + " at scroll " + scroll
                + ": the first target came without its heading");
        LogUtils.getLogger().info("R775_HP_PICKER_PASS {}", "keys");
        helper.succeed();
    }

    private static JsonObject lang(String code) {
        try (InputStream stream = HermitPickerGameTests.class.getResourceAsStream(
                "/assets/" + HermitPurpleAddon.MOD_ID + "/lang/" + code + ".json")) {
            return stream == null ? new JsonObject()
                    : JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        }
        catch (IOException | RuntimeException unreadable) {
            return new JsonObject();
        }
    }

    // a name in that language: there and not empty (a mod's own name may carry Latin letters)
    private static boolean named(JsonObject lang, String key) {
        return lang.has(key) && !lang.get(key).getAsString().isBlank();
    }

    // a Chinese name: there, and no Latin letters in it
    private static boolean chinese(JsonObject lang, String key) {
        return lang.has(key) && !lang.get(key).getAsString().isBlank() && !lang.get(key).getAsString().matches(".*[A-Za-z].*");
    }
}
