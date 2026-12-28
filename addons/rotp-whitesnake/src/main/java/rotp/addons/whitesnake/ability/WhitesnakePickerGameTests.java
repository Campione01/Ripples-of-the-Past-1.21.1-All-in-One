package rotp.addons.whitesnake.ability;

import java.util.List;
import java.util.UUID;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.whitesnake.WhitesnakeAddon;
import rotp.addons.whitesnake.client.DisguiseGrid;
import rotp.addons.whitesnake.client.DisguisePicker;
import rotp.addons.whitesnake.client.DisguisePicker.Choice;
import rotp.addons.whitesnake.client.DisguisePicker.Group;
import rotp.addons.whitesnake.disguise.DisguiseTypePolicy;
import rotp.core.client.ui.utils.SearchQuery;

/**
 * The disguise picker shows each choice once however often it is laid out, by name, and searches by mod; it offers
 * no type a mod put in the exclusion tag; its groups run Minecraft, the core, then the other mods, and its 1.16
 * slots fit the screen.
 */
@GameTestHolder(WhitesnakeAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WhitesnakePickerGameTests {
    private static final String PLAYER = UUID.randomUUID().toString();
    private static final List<Choice> CHOICES = List.of(
            new Choice("Zombie", "minecraft:zombie", "minecraft:zombie"),
            new Choice("Pig", "minecraft:pig", "minecraft:pig"),
            new Choice("Hamon Master", "jojo_ripples:hamon_master", "jojo_ripples:hamon_master"),
            new Choice("Steve", PLAYER, null));
    private static final List<String> D4C_HELPERS = List.of(
            "summoned_player", "summon_kick", "annihilation_clone", "annihilation_player_clone");

    private WhitesnakePickerGameTests() {}

    @GameTest(template = "empty", templateNamespace = "rotp_ws_memory", timeoutTicks = 20)
    public static void layingOutAgainShowsEachChoiceOnce(GameTestHelper helper) {
        DisguisePicker picker = new DisguisePicker();
        picker.load(CHOICES);
        picker.load(CHOICES);
        helper.assertTrue(picker.shown().size() == CHOICES.size(),
                "a resize doubled the list: " + picker.shown().size());
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "rotp_ws_memory", timeoutTicks = 20)
    public static void hoverTextNamesWithoutIds(GameTestHelper helper) {
        for (Choice choice : CHOICES) {
            for (String line : DisguisePicker.tooltip(choice)) {
                helper.assertTrue(!line.contains(choice.value()) && !line.contains("["),
                        "the hover shows a raw id: " + line);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "rotp_ws_memory", timeoutTicks = 20)
    public static void searchKeepsOnlyTheAskedMod(GameTestHelper helper) {
        DisguisePicker picker = new DisguisePicker();
        picker.load(CHOICES);
        picker.search("mod:jojo_ripples");
        helper.assertTrue(picker.shown().size() == 1 && picker.shown().get(0).name().equals("Hamon Master"),
                "mod: search kept " + picker.shown());
        picker.search("zom");
        helper.assertTrue(picker.shown().size() == 1, "a name search kept " + picker.shown());
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "rotp_ws_memory", timeoutTicks = 20)
    public static void clonesAndSummonsAreNoDisguise(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        boolean d4c = ModList.get().isLoaded("rotp_d4c");
        helper.assertTrue(d4c == Boolean.getBoolean("rotp.wsMemory.expectLoveTrain"),
                "D4C loaded: " + d4c + ", this run expects the opposite");
        for (String path : D4C_HELPERS) {
            EntityType<?> type = BuiltInRegistries.ENTITY_TYPE
                    .getOptional(ResourceLocation.fromNamespaceAndPath("rotp_d4c", path))
                    .orElse(null);
            helper.assertTrue((type != null) == d4c, "rotp_d4c:" + path + " registered: " + (type != null));
            if (type != null) {
                helper.assertTrue(type.is(DisguiseTypePolicy.EXCLUDED),
                        "rotp_d4c:" + path + " is not in the disguise exclusion tag");
                helper.assertFalse(DisguiseTypePolicy.isMetadataAllowed(type),
                        "rotp_d4c:" + path + " is still offered as a disguise");
            }
        }
        helper.assertTrue(DisguiseTypePolicy.isAllowed(EntityType.ZOMBIE, level),
                "the exclusion shut out an ordinary monster");
        helper.assertFalse(DisguiseTypePolicy.collectAllowed(level).stream()
                        .anyMatch(type -> type.is(DisguiseTypePolicy.EXCLUDED)),
                "the list offers a type of the exclusion tag");
        helper.succeed();
    }

    // its own batch, as the ws_far_ tests: the melt test takes any fake player in its reach for a friend, and a new
    // test in the default batch moves a neighbour's player into that reach
    @GameTest(template = "empty", templateNamespace = "rotp_ws_memory", batch = "ws_picker_layout", timeoutTicks = 20)
    public static void choicesStandUnderTheirModMinecraftFirst(GameTestHelper helper) {
        DisguisePicker picker = new DisguisePicker();
        picker.load(List.of(
                new Choice("Zombie", "minecraft:zombie", "minecraft:zombie"),
                new Choice("Hamon Master", "jojo_ripples:hamon_master", "jojo_ripples:hamon_master"),
                new Choice("Aardvark", "aaa_ws_test:aardvark", "aaa_ws_test:aardvark"),
                new Choice("Pig", "minecraft:pig", "minecraft:pig")));
        List<String> mods = picker.groups().stream().map(Group::modName).toList();
        helper.assertTrue(mods.equals(List.of(SearchQuery.modName("minecraft"), SearchQuery.modName("jojo_ripples"),
                SearchQuery.modName("aaa_ws_test"))), "the groups run " + mods);
        helper.assertTrue(picker.groups().get(0).choices().stream().map(Choice::name).toList()
                .equals(List.of("Pig", "Zombie")), "Minecraft's group is not by name: " + picker.groups().get(0));
        helper.assertTrue(picker.groupSizes().equals(List.of(2, 1, 1)), "group sizes " + picker.groupSizes());
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "rotp_ws_memory", batch = "ws_picker_layout", timeoutTicks = 20)
    public static void slotsFitTheScreenAndScroll(GameTestHelper helper) {
        DisguiseGrid wide = DisguiseGrid.of(768, 54, 450, List.of(200, 3, 12), true);
        helper.assertTrue(wide.columns() == 16 && wide.gridWidth() == 399 && wide.left() == 184,
                "768 wide: " + wide.columns() + " columns from " + wide.left());
        helper.assertTrue(wide.groupStart(1) == 341 && wide.groupStart(2) == 382
                && wide.slotY(1, 0, 0) == 54 + 341 + 13 && wide.slotX(17) == 184 + 25,
                "groups start at " + wide.groupStart(1) + ", " + wide.groupStart(2));
        helper.assertTrue(wide.contentHeight() == 419 && wide.maxScroll() == 23,
                "content " + wide.contentHeight() + ", scrolls " + wide.maxScroll());
        helper.assertTrue(new DisguiseGrid.Slot(0, 1).equals(wide.at(184 + 25 + 5, 54 + 13 + 5, 0)),
                "the second slot is not under the mouse");
        helper.assertTrue(wide.at(184 + 24, 54 + 13 + 5, 0) == null, "the gap between two slots picked one");
        helper.assertTrue(wide.at(184 + 5, 54 + 2, 0) == null, "a heading picked a slot");
        helper.assertTrue(new DisguiseGrid.Slot(0, 199).equals(wide.at(184 + 7 * 25 + 5, 54 + 13 + 12 * 25 + 5, 0))
                && wide.at(184 + 8 * 25 + 5, 54 + 13 + 12 * 25 + 5, 0) == null,
                "the last row picks past its last choice");
        helper.assertTrue(new DisguiseGrid.Slot(0, 0).equals(wide.at(184 + 5, 54 + 5, 13)),
                "scrolling did not move the slots");
        DisguiseGrid narrow = DisguiseGrid.of(320, 54, 210, List.of(40), false);
        helper.assertTrue(narrow.columns() == 9 && narrow.left() == 48 && narrow.slotY(0, 9, 0) == 54 + 25,
                "320 wide: " + narrow.columns() + " columns from " + narrow.left());
        helper.assertTrue(DisguiseGrid.of(768, 54, 450, List.of(3), false).columns() == 3,
                "three choices were spread over more columns");
        for (int width = 320; width <= 3840; width += 8) {
            DisguiseGrid grid = DisguiseGrid.of(width, 54, 400, List.of(500), true);
            helper.assertTrue(grid.left() >= 0 && grid.barX() + DisguiseGrid.BAR_WIDTH < width,
                    "the slots or the bar leave a screen " + width + " wide");
        }
        helper.succeed();
    }
}
