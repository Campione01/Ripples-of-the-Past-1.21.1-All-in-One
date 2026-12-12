package rotp.addons.whitesnake.ability;

import java.util.List;
import java.util.UUID;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.whitesnake.WhitesnakeAddon;
import rotp.addons.whitesnake.client.DisguisePicker;
import rotp.addons.whitesnake.client.DisguisePicker.Choice;

/** The disguise picker shows each choice once however often it is laid out, by name, and searches by mod. */
@GameTestHolder(WhitesnakeAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WhitesnakePickerGameTests {
    private static final String PLAYER = UUID.randomUUID().toString();
    private static final List<Choice> CHOICES = List.of(
            new Choice("Zombie", "minecraft:zombie", "minecraft:zombie"),
            new Choice("Pig", "minecraft:pig", "minecraft:pig"),
            new Choice("Hamon Master", "jojo_ripples:hamon_master", "jojo_ripples:hamon_master"),
            new Choice("Steve", PLAYER, null));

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
}
