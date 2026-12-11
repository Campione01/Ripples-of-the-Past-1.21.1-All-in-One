package rotp.addons.twoh.client.blackhole;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

/**
 * UD-D16 (R773f2: the charge's dot between the palms was not drawn under Complementary r5.10 or ITRP): under a shader
 * pack the core composites the Stand over the pack's final image only after the frame's AFTER_LEVEL listeners, so a lens
 * drawn there lay under the Stand's chest. BlackHoleSchedule plans the pass's steps and asks for the Stand's pending
 * composite first, on every route and only when a lens is to be drawn.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BlackHoleScheduleGameTests {
    private static final boolean[] BOTH = {false, true};
    private static final BlackHoleSchedule.Step STAND = BlackHoleSchedule.Step.COMPOSE_STAND;
    private static final BlackHoleSchedule.Step TARGETS = BlackHoleSchedule.Step.ENSURE_TARGETS;
    private static final BlackHoleSchedule.Step DEPTH_A = BlackHoleSchedule.Step.COPY_DEPTH_A;
    private static final BlackHoleSchedule.Step DEPTH_B = BlackHoleSchedule.Step.COPY_DEPTH_B;
    private static final BlackHoleSchedule.Step DRAW = BlackHoleSchedule.Step.DRAW;

    private BlackHoleScheduleGameTests() {}

    private static String frame(boolean sized, boolean depthA, boolean depthB, boolean underPack) {
        return "[sized " + sized + ", depth A " + depthA + ", depth B " + depthB + ", " + (underPack ? "under a pack" : "no pack")
                + "]";
    }

    @GameTest(template = "empty", batch = "twoh_black_hole_schedule")
    public static void theStandIsComposedFirstOnEveryRoute(GameTestHelper helper) {
        for (boolean underPack : BOTH) {
            for (boolean sized : BOTH) {
                for (boolean depthA : BOTH) {
                    for (boolean depthB : BOTH) {
                        List<BlackHoleSchedule.Step> steps = BlackHoleSchedule.afterLevel(false, sized, depthA, depthB, underPack);
                        String where = frame(sized, depthA, depthB, underPack) + " " + steps;
                        helper.assertTrue(!steps.isEmpty() && steps.getFirst() == STAND,
                                "The Stand's composite is not the first step: " + where);
                        helper.assertTrue(Collections.frequency(steps, STAND) == 1,
                                "The Stand's composite is not asked for exactly once: " + where);
                        helper.assertTrue(steps.getLast() == DRAW, "The pass does not end with the draw: " + where);
                    }
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_black_hole_schedule")
    public static void aFrameWithNothingToDrawComposesNothing(GameTestHelper helper) {
        for (boolean underPack : BOTH) {
            for (boolean sized : BOTH) {
                for (boolean depthA : BOTH) {
                    for (boolean depthB : BOTH) {
                        List<BlackHoleSchedule.Step> steps = BlackHoleSchedule.afterLevel(true, sized, depthA, depthB, underPack);
                        helper.assertTrue(steps.isEmpty(), "A frame with no lens still has steps (the core's Stand timing "
                                + "would change for everyone): " + frame(sized, depthA, depthB, underPack) + " " + steps);
                    }
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_black_hole_schedule")
    public static void theRouteOnlyChangesTheSecondDepthCopy(GameTestHelper helper) {
        for (boolean sized : BOTH) {
            for (boolean depthA : BOTH) {
                for (boolean depthB : BOTH) {
                    List<BlackHoleSchedule.Step> noPack = new ArrayList<>(BlackHoleSchedule.afterLevel(false, sized, depthA, depthB, false));
                    List<BlackHoleSchedule.Step> pack = new ArrayList<>(BlackHoleSchedule.afterLevel(false, sized, depthA, depthB, true));
                    helper.assertTrue(noPack.contains(DEPTH_B),
                            "With no pack the end of the frame did not take depth copy B: " + frame(sized, depthA, depthB, false) + " " + noPack);
                    noPack.remove(DEPTH_B);
                    pack.remove(DEPTH_B);
                    helper.assertTrue(noPack.equals(pack), "The route changes more than the second depth copy (a pack-specific "
                            + "step): " + frame(sized, depthA, depthB, false) + " no pack " + noPack + ", under a pack " + pack);
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_black_hole_schedule")
    public static void theTargetsAndDepthCopiesKeepTheirOrder(GameTestHelper helper) {
        for (boolean underPack : BOTH) {
            for (boolean depthA : BOTH) {
                for (boolean depthB : BOTH) {
                    expect(helper, false, depthA, depthB, underPack, List.of(STAND, TARGETS, DEPTH_A, DEPTH_B, DRAW));
                }
            }
        }
        expect(helper, true, true, true, true, List.of(STAND, DRAW));
        expect(helper, true, true, true, false, List.of(STAND, DEPTH_B, DRAW));
        expect(helper, true, false, true, true, List.of(STAND, DEPTH_A, DRAW));
        expect(helper, true, false, true, false, List.of(STAND, DEPTH_A, DEPTH_B, DRAW));
        expect(helper, true, true, false, true, List.of(STAND, DEPTH_B, DRAW));
        expect(helper, true, true, false, false, List.of(STAND, DEPTH_B, DRAW));
        expect(helper, true, false, false, true, List.of(STAND, DEPTH_A, DEPTH_B, DRAW));
        expect(helper, true, false, false, false, List.of(STAND, DEPTH_A, DEPTH_B, DRAW));
        helper.succeed();
    }

    private static void expect(GameTestHelper helper, boolean sized, boolean depthA, boolean depthB, boolean underPack,
                               List<BlackHoleSchedule.Step> expected) {
        List<BlackHoleSchedule.Step> steps = BlackHoleSchedule.afterLevel(false, sized, depthA, depthB, underPack);
        helper.assertTrue(steps.equals(expected), frame(sized, depthA, depthB, underPack) + " expected " + expected + " but the plan is "
                + steps);
    }
}
