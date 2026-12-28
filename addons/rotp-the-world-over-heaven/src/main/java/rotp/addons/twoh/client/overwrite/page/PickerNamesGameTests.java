package rotp.addons.twoh.client.overwrite.page;

import java.util.List;
import java.util.Set;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.OwCodes.FormKind;
import rotp.addons.twoh.client.overwrite.PositionChoice;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PickerNamesGameTests {
    private PickerNamesGameTests() {}

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void thePickersShowNamesAndNoIds(GameTestHelper helper) {
        var guardian = new FormDraft.Entry(FormKind.ENTITY, 1, ResourceLocation.parse("some_mod:deep_guard"), "Guardian",
                "Some Mod", FormDraft.CREATURES, -1, "COMMON", 1, -1);
        named(helper, FormPicker.note(guardian, null), "Guardian");
        helper.assertValueEqual(FormPicker.note(guardian, FormDraft.NOT_HIS).size(), 1, "The lines about what nothing opens for him");
        for (String words : List.of("guardian", "deep_guard", "some_mod:deep", "mod:some_mod ", "mod:some ")) {
            helper.assertTrue(FormPicker.shown(List.of(guardian), FormPicker.ALL, SearchQuery.parse(words), Set.of(), Set.of())
                    .size() == 1, "The search no longer understands " + words);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void noWorldThatRefusesABanishmentIsOffered(GameTestHelper helper) {
        var home = Level.OVERWORLD.location();
        var all = List.of(Level.END.location(), ResourceLocation.parse("rotp_d4c:parallel_world"), Level.NETHER.location(),
                ResourceLocation.parse("rotp_d4c:parallel/minecraft/overworld"), home, ResourceLocation.parse("rotp_twoh:over_heaven"));
        helper.assertValueEqual(PositionChoice.orderDimensions(all, home),
                List.of(home, Level.NETHER.location(), Level.END.location()), "The worlds the picker offers");
        helper.succeed();
    }

    private static void named(GameTestHelper helper, List<Component> note, String name) {
        helper.assertValueEqual(note.getFirst().getString(), name, "The first line of the hover window");
        for (Component line : note) {
            String text = line.getString();
            helper.assertFalse(text.contains("some_mod") || text.contains("Some Mod"),
                    "An id or a mod in the hover window of " + name + ": " + text);
        }
    }
}
