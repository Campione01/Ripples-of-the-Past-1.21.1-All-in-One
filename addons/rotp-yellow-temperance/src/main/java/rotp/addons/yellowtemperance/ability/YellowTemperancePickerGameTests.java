package rotp.addons.yellowtemperance.ability;

import java.util.List;
import java.util.UUID;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.yellowtemperance.YellowTemperanceAddon;
import rotp.addons.yellowtemperance.client.DisguiseGrid;
import rotp.addons.yellowtemperance.client.DisguisePicker;
import rotp.addons.yellowtemperance.client.DisguisePicker.Choice;
import rotp.addons.yellowtemperance.client.DisguisePicker.Group;
import rotp.core.client.ui.utils.SearchQuery;

/**
 * The disguise picker shows each choice once however often it is laid out, by name, and searches by mod; its
 * creature groups run Minecraft, the core, then the other mods, while the Stands are one list by name; its 1.16
 * slots fit the screen; a typed name finds the face of the player online it names, and goes to the server only when
 * vanilla allows the name; the search helper's hover says whether it is on.
 */
@GameTestHolder(YellowTemperanceAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class YellowTemperancePickerGameTests {
    private static final String PLAYER = UUID.randomUUID().toString();
    private static final List<Choice> CHOICES = List.of(
            new Choice("Zombie", "minecraft:zombie", "minecraft:zombie"),
            new Choice("Pig", "minecraft:pig", "minecraft:pig"),
            new Choice("Hamon Master", "jojo_ripples:hamon_master", "jojo_ripples:hamon_master"),
            new Choice("Steve", PLAYER, null));

    private YellowTemperancePickerGameTests() {}

    @GameTest(template = "empty", templateNamespace = YellowTemperanceAddon.MOD_ID, batch = "yt_picker", timeoutTicks = 20)
    public static void layingOutAgainShowsEachChoiceOnce(GameTestHelper helper) {
        DisguisePicker picker = new DisguisePicker();
        picker.load(CHOICES);
        picker.load(CHOICES);
        helper.assertTrue(picker.shown().size() == CHOICES.size(),
                "a resize doubled the list: " + picker.shown().size());
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = YellowTemperanceAddon.MOD_ID, batch = "yt_picker", timeoutTicks = 20)
    public static void hoverTextNamesWithoutIds(GameTestHelper helper) {
        for (Choice choice : CHOICES) {
            for (String line : DisguisePicker.tooltip(choice)) {
                helper.assertTrue(!line.contains(choice.value()) && !line.contains("["),
                        "the hover shows a raw id: " + line);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = YellowTemperanceAddon.MOD_ID, batch = "yt_picker", timeoutTicks = 20)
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

    @GameTest(template = "empty", templateNamespace = YellowTemperanceAddon.MOD_ID, batch = "yt_picker", timeoutTicks = 20)
    public static void choicesStandUnderTheirModMinecraftFirst(GameTestHelper helper) {
        DisguisePicker picker = new DisguisePicker();
        picker.load(List.of(
                new Choice("Zombie", "minecraft:zombie", "minecraft:zombie"),
                new Choice("Hamon Master", "jojo_ripples:hamon_master", "jojo_ripples:hamon_master"),
                new Choice("Aardvark", "aaa_yt_test:aardvark", "aaa_yt_test:aardvark"),
                new Choice("Pig", "minecraft:pig", "minecraft:pig")));
        List<String> mods = picker.groups().stream().map(Group::modName).toList();
        helper.assertTrue(mods.equals(List.of(SearchQuery.modName("minecraft"), SearchQuery.modName("jojo_ripples"),
                SearchQuery.modName("aaa_yt_test"))), "the groups run " + mods);
        helper.assertTrue(picker.groups().get(0).choices().stream().map(Choice::name).toList()
                .equals(List.of("Pig", "Zombie")), "Minecraft's group is not by name: " + picker.groups().get(0));
        helper.assertTrue(picker.groupSizes().equals(List.of(2, 1, 1)), "group sizes " + picker.groupSizes());
        picker.load(List.of(
                new Choice("The World", "jojo_ripples:the_world", "jojo_ripples:the_world"),
                new Choice("Aerosmith", "aaa_yt_test:aerosmith", "aaa_yt_test:aerosmith"),
                new Choice("Magician's Red", "jojo_ripples:magicians_red", "jojo_ripples:magicians_red")),
                String.CASE_INSENSITIVE_ORDER, false);
        helper.assertTrue(picker.groups().size() == 1 && picker.groups().get(0).modName().isEmpty()
                && picker.shown().stream().map(Choice::name).toList()
                        .equals(List.of("Aerosmith", "Magician's Red", "The World")),
                "the Stands are not one list by name: " + picker.groups());
        picker.load(List.of(new Choice("Steve", PLAYER, null), new Choice("alex", UUID.randomUUID().toString(), null)));
        helper.assertTrue(picker.groups().size() == 1 && picker.groups().get(0).modName().isEmpty()
                && picker.shown().get(0).name().equals("alex"), "the players got a heading or lost their order: "
                + picker.groups());
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = YellowTemperanceAddon.MOD_ID, batch = "yt_picker", timeoutTicks = 20)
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

    @GameTest(template = "empty", templateNamespace = YellowTemperanceAddon.MOD_ID, batch = "yt_picker", timeoutTicks = 20)
    public static void aTypedNameFindsThePlayerOnline(GameTestHelper helper) {
        DisguisePicker picker = new DisguisePicker();
        picker.load(CHOICES);
        Choice typed = picker.online("  steve ");
        helper.assertTrue(typed != null && typed.value().equals(PLAYER), "a typed online name was not found: " + typed);
        helper.assertTrue(picker.online("Zombie") == null, "a creature's name was taken for a player");
        helper.assertTrue(picker.online("Steven") == null && picker.online("") == null, "a name not online was taken");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = YellowTemperanceAddon.MOD_ID, batch = "yt_picker", timeoutTicks = 20)
    public static void aTypedNameGoesToTheServerOnlyWhenVanillaAllowsIt(GameTestHelper helper) {
        helper.assertTrue("Steven".equals(DisguisePicker.typedName("  Steven ")), "the typed name was not trimmed");
        helper.assertTrue("Sixteen_Letters1".equals(DisguisePicker.typedName("Sixteen_Letters1")),
                "a name of 16 letters was refused");
        helper.assertTrue(DisguisePicker.typedName("Seventeen_Letters") == null, "a name of 17 letters was taken");
        helper.assertTrue(DisguisePicker.typedName("two words") == null && DisguisePicker.typedName("   ") == null
                && DisguisePicker.typedName("") == null && DisguisePicker.typedName(null) == null,
                "a name the server refuses was taken");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = YellowTemperanceAddon.MOD_ID, batch = "yt_picker", timeoutTicks = 20)
    public static void theSearchHelperSaysWhetherItIsOn(GameTestHelper helper) {
        for (boolean on : new boolean[] {true, false}) {
            Component tip = DisguisePicker.searchHelperTip(on);
            helper.assertTrue(tip.getContents() instanceof TranslatableContents value
                            && value.getKey().equals("options.generic_value") && value.getArgs().length == 2
                            && value.getArgs()[1] == (on ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF),
                    "the hover does not say " + (on ? "on" : "off") + ": " + tip);
            helper.assertTrue(tip.getContents() instanceof TranslatableContents value
                            && value.getArgs()[0] instanceof Component name
                            && name.getContents() instanceof TranslatableContents key
                            && key.getKey().equals(DisguisePicker.SEARCH_HELPER),
                    "the hover does not name the search helper: " + tip);
        }
        helper.succeed();
    }
}
