package rotp.addons.twoh.worldrules;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("rotp_twoh")
@PrefixGameTestTemplate(false)
public final class WorldRuleOriginGameTests {
    private WorldRuleOriginGameTests() {}

    @GameTest(template = "empty", batch = "twoh_worldrule_origin")
    public static void nativeRegistrationOriginIsObserved(GameTestHelper helper) {
        var rule = WorldRuleCatalog.registered("doInsomnia");
        helper.assertTrue(rule != null && WorldRuleGameruleOrigins.sawRegistration(rule),
                "WR-AUTO-ORIGIN: native GameRules.register was not observed");
        helper.succeed();
    }
}
