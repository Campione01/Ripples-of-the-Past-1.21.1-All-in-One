package rotp.addons.kingcrimson.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.client.epitaph.EpitaphHudPlacement;

/**
 * R774 P-KC-02: Epitaph's countdown draws under the crosshair's attack indicator, as vanilla 1.21.1 places it (9 to 25
 * under the middle). Since R775 the notice is in the core HUD layout's top-centre stack, which keeps it under the boss
 * bars (KingCrimsonPhase5Contract checks the registration).
 */
@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonEpitaphHudGameTests {
    private KingCrimsonEpitaphHudGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 20, batch = "kc_epitaph_hud")
    public static void theCountdownStaysUnderTheAttackIndicator(GameTestHelper helper) {
        for (int height = 180; height <= 1080; height++) {
            int iconTop = EpitaphHudPlacement.countdownTop(height) - 2;
            int indicatorBottom = height / 2 + EpitaphHudPlacement.ATTACK_INDICATOR_BOTTOM;
            helper.assertTrue(iconTop >= indicatorBottom,
                    "at GUI height " + height + " the countdown starts at " + iconTop
                            + ", inside the attack indicator that ends at " + indicatorBottom);
        }
        helper.succeed();
    }
}
