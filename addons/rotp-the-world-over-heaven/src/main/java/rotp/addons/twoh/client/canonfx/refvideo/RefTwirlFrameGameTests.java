package rotp.addons.twoh.client.canonfx.refvideo;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.fx.FxStyle;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RefTwirlFrameGameTests {
    private RefTwirlFrameGameTests() {}

    @GameTest(template = "empty")
    public static void referenceTwirlUsesOnlyCurrentFrameDepth(GameTestHelper helper) {
        int sourceDepth = 17;
        int copiedDepth = 23;
        int frameFbo = 31;
        int width = 640;
        int height = 480;
        Vec3 feet = new Vec3(8.0, 64.0, -12.0);

        RefTwirls.clear();
        RefTwirlFrame frame = RefTwirls.frame();
        try {
            RefTwirls.erase(7, feet, 2.0, 1.0, 40L);
            var regions = RefTwirls.regions(feet, 48.0F, RefTwirls.Twirl::feet);
            helper.assertValueEqual(regions.size(), 1, "active erase region count");
            helper.assertValueEqual(regions.getFirst().centre(), feet.add(0.0, 1.1, 0.0), "erase region centre");
            helper.assertTrue(regions.getFirst().strength() > 0.0, "Erase has no warp strength");
            helper.assertTrue(frame.input(regions, frameFbo, width, height) == null,
                    "A fresh frame admitted an erase without a depth copy");

            frame.captureDepth(sourceDepth, copiedDepth, frameFbo, width, height, source -> {
                helper.assertValueEqual(source, sourceDepth, "source depth texture");
                return new int[] {480, 240};
            });
            var input = frame.input(regions, frameFbo, width, height);
            helper.assertTrue(input != null, "Current frame depth did not reach the twirl pass");
            helper.assertValueEqual(input.regions(), regions, "twirl regions forwarded to the pass");
            helper.assertValueEqual(input.depth().texture(), copiedDepth, "copied depth texture forwarded to the pass");
            helper.assertValueEqual(input.depth().scaleX(), 0.75F, "horizontal depth scale");
            helper.assertValueEqual(input.depth().scaleY(), 0.5F, "vertical depth scale");

            helper.assertTrue(frame.input(regions, frameFbo, width + 1, height) == null,
                    "V-09 twirl accepted depth copied for a different frame size");
            helper.assertTrue(frame.input(regions, frameFbo + 1, width, height) == null,
                    "Twirl accepted depth copied for a different framebuffer");
            frame.captureDepth(0, copiedDepth, frameFbo, width, height, source -> {
                helper.fail("Missing source depth reached the copy operation");
                return null;
            });
            helper.assertTrue(frame.input(regions, frameFbo, width, height) == null,
                    "Missing source depth left an earlier copy available");

            frame.captureDepth(sourceDepth, copiedDepth, frameFbo, width, height, source -> null);
            var unscaled = frame.input(regions, frameFbo, width, height);
            helper.assertTrue(unscaled != null, "Unscaled depth did not reach the twirl pass");
            helper.assertValueEqual(unscaled.depth().scaleX(), 1.0F, "unscaled horizontal depth");
            helper.assertValueEqual(unscaled.depth().scaleY(), 1.0F, "unscaled vertical depth");
            frame.clearDepth();
            helper.assertTrue(frame.input(regions, frameFbo, width, height) == null,
                    "Starting the next frame reused depth from the previous frame");

            frame.captureDepth(sourceDepth, copiedDepth, frameFbo, width, height, source -> null);
            RefTwirls.clear();
            helper.assertTrue(RefTwirls.twirls().isEmpty(), "World cleanup retained an erase");
            RefTwirls.erase(8, feet, 2.0, 1.0, 40L);
            var replacement = RefTwirls.regions(feet, 48.0F, RefTwirls.Twirl::feet);
            helper.assertValueEqual(replacement.size(), 1, "replacement erase region count");
            helper.assertTrue(frame.input(replacement, frameFbo, width, height) == null,
                    "An erase created after world cleanup reused depth from the previous world");
            helper.succeed();
        } finally {
            RefTwirls.clear();
        }
    }

    @GameTest(template = "empty")
    public static void lightWarpUnchangedBesideEraseGroups(GameTestHelper helper) {
        Vec3 feet = new Vec3(8.0, 64.0, -12.0);
        Vec3 camera = feet.add(0.0, 1.0, 6.0);
        RefTwirls.clear();
        try {
            RefTwirls.light(5, feet, 1.8, 0.6, 100L);
            var regions = RefTwirls.regions(camera, 104.0F, RefTwirls.Twirl::feet);
            helper.assertValueEqual(regions.size(), 1, "light warp regions");
            RefTwirls.Region light = regions.getFirst();
            helper.assertTrue(near(light.strength(), 0.45) && near(light.rx(), 0.3 + 0.25) && near(light.ry(), 0.9 + 0.25)
                    && light.max() == 3.0 && light.power() == 2 && light.pinch() == 1.5,
                    "The light warp's strength, size or twist changed: " + light);
            helper.assertTrue(light.centre().equals(feet.add(0.0, 0.55 * 1.8, 0.0)), "The light warp moved off its target");
            Vec3 moved = feet.add(2.0, 0.0, 1.0);
            var followed = RefTwirls.regions(camera, 104.0F, t -> t.erase() ? t.feet() : moved);
            helper.assertTrue(followed.getFirst().centre().equals(moved.add(0.0, 0.55 * 1.8, 0.0)),
                    "The light warp did not follow its target");

            RefTwirls.erase(6, feet.add(0.5, 0.0, 0.0), 1.8, 0.6, 101L);
            RefTwirls.erase(5, feet, 1.8, 0.6, 101L);
            var both = RefTwirls.regions(camera, 104.0F, RefTwirls.Twirl::feet);
            helper.assertValueEqual(both.size(), 2, "regions of a light warp beside an erase group on the same body");
            helper.assertTrue(both.contains(light), "An erase group absorbed or changed the light warp");
            helper.assertValueEqual(RefTwirls.twirls().stream().filter(RefTwirls.Twirl::erase).count(), 1L,
                    "erase groups");
            helper.assertTrue(RefTwirls.twirls().stream().filter(t -> !t.erase()).allMatch(t -> t.members().isEmpty()),
                    "A light warp joined an erase group");

            RefTwirls.tick(109L);
            helper.assertTrue(RefTwirls.twirls().stream().anyMatch(t -> !t.erase()), "The light warp ended before 9");
            RefTwirls.tick(110L);
            helper.assertTrue(RefTwirls.twirls().stream().noneMatch(t -> !t.erase()), "The light warp outlived age 9");
            helper.succeed();
        } finally {
            RefTwirls.clear();
        }
    }

    @GameTest(template = "empty")
    public static void everyOverwriteStyleButEraseWarps(GameTestHelper helper) {
        for (FxStyle style : FxStyle.values()) {
            helper.assertTrue(FxStyle.lightWarp(style) == (style != FxStyle.ERASE),
                    "Light warp rule wrong for " + style);
        }
        helper.assertTrue(FxStyle.lightWarp(FxStyle.REVIVE) && FxStyle.lightWarp(FxStyle.ERASE_OBJECT)
                && !FxStyle.lightWarp(FxStyle.ERASE), "Revive and object erases must warp; only the living erase skips it");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void lightWarpFallbackOnlyWhenPassCannotDraw(GameTestHelper helper) {
        Vec3 feet = new Vec3(8.0, 64.0, -12.0);
        RefTwirls.clear();
        try {
            RefTwirls.Twirl drawn = RefTwirls.light(5, feet, 1.8, 0.6, 100L);
            RefTwirls.Twirl missed = RefTwirls.light(6, feet.add(3, 0, 0), 1.8, 0.6, 100L);
            RefTwirls.Twirl erased = RefTwirls.erase(7, feet.add(9, 0, 0), 1.8, 0.6, 100L);
            RefTwirls.nextFrame();
            helper.assertTrue(!RefTwirls.fallback(missed, 101.0) && !RefTwirls.anyLightFallback(),
                    "A swirl showed before a whole frame was rendered");
            RefTwirls.covered();
            RefTwirls.nextFrame();
            helper.assertTrue(!RefTwirls.fallback(drawn, 101.5) && !RefTwirls.anyLightFallback(),
                    "A swirl showed although the pass drew the last frame");
            RefTwirls.covered();
            RefTwirls.nextFrame();
            RefTwirls.nextFrame();
            for (double t = 100.5; t < 108.0; t += 0.5) {
                helper.assertTrue(RefTwirls.fallback(missed, t) && RefTwirls.fallback(drawn, t),
                        "No swirl at age " + (t - 100) + " after the pass missed a frame");
            }
            helper.assertTrue(RefTwirls.anyLightFallback(), "The realistic item would not draw the missed swirl");
            helper.assertTrue(!RefTwirls.fallback(missed, 108.0) && !RefTwirls.fallback(missed, 100.0),
                    "A swirl outside the warp's 8 ticks");
            helper.assertTrue(!RefTwirls.fallback(erased, 103.0), "An erase took the light warp's swirl");
            RefTwirls.covered();
            RefTwirls.nextFrame();
            helper.assertTrue(RefTwirls.fallback(missed, 104.0), "The swirl flickered off when the pass came back");
            helper.assertTrue(RefTwirls.regions(feet, 104.0F, RefTwirls.Twirl::feet).stream()
                            .noneMatch(region -> region.max() == EraseTwirl.LIGHT_MAX),
                    "A recovered pass drew a light warp on top of its swirl");

            double rx = 0.55;
            double ry = 1.15;
            double[][] early = EraseTwirl.lightSwirl(seed(missed), 1.0, rx, ry);
            double[][] late = EraseTwirl.lightSwirl(seed(missed), 7.0, rx, ry);
            helper.assertTrue(early.length > 0 && early.length <= 8 && late.length == early.length,
                    "The swirl must stay a few motes: " + early.length);
            for (int m = 0; m < early.length; m++) {
                double r0 = Math.hypot(early[m][0] / rx, early[m][1] / ry);
                double r1 = Math.hypot(late[m][0] / rx, late[m][1] / ry);
                helper.assertTrue(r0 < 1.0 && r1 < r0, "A mote left the region or did not move inward");
                helper.assertTrue(near(early[m][2], EraseTwirl.SWIRL_ALPHA * EraseTwirl.lightStrength(1.0) / 0.45)
                        && early[m][2] < 1.0, "A mote's alpha does not follow the warp's strength");
            }
            helper.assertTrue(EraseTwirl.lightSwirl(seed(missed), 0.0, rx, ry).length == 0
                    && EraseTwirl.lightSwirl(seed(missed), 8.0, rx, ry).length == 0, "A swirl outside the warp");
            helper.assertTrue(java.util.Arrays.deepEquals(early, EraseTwirl.lightSwirl(seed(missed), 1.0, rx, ry))
                    && !java.util.Arrays.deepEquals(early, EraseTwirl.lightSwirl(seed(drawn), 1.0, rx, ry)),
                    "The swirl is not the same on every client, or the same for every target");
            helper.succeed();
        } finally {
            RefTwirls.clear();
        }
    }

    @GameTest(template = "empty")
    public static void fallbackBodyTwistLandsWhereTheScreenTwistDrawsIt(GameTestHelper helper) {
        double rx = 0.8;
        double ry = 1.4;
        for (double strength : new double[] {0.25, 0.6, 1.0}) {
            for (int step = 1; step < 40; step++) {
                double angle = step * 0.7;
                double radius = step / 40.0;
                double x = Math.cos(angle) * radius * rx;
                double y = Math.sin(angle) * radius * ry;
                double[] drawn = EraseTwirl.twist(x, y, rx, ry, strength);
                double[] sampled = EraseTwirl.source(drawn[0], drawn[1], rx, ry, strength, 0.0, EraseTwirl.MAX,
                        EraseTwirl.POWER, EraseTwirl.PINCH);
                helper.assertTrue(Math.abs(sampled[0] - x) < 1.0e-6 && Math.abs(sampled[1] - y) < 1.0e-6,
                        "The fallback twist put (" + x + ", " + y + ") at strength " + strength
                                + " where the screen pass samples (" + sampled[0] + ", " + sampled[1] + ")");
            }
        }
        helper.succeed();
    }

    private static long seed(RefTwirls.Twirl t) {
        return RefTwirls.seed(t);
    }

    private static boolean near(double a, double b) {
        return Math.abs(a - b) < 1.0e-9;
    }
}
