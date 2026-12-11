package rotp.addons.twoh.client.canonfx.refvideo;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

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
}
