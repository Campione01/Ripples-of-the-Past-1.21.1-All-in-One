package rotp.addons.twoh.client.hud;

import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.hud.TimeImmunityNotice.Line;

/** Other users' time powers speak once, briefly, when they start (P-17), not as a standing row. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TimeImmunityNoticeGameTests {
    private TimeImmunityNoticeGameTests() {}

    @GameTest(template = "empty", batch = "twoh_time_immunity_notice")
    public static void onlyANewTimePowerSpeaksAndBriefly(GameTestHelper helper) {
        Line stop = new Line("Ⅱ", "hud.rotp_twoh.time_immunity.time_stop", null, "Alex");
        Line fast = new Line("»", "hud.rotp_twoh.time_immunity.time_acceleration", "2", "Steve");
        Line faster = new Line("»", "hud.rotp_twoh.time_immunity.time_acceleration", "4", "Steve");
        helper.assertTrue(TimeImmunityNotice.fresh(List.of(), List.of(stop)).equals(List.of(stop)),
                "A first time stop must speak");
        helper.assertTrue(TimeImmunityNotice.fresh(List.of(stop), List.of(stop, fast)).equals(List.of(fast)),
                "Only the new acceleration must speak");
        helper.assertTrue(TimeImmunityNotice.fresh(List.of(stop, fast), List.of(stop, faster)).isEmpty(),
                "A changed rate is not a new power");
        helper.assertTrue(TimeImmunityNotice.alpha(0) == 0xFF && TimeImmunityNotice.alpha(999) == 0xFF,
                "The line is whole for its first second");
        helper.assertTrue(TimeImmunityNotice.alpha(1250) > 0 && TimeImmunityNotice.alpha(1250) < 0xFF,
                "The line fades in its last half second");
        helper.assertTrue(TimeImmunityNotice.alpha(1500) == 0 && TimeImmunityNotice.alpha(60_000) == 0,
                "The line is gone after 1.5 s");
        helper.succeed();
    }
}
