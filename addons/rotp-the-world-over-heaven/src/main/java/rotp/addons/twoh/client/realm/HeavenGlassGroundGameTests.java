package rotp.addons.twoh.client.realm;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

/**
 * TW-REALM-2 (R773f2: in the Heaven dimension's copied village every dirt path was a dark, star-lit groove): the realm's
 * glass pass veils what lies under the floor plane, and the ground a player stands on is not all in the plane, so the
 * tops a hair under it were veiled with the buried ground. A first fix weighed every surface by its depth alone and so also
 * cleared the sides: the top half block of every wall (a pit, a step, the rim of the copy) showed bare. {@link
 * HeavenGlassGround#weight} is how much of the glass a surface gets by its depth under the plane and by whether it is a
 * top or a side, and {@link HeavenGlassGround#isTop} how the shader tells them apart, as heaven_paint.fsh does
 * (TwohSourceContract holds the two equal). The arithmetic is tested here; the shader's picture is the REVERIFY row.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HeavenGlassGroundGameTests {
    /** The depth under the plane of the tops a player stands on, as the block shapes put them. */
    private static final float PATH_OR_FARMLAND = 1.0F / 16.0F;
    private static final float SOUL_SAND_OR_MUD = 2.0F / 16.0F;
    private static final float BOTTOM_SLAB = 0.5F;
    /**
     * What the height of a surface far from the camera is off by, from the depth buffer: half a pixel of a shader pack's
     * TAA jitter on a 1080-line picture at a 70 degree field is 0.039 blocks 60 blocks away, and the 24-bit depth rounding
     * (a step of z^2 / (near 2^24) along the ray, which falls 1.62 blocks over z) adds 0.0005 at 512 blocks from a
     * standing eye. The margin of {@link HeavenGlassGround#CLEAR} over the slab (0.05) must hold both.
     */
    private static final float POSITION_ERROR = 60.0F * (float) Math.tan(Math.toRadians(35.0)) / 1080.0F
            + 512.0F * 1.62F / (2.0F * 0.05F * (1 << 24));
    private static final float EPSILON = 1.0E-5F;

    private HeavenGlassGroundGameTests() {}

    @GameTest(template = "empty", batch = "twoh_glass_ground")
    public static void theGroundAPlayerStandsOnIsNotVeiled(GameTestHelper helper) {
        float[] tops = {0.0F, PATH_OR_FARMLAND, SOUL_SAND_OR_MUD, BOTTOM_SLAB};
        String[] names = {"the plane", "a dirt path or farmland", "soul sand or mud", "a bottom slab"};
        for (int i = 0; i < tops.length; i++) {
            float weight = HeavenGlassGround.weight(tops[i], true);
            helper.assertTrue(weight == 0.0F, names[i] + " got " + weight + " of the glass; it is the ground, not buried");
            float far = HeavenGlassGround.weight(tops[i] + POSITION_ERROR, true);
            helper.assertTrue(far == 0.0F, names[i] + " far away (height off by " + POSITION_ERROR + ") got " + far
                    + " of the glass");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_glass_ground")
    public static void theBuriedGroundKeepsTheWholeGlass(GameTestHelper helper) {
        for (float depth : new float[] {0.9F, 1.0F, 1.5F, 2.0F, 4.0F, 64.0F}) {
            for (boolean top : new boolean[] {true, false}) {
                float weight = HeavenGlassGround.weight(depth, top);
                helper.assertTrue(weight == 1.0F, (top ? "a top " : "a side ") + depth + " blocks under the plane got "
                        + weight + " of the glass; it is buried and keeps all of it");
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_glass_ground")
    public static void theGlassFadesInOnATopAsASmoothstep(GameTestHelper helper) {
        float clear = HeavenGlassGround.CLEAR;
        float ramp = HeavenGlassGround.RAMP;
        float[] at = {0.25F, 0.5F, 0.75F};
        float[] expected = {0.15625F, 0.5F, 0.84375F};
        for (int i = 0; i < at.length; i++) {
            float weight = HeavenGlassGround.weight(clear + at[i] * ramp, true);
            helper.assertTrue(Math.abs(weight - expected[i]) < EPSILON, at[i] + " of the way down the ramp must weigh "
                    + expected[i] + ", got " + weight);
        }
        float last = 0.0F;
        for (int step = 0; step <= 600; step++) {
            float weight = HeavenGlassGround.weight(step * 0.005F, true);
            helper.assertTrue(weight >= last - EPSILON, "the weight fell at depth " + step * 0.005F + ": " + last + " to "
                    + weight);
            helper.assertTrue(weight - last < 0.03F, "the weight jumped at depth " + step * 0.005F + ": " + last + " to "
                    + weight);
            last = weight;
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_glass_ground")
    public static void aWallKeepsItsGlassFromJustUnderThePlane(GameTestHelper helper) {
        for (float depth : new float[] {0.2F, 0.25F, 0.3F, 0.5F, 0.55F, 0.7F, 1.0F, 3.0F}) {
            float weight = HeavenGlassGround.weight(depth, false);
            helper.assertTrue(weight == 1.0F, "a wall " + depth + " blocks under the plane got " + weight
                    + " of the glass; only the first " + HeavenGlassGround.SIDE_RAMP + " of a side is covered gradually");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_glass_ground")
    public static void theEdgeOfAStepBesideTheGroundIsLetThroughAsASmoothstep(GameTestHelper helper) {
        helper.assertTrue(HeavenGlassGround.weight(0.0F, false) == 0.0F, "a side at the plane itself must get no glass");
        float edge = HeavenGlassGround.weight(PATH_OR_FARMLAND, false);
        helper.assertTrue(edge < 0.5F, "the 1/16 high edge of a dirt path got " + edge + " of the glass; it is lightly veiled");
        float ramp = HeavenGlassGround.SIDE_RAMP;
        float[] at = {0.25F, 0.5F, 0.75F};
        float[] expected = {0.15625F, 0.5F, 0.84375F};
        for (int i = 0; i < at.length; i++) {
            float weight = HeavenGlassGround.weight(at[i] * ramp, false);
            helper.assertTrue(Math.abs(weight - expected[i]) < EPSILON, at[i] + " of the way down a side's first part must "
                    + "weigh " + expected[i] + ", got " + weight);
        }
        float last = 0.0F;
        for (int step = 0; step <= 80; step++) {
            float weight = HeavenGlassGround.weight(step * 0.005F, false);
            helper.assertTrue(weight >= last - EPSILON, "the side's weight fell at depth " + step * 0.005F + ": " + last
                    + " to " + weight);
            helper.assertTrue(weight - last < 0.07F, "the side's weight jumped at depth " + step * 0.005F + ": " + last
                    + " to " + weight);
            last = weight;
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_glass_ground")
    public static void aTexelIsATopByTheLeanOfItsNormal(GameTestHelper helper) {
        float[][] tops = {{0.0F, 1.0F, 0.0F}, {0.0F, -1.0F, 0.0F}, {0.0F, 3.0F, 0.0F}, {0.5F, 0.866F, 0.0F},
                {0.7071F, 0.7071F, 0.0F}, {0.3F, 0.8F, 0.2F}, {1.0F, 1.0F, 0.0F}};
        for (float[] n : tops) {
            helper.assertTrue(HeavenGlassGround.isTop(n[0], n[1], n[2]), "the normal (" + n[0] + ", " + n[1] + ", " + n[2]
                    + ") leans at most 60 degrees from the vertical: it is a top");
        }
        float[][] sides = {{1.0F, 0.0F, 0.0F}, {0.0F, 0.0F, -1.0F}, {4.0F, 0.0F, 0.0F}, {0.7071F, 0.0F, 0.7071F},
                {0.966F, 0.259F, 0.0F}, {2.0F, 1.0F, 0.0F}};
        for (float[] n : sides) {
            helper.assertTrue(!HeavenGlassGround.isTop(n[0], n[1], n[2]), "the normal (" + n[0] + ", " + n[1] + ", " + n[2]
                    + ") leans more than 60 degrees from the vertical: it is a side");
        }
        helper.assertTrue(HeavenGlassGround.isTop(0.0F, 0.0F, 0.0F), "a texel with no normal is taken for the ground");
        helper.succeed();
    }
}
