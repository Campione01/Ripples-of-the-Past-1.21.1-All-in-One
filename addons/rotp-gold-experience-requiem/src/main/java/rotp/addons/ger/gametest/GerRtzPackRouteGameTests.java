package rotp.addons.ger.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.state.GerRtzPackRoute;

@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerRtzPackRouteGameTests {
    private GerRtzPackRouteGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 40, batch = "ger_rtz_pack_route")
    public static void onlyAPackThatDeclaresTheCosmosTakesItsRoute(GameTestHelper helper) {
        helper.assertTrue(GerRtzPackRoute.choose(false, 10098) == GerRtzPackRoute.NO_SHADERS,
                "With no pack in use nothing a stale id map says counts");
        helper.assertTrue(GerRtzPackRoute.choose(true, 10098) == GerRtzPackRoute.DECLARED,
                "A pack that declares the cosmos at its id draws it");
        helper.assertTrue(GerRtzPackRoute.choose(true, -1) == GerRtzPackRoute.UNDECLARED,
                "An id map without the name is an ordinary pack");
        helper.assertTrue(GerRtzPackRoute.choose(true, 10099) == GerRtzPackRoute.UNDECLARED,
                "King Crimson's id is not this declaration: a pack may draw one void and not the other");
        helper.assertTrue(GerRtzPackRoute.MARKER_ID == 10098
                        && "geraddon".equals(GerRtzPackRoute.MARKER_NAMESPACE)
                        && "rtz_cosmic_void".equals(GerRtzPackRoute.MARKER_PATH),
                "The contract with the pack: entity.10098=geraddon:rtz_cosmic_void");
        helper.succeed();
    }

    // Pass 4g, B5-PF6: with shaders off no line told which look a client gave a Return to Zero.
    @GameTest(template = "empty", timeoutTicks = 40, batch = "ger_rtz_pack_route")
    public static void eachClientLogsTheLookItChoseAndTheRouteOfItsCosmos(GameTestHelper helper) {
        String ordinary = GerRtzPackRoute.startLine(false, "normal", GerRtzPackRoute.NO_SHADERS);
        helper.assertTrue("Return to Zero starts on this client: look normal (an ordinary rewind), route NO_SHADERS".equals(ordinary),
                "An ordinary rewind with shaders off reads: " + ordinary);
        String erased = GerRtzPackRoute.startLine(true, "time_erase", GerRtzPackRoute.DECLARED);
        helper.assertTrue("Return to Zero starts on this client: look time_erase (it ended a King Crimson Time Erase), route DECLARED"
                        .equals(erased),
                "A rewind that ended an erase under a declaring pack reads: " + erased);
        for (GerRtzPackRoute route : GerRtzPackRoute.values()) {
            for (boolean trigger : new boolean[] {false, true}) {
                String line = GerRtzPackRoute.startLine(trigger, "off", route);
                helper.assertTrue(line.contains("look off") && line.endsWith(", route " + route.name())
                                && line.contains("King Crimson") == trigger,
                        "The line must name the look, the trigger and the route: " + line);
            }
        }
        helper.succeed();
    }
}
