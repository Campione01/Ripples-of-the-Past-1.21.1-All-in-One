package rotp.addons.twoh.client.overwrite;

import java.util.Map;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FormVariantsGameTests {
    private FormVariantsGameTests() {}

    /** existence.json's form base: the starter change at no parts. */
    private static final Map<String, Double> STARTER = Map.of("max_side", 0.0, "max_scarcity", 40.0,
            "max_creature_scarcity", 40.0, "common_only", 1.0, "previously_owned", 1.0);
    /** The same once spine and three lift it (the 3 x 3 x 3 tier). */
    private static final Map<String, Double> SPINE_THREE = Map.of("max_side", 3.0, "max_scarcity", 40.0,
            "max_creature_scarcity", 2147483647.0, "common_only", 1.0, "previously_owned", 1.0);

    @GameTest(template = "empty", batch = "twoh_form_locks")
    public static void theStarterChangeLocksRareResultsBeforeTheClick(GameTestHelper helper) {
        helper.assertTrue(FormVariants.creatureChangeAllows(STARTER, 12), "A common creature is open at no parts");
        helper.assertFalse(FormVariants.creatureChangeAllows(STARTER, 300), "A rare creature waits for spine and three");
        helper.assertTrue(FormVariants.creatureChangeAllows(SPINE_THREE, 300), "Spine and three open every creature");
        helper.assertTrue(FormVariants.ownChangeAllows(STARTER, 10, "COMMON"), "A common block is open at no parts");
        helper.assertFalse(FormVariants.ownChangeAllows(STARTER, 10, "RARE"), "A rare item waits at no parts");
        helper.assertFalse(FormVariants.ownChangeAllows(STARTER, 90, "COMMON"), "A scarce block waits at no parts");
        helper.assertTrue(FormVariants.ownChangeAllows(SPINE_THREE, 90, "RARE"), "From 3 x 3 x 3 the change is not held");
        helper.succeed();
    }
}
