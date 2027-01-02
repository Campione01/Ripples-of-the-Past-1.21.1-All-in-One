package rotp.addons.kingcrimson.gametest;

import org.joml.Quaterniond;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.KingCrimsonClientConfig;
import rotp.addons.kingcrimson.epitaph.PhantomNearCamera;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipView;

/**
 * What the caster's client does with a clip of Epitaph's manga form, as far as it can be asked without a screen: the
 * eye of the future mapped onto the eye of now, the clip's fade, filter and opacity, the countdown, the faces over the
 * camera, and the phantoms the blocks hide.
 */
@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonEpitaphClipViewGameTests {
    private static final double CLOSE = 1.0E-6D;
    // Vec3.directionFromRotation reads the game's table of sines, good to about 1e-4 a block.
    private static final double TABLE = 2.0E-3D;

    private KingCrimsonEpitaphClipViewGameTests() {}

    @GameTest(template = "empty", batch = "kc_ep_clip_view_eye")
    public static void theEyeOfTheFutureIsLaidOnTheEyeOfNow(GameTestHelper helper) {
        Vec3 futureEye = new Vec3(10.0D, 64.0D, 10.0D);
        Vec3 eye = new Vec3(0.0D, 70.0D, 0.0D);
        float futureYaw = 90.0F;
        float futurePitch = -20.0F;
        float yaw = 0.0F;
        float pitch = 30.0F;
        Quaterniond future = EpitaphClipView.orientation(futureYaw, futurePitch);
        Quaterniond now = EpitaphClipView.orientation(yaw, pitch);
        // What lies five blocks ahead of the eye of the future is five blocks ahead of the eye of now.
        Vec3 ahead = futureEye.add(Vec3.directionFromRotation(futurePitch, futureYaw).scale(5.0D));
        Vec3 mapped = EpitaphClipView.remap(ahead, futureEye, future, eye, now);
        Vec3 expected = eye.add(Vec3.directionFromRotation(pitch, yaw).scale(5.0D));
        helper.assertTrue(mapped.distanceTo(expected) < TABLE, "A point ahead of the eye of the future went to " + mapped + ", not "
                + expected + " ahead of the eye of now");
        // Two eyes that agree leave every point where it is.
        Vec3 point = new Vec3(3.25D, 66.5D, -4.0D);
        Vec3 same = EpitaphClipView.remap(point, eye, now, eye, now);
        helper.assertTrue(same.distanceTo(point) < CLOSE, "Two eyes that agree moved a point to " + same);
        // A velocity keeps its speed and turns with the view.
        Vec3 speed = Vec3.directionFromRotation(futurePitch, futureYaw).scale(0.3D);
        Vec3 turned = EpitaphClipView.turn(speed, future, now);
        helper.assertTrue(Math.abs(turned.length() - 0.3D) < CLOSE
                        && turned.distanceTo(Vec3.directionFromRotation(pitch, yaw).scale(0.3D)) < TABLE,
                "A velocity along the view of the future turned to " + turned);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "kc_ep_clip_view_fade")
    public static void theClipFadesAndItsFilterComesAndGoes(GameTestHelper helper) {
        int length = 40;
        check(helper, EpitaphClipView.fade(-1.0F, length), 0.0F, "the fade before the clip");
        check(helper, EpitaphClipView.fade(0.0F, length), 1.0F, "the fade at the clip's start");
        check(helper, EpitaphClipView.fade(35.0F, length), 1.0F, "the fade five ticks before the end");
        check(helper, EpitaphClipView.fade(37.5F, length), 0.5F, "the fade halfway through the fade-out");
        check(helper, EpitaphClipView.fade(40.0F, length), 0.0F, "the fade at the end");
        check(helper, EpitaphClipView.filterAlpha(0.0F, length), 0.0F, "the filter at the start");
        check(helper, EpitaphClipView.filterAlpha(2.0F, length), EpitaphClipView.FILTER_ALPHA * 0.5F, "the filter halfway in");
        check(helper, EpitaphClipView.filterAlpha(20.0F, length), EpitaphClipView.FILTER_ALPHA, "the filter in the middle");
        check(helper, EpitaphClipView.filterAlpha(37.5F, length), EpitaphClipView.FILTER_ALPHA * 0.5F, "the filter halfway out");
        check(helper, EpitaphClipView.filterAlpha(41.0F, length), 0.0F, "the filter after the clip");
        helper.assertTrue(EpitaphClipView.FILTER_RGB == 0xDC143C, "The filter is not crimson: " + Integer.toHexString(EpitaphClipView.FILTER_RGB));
        helper.assertTrue("5.0".equals(EpitaphClipView.countdown(100, 0.0F)) && "2.5".equals(EpitaphClipView.countdown(100, 50.0F))
                        && EpitaphClipView.countdown(100, 100.0F) == null,
                "The countdown reads " + EpitaphClipView.countdown(100, 0.0F) + ", " + EpitaphClipView.countdown(100, 50.0F) + " and "
                        + EpitaphClipView.countdown(100, 100.0F));
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "kc_ep_clip_view_opacity")
    public static void theOverlayFollowsTheOpacitySetting(GameTestHelper helper) {
        int setting = KingCrimsonClientConfig.epitaphClipOpacity();
        helper.assertTrue(setting == 35, "The clip's opacity is " + setting + " % by default, not 35");
        check(helper, EpitaphClipView.overlayAlpha(setting, 10.0F, 40), 0.35F, "the overlay at the default");
        check(helper, EpitaphClipView.overlayAlpha(80, 10.0F, 40), 0.80F, "the overlay at 80 %");
        check(helper, EpitaphClipView.overlayAlpha(80, 37.5F, 40), 0.40F, "the overlay at 80 % halfway out");
        check(helper, EpitaphClipView.overlayAlpha(5, 10.0F, 40), 0.10F, "the overlay below the least");
        check(helper, EpitaphClipView.overlayAlpha(150, 10.0F, 40), 1.00F, "the overlay above the most");
        // The light around the red bodies does not sink with them: whole at the default already, and never more than whole.
        check(helper, EpitaphClipView.haloStrength(setting, 10.0F, 40), 1.0F, "the halo at the default");
        check(helper, EpitaphClipView.haloStrength(100, 10.0F, 40), 1.0F, "the halo at 100 %");
        check(helper, EpitaphClipView.haloStrength(14, 10.0F, 40), 0.4F, "the halo at 14 %");
        check(helper, EpitaphClipView.haloStrength(setting, 37.5F, 40), 0.5F, "the halo at the default halfway out");
        check(helper, EpitaphClipView.haloStrength(setting, -1.0F, 40), 0.0F, "the halo before the first frame");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "kc_ep_clip_view_near")
    public static void onlyFacesOverTheCameraAreNear(GameTestHelper helper) {
        helper.assertTrue(PhantomNearCamera.blocksView(quad(0.5F, -0.2F, 0.3F, 0.1F)), "A face half a block ahead is not over the camera");
        helper.assertTrue(!PhantomNearCamera.blocksView(quad(0.0F, 0.0F, 0.95F, 0.1F)), "A face 0.95 blocks away is over the camera");
        helper.assertTrue(!PhantomNearCamera.blocksView(quad(0.0F, -1.6F, 0.6F, 0.2F)), "The legs below the camera are over it");
        // By the middle of the face: a wide face around the camera is over it, whatever its corners.
        helper.assertTrue(PhantomNearCamera.blocksView(quad(0.3F, 0.0F, 0.0F, 2.0F)), "A wide face about the camera is not over it");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "kc_ep_clip_view_hidden")
    public static void aPhantomTheBlocksHideIsNotDrawn(GameTestHelper helper) {
        // The template's floor is under y 2: the eye and the phantom stand on it.
        Vec3 eye = helper.absoluteVec(new Vec3(1.5D, 3.6D, 1.5D));
        Vec3 feet = helper.absoluteVec(new Vec3(6.5D, 2.0D, 1.5D));
        AABB body = new AABB(feet.x - 0.3D, feet.y, feet.z - 0.3D, feet.x + 0.3D, feet.y + 1.8D, feet.z + 0.3D);
        var level = helper.getLevel();
        clearSpace(helper);
        helper.assertTrue(EpitaphClipView.seen(level, eye, body), "A phantom in the open is hidden");
        // A wall to the knees: its head is still seen.
        helper.setBlock(new BlockPos(4, 2, 1), Blocks.STONE);
        helper.assertTrue(EpitaphClipView.seen(level, eye, body), "A phantom with its head over a low wall is hidden");
        for (int y = 2; y <= 5; y++) {
            helper.setBlock(new BlockPos(4, y, 1), Blocks.STONE);
        }
        helper.assertTrue(!EpitaphClipView.seen(level, eye, body), "A phantom behind a whole wall is seen");
        clearSpace(helper);
        helper.succeed();
    }

    // The ground around a test is not open air: a floor under y 2 and air above it, also once the test is done.
    private static void clearSpace(GameTestHelper helper) {
        for (int x = -1; x <= 8; x++) {
            for (int z = -1; z <= 3; z++) {
                helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
                for (int y = 2; y <= 7; y++) {
                    helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
                }
            }
        }
    }

    // FE-03: the last frame, applied in the tick that makes the age L, is shown through that tick.
    @GameTest(template = "empty", batch = "kc_ep_clip_view_last")
    public static void theLastFrameIsShownForItsWholeTick(GameTestHelper helper) {
        int length = 40;
        helper.assertTrue(!EpitaphClipView.played(length, length) && EpitaphClipView.played(length + 1, length),
                "The clip counts as played at age " + length + ": " + EpitaphClipView.played(length, length) + ", at " + (length + 1)
                        + ": " + EpitaphClipView.played(length + 1, length));
        float last = EpitaphClipView.playbackTime(length, 0.5F);
        helper.assertTrue(last == length - 0.5F && EpitaphClipView.overlayAlpha(35, last, length) > 0.0F,
                "The last frame halfway through its tick is shown at time " + last + " with opacity "
                        + EpitaphClipView.overlayAlpha(35, last, length));
        check(helper, EpitaphClipView.overlayAlpha(35, EpitaphClipView.playbackTime(0, 0.9F), length), 0.0F,
                "the overlay before the first frame");
        helper.assertTrue(EpitaphClipView.overlayAlpha(35, EpitaphClipView.playbackTime(1, 0.0F), length) > 0.0F,
                "The first frame is not shown in the tick it was applied");
        helper.succeed();
    }

    // FE-06: the countdown goes from 0.1 to nothing, never to 0.0.
    @GameTest(template = "empty", batch = "kc_ep_clip_view_zero")
    public static void theCountdownNeverReadsZero(GameTestHelper helper) {
        for (int step = 0; step <= 2000; step++) {
            float age = step * 0.05F;
            String shown = EpitaphClipView.countdown(100, age);
            helper.assertTrue(!"0.0".equals(shown), "The countdown read 0.0 at age " + age);
        }
        helper.assertTrue("0.1".equals(EpitaphClipView.countdown(100, 99.0F)) && EpitaphClipView.countdown(100, 99.2F) == null,
                "The last tenth reads " + EpitaphClipView.countdown(100, 99.0F) + ", then " + EpitaphClipView.countdown(100, 99.2F));
        helper.succeed();
    }

    // FE-04: the cheap test before a phantom is drawn.
    @GameTest(template = "empty", batch = "kc_ep_clip_view_front")
    public static void onlyPhantomsBeforeTheEyeAreDrawn(GameTestHelper helper) {
        Vec3 eye = new Vec3(0.0D, 64.0D, 0.0D);
        Vec3 look = new Vec3(0.0D, 0.0D, 1.0D);
        helper.assertTrue(EpitaphClipView.inFront(eye, look, box(0.0D, 63.0D, 5.0D), 96.0D), "A phantom ahead is left out");
        helper.assertTrue(!EpitaphClipView.inFront(eye, look, box(0.0D, 63.0D, -5.0D), 96.0D), "A phantom behind is drawn");
        helper.assertTrue(EpitaphClipView.inFront(eye, look, box(1.0D, 63.0D, -0.4D), 96.0D),
                "A phantom beside the eye, reaching before it, is left out");
        helper.assertTrue(!EpitaphClipView.inFront(eye, look, box(0.0D, 63.0D, 200.0D), 96.0D), "A phantom beyond the view distance is drawn");
        helper.succeed();
    }

    // FE-07: quads are split four by four, any other topology passes whole, what is left at the end goes to the look.
    @GameTest(template = "empty", batch = "kc_ep_clip_view_router")
    public static void onlyQuadsAreSplitAndNothingIsLost(GameTestHelper helper) {
        PhantomNearCamera.QuadRouter quads = new PhantomNearCamera.QuadRouter(true);
        float[] near = quad(0.2F, 0.0F, 0.3F, 0.1F);
        PhantomNearCamera.Route route = null;
        for (int i = 0; i < 4; i++) {
            route = quads.vertex(near[i * 3], near[i * 3 + 1], near[i * 3 + 2]);
            helper.assertTrue(i == 3 || route == PhantomNearCamera.Route.PENDING, "Vertex " + i + " of a quad was routed alone: " + route);
        }
        helper.assertTrue(route == PhantomNearCamera.Route.NEAR, "A quad over the camera went " + route);
        float[] far = quad(0.0F, 0.0F, 3.0F, 0.1F);
        for (int i = 0; i < 4; i++) {
            route = quads.vertex(far[i * 3], far[i * 3 + 1], far[i * 3 + 2]);
        }
        helper.assertTrue(route == PhantomNearCamera.Route.FAR, "A quad far from the camera went " + route);
        quads.vertex(0.0F, 0.0F, 0.1F);
        quads.vertex(0.0F, 0.1F, 0.1F);
        helper.assertTrue(quads.finish() == 2 && quads.finish() == 0, "The two vertices left at the end were not given back once");
        PhantomNearCamera.QuadRouter triangles = new PhantomNearCamera.QuadRouter(false);
        for (int i = 0; i < 5; i++) {
            helper.assertTrue(triangles.vertex(0.0F, 0.0F, 0.1F) == PhantomNearCamera.Route.FAR,
                    "A vertex of another topology was held or split");
        }
        helper.assertTrue(triangles.finish() == 0, "Another topology held vertices");
        helper.succeed();
    }

    private static AABB box(double x, double y, double z) {
        return new AABB(x - 0.3D, y, z - 0.3D, x + 0.3D, y + 1.8D, z + 0.3D);
    }

    private static void check(GameTestHelper helper, float actual, float expected, String what) {
        helper.assertTrue(Math.abs(actual - expected) < 1.0E-5F, what + " is " + actual + ", not " + expected);
    }

    // A square face about (x, y, z), half as wide as given, camera-relative.
    private static float[] quad(float x, float y, float z, float half) {
        return new float[] { x - half, y - half, z, x + half, y - half, z, x + half, y + half, z, x - half, y + half, z };
    }
}
