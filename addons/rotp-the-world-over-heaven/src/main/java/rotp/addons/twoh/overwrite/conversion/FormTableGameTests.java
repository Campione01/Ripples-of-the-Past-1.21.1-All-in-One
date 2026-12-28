package rotp.addons.twoh.overwrite.conversion;

import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.conversion.FormTable.Into;
import rotp.addons.twoh.overwrite.conversion.FormTable.Source;

/** What a page offers of the table of forms is what the server takes. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FormTableGameTests {
    private FormTableGameTests() {}

    @GameTest(template = "empty")
    public static void everySwitchLeadsToAnOrderTheServerTakes(GameTestHelper helper) {
        for (Source source : Source.values()) {
            for (Into into : Into.values()) {
                var change = FormTable.change(source, into);
                var natural = FormTable.natural(source, into);
                String what = source + " into " + into;
                Code code = FormTable.refusal(source, into, natural);
                helper.assertTrue(FormTable.makes(source, into) == (code == Code.OK)
                        && (change == null) == (code == Code.FORM_FORBIDDEN), what + " is answered with " + code);
                for (FormSwitch choice : FormTable.switches(source, into, natural)) {
                    var on = change.with(natural, choice, true);
                    helper.assertTrue(on.has(choice) && !on.equals(natural) && FormTable.refusal(source, into, on) == Code.OK,
                            what + " with " + choice + " became " + on);
                    helper.assertValueEqual(change.with(on, choice, false), natural, what + " with " + choice + " switched off again");
                    if (choice == FormSwitch.LOOKS_ONLY) {
                        helper.assertValueEqual(FormTable.switches(source, into, on), List.of(choice), "What is left to switch for a mere picture");
                    }
                }
            }
        }
        helper.succeed();
    }
}
