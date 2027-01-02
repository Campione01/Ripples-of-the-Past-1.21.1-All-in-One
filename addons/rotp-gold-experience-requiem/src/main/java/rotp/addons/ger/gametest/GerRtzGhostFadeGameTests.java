package rotp.addons.ger.gametest;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.client.GerRtzGhostFade;

/**
 * The owner, 2026-11-08, on the rewind's ghosts: "保留，改成金色並淡得更快".
 * The numbers the renderer draws by; how they look is an in-game check.
 */
@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerRtzGhostFadeGameTests {
    // the rewind's presentation, which every copy used to last
    private static final int PRESENTATION_TICKS = 200;

    private GerRtzGhostFadeGameTests() {}

    @GameTest(template = "empty", batch = "ger_rtz_ghost_fade")
    public static void theGhostsAreGoldAndTheOldestGoFirst(GameTestHelper helper) {
        int copies = GerRtzGhostFade.MAX_COPIES;
        List<String> wrong = new ArrayList<>();
        if (GerRtzGhostFade.GOLD != 0xFFE650 || GerRtzGhostFade.red() != 1.0F
                || Math.abs(GerRtzGhostFade.green() - 230 / 255.0F) > 1.0E-6F
                || Math.abs(GerRtzGhostFade.blue() - 80 / 255.0F) > 1.0E-6F) {
            wrong.add("the ghosts are not the rewind's gold: " + Integer.toHexString(GerRtzGhostFade.GOLD) + " as "
                    + GerRtzGhostFade.red() + ", " + GerRtzGhostFade.green() + ", " + GerRtzGhostFade.blue());
        }
        for (int copy = 1; copy < copies; copy++) {
            float older = GerRtzGhostFade.lifeTicks(copy, copies, PRESENTATION_TICKS);
            float newer = GerRtzGhostFade.lifeTicks(copy - 1, copies, PRESENTATION_TICKS);
            if (!(older < newer) || older <= 0.0F) {
                wrong.add("copy " + copy + " lasts " + older + " ticks, the newer one before it " + newer);
            }
            if (!(GerRtzGhostFade.alpha(copy, copies, 0.0F, PRESENTATION_TICKS)
                    < GerRtzGhostFade.alpha(copy - 1, copies, 0.0F, PRESENTATION_TICKS))) {
                wrong.add("copy " + copy + " is not fainter than the newer one before it");
            }
        }
        float newest = GerRtzGhostFade.lifeTicks(0, copies, PRESENTATION_TICKS);
        if (newest != GerRtzGhostFade.TRAIL_CLEAR_TICKS || GerRtzGhostFade.TRAIL_CLEAR_TICKS != 40
                || GerRtzGhostFade.alpha(0, copies, GerRtzGhostFade.TRAIL_CLEAR_TICKS, PRESENTATION_TICKS) != 0.0F
                || GerRtzGhostFade.alpha(0, copies, GerRtzGhostFade.TRAIL_CLEAR_TICKS - 1.0F, PRESENTATION_TICKS)
                        <= 0.0F) {
            wrong.add("the trail is not clear 40 ticks after the rewind: the newest copy lasts " + newest);
        }
        if (GerRtzGhostFade.lifeTicks(0, copies, 20) != 20.0F) {
            wrong.add("a shorter presentation does not end the trail with it");
        }
        float oldest = GerRtzGhostFade.lifeTicks(copies - 1, copies, PRESENTATION_TICKS);
        if (GerRtzGhostFade.alpha(copies - 1, copies, oldest, PRESENTATION_TICKS) != 0.0F
                || GerRtzGhostFade.alpha(copies - 1, copies, 0.0F, PRESENTATION_TICKS) <= 0.0F) {
            wrong.add("the oldest copy is not drawn at first and gone after its " + oldest + " ticks");
        }
        helper.assertTrue(wrong.isEmpty(), "rtz/ghost-fade: " + String.join("; ", wrong));
        helper.succeed();
    }

    /** Twelve of them on an animal that had not moved made it orange under a shader pack. */
    @GameTest(template = "empty", batch = "ger_rtz_ghost_fade")
    public static void noGhostLiesOnItsBodyOrOnAnother(GameTestHelper helper) {
        Vec3 body = new Vec3(100.3, 64.0, -7.6);
        List<Vec3> still = new ArrayList<>();
        List<Vec3> swaying = new ArrayList<>();
        List<Vec3> walked = new ArrayList<>();
        List<Vec3> slow = new ArrayList<>();
        for (int copy = 0; copy < GerRtzGhostFade.MAX_COPIES; copy++) {
            int older = GerRtzGhostFade.MAX_COPIES - 1 - copy;
            still.add(body);
            // turned on the spot, with the little steps and hops that go with it
            swaying.add(body.add(0.1 * Math.sin(copy), 0.2 * (copy % 2), 0.1 * Math.cos(copy)));
            // six blocks from the newest to the oldest, and the zero has put the body back where the oldest is
            walked.add(body.add(older * 6.0 / 11.0, 0.0, 0.0));
            slow.add(body.add(older * 0.2, 0.0, 0.0));
        }
        helper.assertValueEqual(GerRtzGhostFade.standingApart(still, body), List.of(), "copies of a body that stood still");
        helper.assertValueEqual(GerRtzGhostFade.standingApart(swaying, body), List.of(), "copies of a body that turned on the spot");
        helper.assertValueEqual(GerRtzGhostFade.standingApart(walked, body), List.of(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10),
                "copies of a body that walked six blocks: all but the one it stands in");
        helper.assertValueEqual(GerRtzGhostFade.standingApart(slow, body), List.of(0, 3, 6),
                "copies of a body that walked a little over two blocks");
        // 2026-12-30: 64 copies for all in view, 2 to 12 each, what is over from the nearest outward
        helper.assertValueEqual(shares(1), "12", "the share of one body in the cosmos");
        helper.assertValueEqual(shares(5), "12 12 12 12 12", "the shares of five");
        helper.assertValueEqual(shares(6), "11 11 11 11 10 10", "the shares of six");
        helper.assertValueEqual(shares(10), "7 7 7 7 6 6 6 6 6 6", "the shares of ten");
        helper.assertValueEqual(shares(32), "2" + " 2".repeat(31), "the shares of 32");
        helper.assertValueEqual(shares(40), "2" + " 2".repeat(31) + " 0".repeat(8), "the shares of 40");
        helper.succeed();
    }

    private static String shares(int bodies) {
        return Arrays.stream(GerRtzGhostFade.sharesInTheCosmos(bodies)).mapToObj(String::valueOf).collect(Collectors.joining(" "));
    }

    @GameTest(template = "empty", batch = "ger_rtz_ghost_fade")
    public static void onTheWayBackEachGoesAsTheBodyReachesIt(GameTestHelper helper) {
        int poses = 101;
        int walkTicks = 200;
        List<String> wrong = new ArrayList<>();
        int copies = GerRtzGhostFade.copiesOnWay(poses, 60.0, 0.6, 1);
        if (copies != GerRtzGhostFade.MAX_COPIES || GerRtzGhostFade.copiesOnWay(poses, 3.0, 0.6, 1) != 4
                || GerRtzGhostFade.copiesOnWay(poses, 60.0, 0.6, 32) != 2 || GerRtzGhostFade.copiesOnWay(1, 0.0, 0.6, 1) != 0) {
            wrong.add("a long way, a short one, a crowd and whoever stands still get the wrong number of copies");
        }
        int before = 0;
        for (int copy = 0; copy < copies; copy++) {
            int pose = GerRtzGhostFade.poseOnWay(copy, copies, poses);
            float reached = pose * walkTicks / (float) (poses - 1);
            if (pose <= before || GerRtzGhostFade.alphaOnWay(copy, pose, poses, walkTicks, 0.0F) <= 0.0F
                    || GerRtzGhostFade.alphaOnWay(copy, pose, poses, walkTicks, reached - 1.0F) <= 0.0F
                    || GerRtzGhostFade.alphaOnWay(copy, pose, poses, walkTicks, reached) != 0.0F) {
                wrong.add("copy " + copy + " on pose " + pose + " does not stand until tick " + reached);
            }
            before = pose;
        }
        if (before != poses - 1) {
            wrong.add("the last copy does not stand at the goal");
        }
        if (GerRtzGhostFade.leftBefore(0.75) != 1.0F || GerRtzGhostFade.leftBefore(0.625) != 0.5F
                || GerRtzGhostFade.leftBefore(GerRtzGhostFade.LEAST_APART_BLOCKS) != 0.0F) {
            wrong.add("a copy does not fade before it is left out half a block from the body");
        }
        helper.assertTrue(wrong.isEmpty(), "rtz/ghost-way: " + String.join("; ", wrong));
        helper.succeed();
    }
}
