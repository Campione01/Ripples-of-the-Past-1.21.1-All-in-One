package rotp.addons.twoh;

import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;

/**
 * Many TWOH tests check another add-on only where it is loaded and return early otherwise. The owner's pack carries
 * these, so the suite means something only when the module's GameTest run loads them all.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohGameTestHostsGameTests {
    private static final List<String> PACK = List.of("rotp_d4c", "curios", "geraddon", "rotp_shadowtheworld", "rotp_spin",
            "rotp_mwp", "rotp_mih", "rotp_t", "rotp_ul", "rotp_sex_pistols", "rotp_mandom", "rotp_harvest", "rotp_zhp",
            "highwaystar");

    private TwohGameTestHostsGameTests() {}

    @GameTest(template = "empty", batch = "twohGameTestHosts")
    public static void theSuiteRunsWithThePacksAddOns(GameTestHelper helper) {
        var missing = PACK.stream().filter(id -> !ModList.get().isLoaded(id)).toList();
        helper.assertTrue(missing.isEmpty(), "The TWOH GameTest run must load the pack's add-ons, missing " + missing);
        helper.assertTrue(TwohCorpseLimits.restrictionsEnabled(),
                "D4C is loaded but TWOH does not enforce the Saint's Corpse limits");
        helper.succeed();
    }
}
