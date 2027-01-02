package rotp.addons.twoh.client.canonfx.bend;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.canonfx.refvideo.RefSeeds;

/**
 * The show of a first mark without a client: one event's seed grows one crack, the same on every client and another for each
 * event; it is one thin crack through the point struck with one or two short shoots, and the shader reads it as it is; all is
 * over in time. The seeds are fixed ones, so every run checks the same cracks.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MarkShowGameTests {
    private static final int SEEDS = 200;
    /** The smallest, a player's, the largest. */
    private static final float[] SIZES = {0.55F, 1.0F, 2.8F};

    private MarkShowGameTests() {}

    private static long seed(int n) {
        return RefSeeds.mix(77, n);
    }

    private static MarkPaths.Sheet sheet(long seed, float size) {
        return new MarkPaths.Sheet(seed, MarkPaths.crack(seed, size));
    }

    @GameTest(template = "empty", batch = "twoh_mark_show")
    public static void oneSeedOneCrackAndEverySeedItsOwn(GameTestHelper helper) {
        Set<IntArrayList> seen = new HashSet<>();
        Set<Integer> ways = new HashSet<>();
        for (int n = 0; n < SEEDS; n++) {
            IntArrayList crack = IntArrayList.wrap(sheet(seed(n), 1.0F).texels);
            helper.assertTrue(crack.equals(IntArrayList.wrap(sheet(seed(n), 1.0F).texels)),
                    "seed " + n + ": the same seed must grow the same crack (every client)");
            seen.add(crack);
            ways.add((int) Math.floor(MarkPaths.crack(seed(n), 1.0F).getFirst().angle() / (Math.PI / 6.0)));
        }
        helper.assertValueEqual(seen.size(), SEEDS, "distinct cracks of " + SEEDS + " seeds");
        helper.assertValueEqual(ways.size(), 12, "twelfths of a turn the crack can run to");
        helper.succeed();
    }

    /** The owner, 2026-12-31: one thin black crack with one or two short side shoots. */
    @GameTest(template = "empty", batch = "twoh_mark_show")
    public static void itIsOneCrackWithOneOrTwoShoots(GameTestHelper helper) {
        boolean[] shootsSeen = new boolean[3];
        for (float size : SIZES) {
            for (int n = 0; n < SEEDS; n++) {
                String which = "seed " + n + ", size " + size + ": ";
                List<MarkPaths.Part> parts = MarkPaths.crack(seed(n), size);
                List<MarkPaths.Part> arms = parts.stream().filter(part -> part.begin() == 0.0F).toList();
                helper.assertValueEqual(arms.size(), 2, which + "sides of the crack at the point struck");
                double bend = Math.abs(Math.IEEEremainder(arms.get(1).angle() - arms.get(0).angle(), 2.0 * Math.PI));
                helper.assertTrue(bend > Math.PI * 0.6, which + "its two sides run the same way, " + bend + " apart");
                shootsSeen[parts.size() - arms.size()] = true;
                for (MarkPaths.Part part : parts) {
                    helper.assertTrue(part.begin() + part.length() <= 0.65F * size, which + "it runs to " + (part.begin() + part.length()));
                    helper.assertTrue(part.begin() == 0.0F ? part.aside()[0] == 0.0F : arms.stream().anyMatch(host ->
                            host.angle() == part.angle() && part.begin() < host.length() && part.length() < 0.35F * host.length()
                                    && Math.abs(host.asideAt(part.begin()) - part.aside()[0]) < 1.0E-5F),
                            which + "a part begins off the point struck and off the crack, or a shoot is not short");
                }
            }
        }
        helper.assertTrue(!shootsSeen[0] && shootsSeen[1] && shootsSeen[2], "a crack has one shoot or two");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_mark_show")
    public static void theShaderReadsItAsItIs(GameTestHelper helper) {
        for (float size : SIZES) {
            for (int n = 0; n < SEEDS; n++) {
                List<MarkPaths.Part> parts = MarkPaths.crack(seed(n), size);
                MarkPaths.Sheet sheet = new MarkPaths.Sheet(seed(n), parts);
                helper.assertTrue(parts.size() <= MarkPaths.MOST_PARTS, "seed " + n + ": " + parts.size() + " parts");
                for (int k = 0; k < parts.size(); k++) {
                    MarkPaths.Part part = parts.get(k);
                    String which = "seed " + n + ", size " + size + ", part " + k + ": ";
                    int corners = part.along().length;
                    helper.assertTrue(corners < MarkPaths.MOST_POINTS && part.along()[corners - 1] >= part.length(),
                            which + "its " + corners + " corners end at " + part.along()[corners - 1] + " of " + part.length());
                    same(helper, which + "angle", first(sheet, 2 * k, 0), part.angle());
                    same(helper, which + "begin", second(sheet, 2 * k, 0), part.begin());
                    same(helper, which + "length", first(sheet, 2 * k, 1), part.length());
                    same(helper, which + "thickness", second(sheet, 2 * k, 1), part.thickness());
                    same(helper, which + "host", first(sheet, 2 * k, 2), part.host());
                    same(helper, which + "widest", second(sheet, 2 * k, 2), part.widest());
                    // as bend_crack.glsl has it
                    helper.assertValueEqual((int) (first(sheet, 2 * k, 3) * 8.0F + 0.5F), corners, which + "corners read");
                    for (int corner = 0; corner < corners; corner++) {
                        same(helper, which + "along " + corner, first(sheet, 2 * k, 4 + corner), part.along()[corner]);
                        same(helper, which + "aside " + corner, second(sheet, 2 * k, 4 + corner), part.aside()[corner]);
                    }
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_mark_show")
    public static void itOpensAtOnceAndClosesFromTheTips(GameTestHelper helper) {
        for (int n = 0; n < 40; n++) {
            float open = farthest(seed(n), 0.15F);
            float closing = farthest(seed(n), 0.60F);
            helper.assertTrue(open > 0.40F && closing > 0.0F && closing < 0.8F * open && farthest(seed(n), MarkShow.SECONDS) == 0.0F,
                    "seed " + n + ": the crack reaches " + open + " at 0.15 s and " + closing + " at 0.60 s, or it stays");
        }
        helper.succeed();
    }

    /** The owner, 2026-12-31: at its height at 0.15 s, calmly back, clean at 0.85; the arc from 0 to 0.12 s. */
    @GameTest(template = "empty", batch = "twoh_mark_show")
    public static void theShowIsOverInTime(GameTestHelper helper) {
        helper.assertTrue(MarkShow.strength(0.0F) == 0.0F && MarkShow.strength(0.12F) == 1.0F && MarkShow.strength(0.15F) == 1.0F
                && MarkShow.strength(0.25F) == 1.0F, "the colours are not at their height by 0.12 s, or not until 0.25");
        for (int hundredth = 25; hundredth < 87; hundredth++) {
            helper.assertTrue(MarkShow.strength((hundredth + 1) / 100.0F) < MarkShow.strength(hundredth / 100.0F),
                    "they do not come back steadily at 0." + hundredth + " s");
        }
        helper.assertTrue(MarkShow.strength(0.60F) > 0.25F && MarkShow.strength(0.85F) < 0.01F && MarkShow.opened(0.85F) < 0.01F,
                "they come back at a jump, or are not clean at 0.85 s");
        helper.assertTrue(MarkShow.spark(0.04F) == 1.0F && MarkShow.spark(0.12F) == 0.0F, "the arc is not there from 0 to 0.12 s");
        helper.assertTrue(MarkShow.ink(0.02F) == 0.0F && MarkShow.ink(0.05F) > 0.5F && MarkShow.ink(0.10F) == 1.0F
                && MarkShow.ink(0.24F) > 0.0F && MarkShow.ink(0.26F) == 0.0F, "the shred at the fist is not there from 0.05 to 0.25 s");
        helper.assertTrue(Math.abs(MarkShow.bodySize(0.6, 1.8) - 1.0F) < 1.0E-4F && MarkShow.bodySize(0.4, 0.4) == 0.55F
                && MarkShow.bodySize(4.0, 4.0) == 2.8F, "a body's size");
        helper.succeed();
    }

    /** How far the crack reaches on a flat face, in blocks, for a player's body. */
    private static float farthest(long seed, float seconds) {
        List<MarkPaths.Part> parts = MarkPaths.crack(seed, 1.0F);
        int cells = 100;
        float farthest = 0.0F;
        for (int i = -cells; i < cells; i++) {
            for (int j = -cells; j < cells; j++) {
                float x = (i + 0.5F) / cells;
                float y = (j + 0.5F) / cells;
                float off = (float) Math.hypot(x, y);
                if (off > farthest && MarkPaths.light(parts, seed, off, off, (float) Math.atan2(y, x), seconds, 0.006F) < 0.6F) {
                    farthest = off;
                }
            }
        }
        return farthest;
    }

    private static float first(MarkPaths.Sheet sheet, int row, int column) {
        int texel = sheet.texels[row * MarkPaths.Sheet.WIDTH + column];
        return MarkPaths.Sheet.value(texel & 0xFF, texel >> 8 & 0xFF);
    }

    private static float second(MarkPaths.Sheet sheet, int row, int column) {
        int texel = sheet.texels[row * MarkPaths.Sheet.WIDTH + column];
        return MarkPaths.Sheet.value(texel >> 16 & 0xFF, texel >>> 24);
    }

    /** To a quarter of a thousandth of a block. */
    private static void same(GameTestHelper helper, String what, float read, float written) {
        helper.assertTrue(Math.abs(read - written) < 2.5E-4F, what + " is read as " + read + " and not as " + written);
    }
}
