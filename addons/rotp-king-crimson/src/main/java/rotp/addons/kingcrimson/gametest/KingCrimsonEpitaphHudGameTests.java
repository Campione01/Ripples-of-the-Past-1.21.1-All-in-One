package rotp.addons.kingcrimson.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.client.epitaph.EpitaphHudPlacement;

/**
 * R774 P-KC-02: Epitaph's notice draws under the boss bars and its countdown under the crosshair's attack indicator,
 * as vanilla 1.21.1 places them (the first boss bar at 12, one every 19; the indicator 9 to 25 under the middle).
 */
@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonEpitaphHudGameTests {
    private KingCrimsonEpitaphHudGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 20, batch = "kc_epitaph_hud")
    public static void theNoticeStaysUnderTheBossBars(GameTestHelper helper) {
        helper.assertTrue(EpitaphHudPlacement.noticeTop(0) == EpitaphHudPlacement.NOTICE_TOP,
                "without boss bars the notice left the top: " + EpitaphHudPlacement.noticeTop(0));
        for (int bars = 1; bars <= 3; bars++) {
            EpitaphHudPlacement.startFrame();
            for (int bar = 0; bar < bars; bar++) {
                EpitaphHudPlacement.bossBar(12 + bar * 19);
            }
            EpitaphHudPlacement.startFrame();
            int bottom = 12 + (bars - 1) * 19 + EpitaphHudPlacement.BOSS_BAR_HEIGHT;
            helper.assertTrue(EpitaphHudPlacement.bossBarsBottom() == bottom,
                    bars + " boss bars end at " + EpitaphHudPlacement.bossBarsBottom() + ", not " + bottom);
            helper.assertTrue(EpitaphHudPlacement.noticeTop(EpitaphHudPlacement.bossBarsBottom()) > bottom,
                    "the notice covers boss bar " + bars);
        }
        EpitaphHudPlacement.startFrame();
        EpitaphHudPlacement.startFrame();
        helper.assertTrue(EpitaphHudPlacement.bossBarsBottom() == 0, "boss bars outlived their frame");
        helper.succeed();
    }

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
