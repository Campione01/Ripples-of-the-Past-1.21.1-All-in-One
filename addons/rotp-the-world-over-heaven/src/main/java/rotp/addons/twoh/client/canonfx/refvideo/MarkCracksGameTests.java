package rotp.addons.twoh.client.canonfx.refvideo;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import it.unimi.dsi.fastutil.longs.Long2IntLinkedOpenHashMap;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

/**
 * The first-mark cracks without a client (owner, 2026-12-17): one event's seed grows one fracture, the same on every
 * client and different for each event; its rays leave the touch at random angles and its forks turn and run by random
 * amounts, yet it stays a connected crack round the touch. The classic texels are pixel art (a dark gap with a lit lip,
 * so every stroke reads two texels wide); the timeline holds about 5 ticks and closes from the tips over 10; the
 * realistic lines taper from the impact and break by small kinks. The seeds are 400 fixed ones, so every run checks the
 * same fractures.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MarkCracksGameTests {
    private static final int SEEDS = 400;
    private static final double HOLD_END = MarkCracks.SPREAD + MarkCracks.HOLD;

    private MarkCracksGameTests() {}

    private static long seed(int n) {
        return RefSeeds.mix(77, n);
    }

    @GameTest(template = "empty", batch = "twoh_mark_cracks")
    public static void oneSeedOneFractureAndEverySeedItsOwn(GameTestHelper helper) {
        Set<List<MarkCracks.Crack>> seen = new HashSet<>();
        for (int n = 0; n < SEEDS; n++) {
            List<MarkCracks.Crack> cracks = MarkCracks.clusters(seed(n));
            helper.assertTrue(cracks.equals(MarkCracks.clusters(seed(n))),
                    "seed " + n + ": the same seed must grow the same fracture (every client)");
            seen.add(cracks);
        }
        helper.assertValueEqual(seen.size(), SEEDS, "distinct fractures of " + SEEDS + " seeds");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_mark_cracks")
    public static void raysLeaveAtRandomAnglesAndForksTurnAndRunByRandomAmounts(GameTestHelper helper) {
        int[] firstRay = new int[8];
        double gapSum = 0.0;
        double gapSquares = 0.0;
        int gaps = 0;
        List<Double> turns = new ArrayList<>();
        Set<Integer> forkLengths = new HashSet<>();
        for (int n = 0; n < SEEDS; n++) {
            MarkCracks.Crack centre = MarkCracks.clusters(seed(n)).getFirst();
            List<Double> angles = new ArrayList<>();
            List<MarkCracks.Texel> ray = null;
            for (int k = 0; k < centre.strokes().size(); k++) {
                List<MarkCracks.Texel> stroke = centre.strokes().get(k);
                MarkCracks.Texel from = stroke.getFirst();
                MarkCracks.Texel to = stroke.getLast();
                if (from.along() == 0.0) {
                    double a = Math.atan2(to.j(), to.i());
                    if (angles.isEmpty()) {
                        firstRay[(int) (((a + 2.0 * Math.PI) % (2.0 * Math.PI)) / (Math.PI / 4.0)) % 8]++;
                    }
                    angles.add(a);
                    ray = stroke;
                } else if (k < centre.strokes().size() - 1 && ray != null) {
                    // a fork (the last stroke is the ring crack): its turn off its ray's overall heading
                    double turn = Math.atan2(to.j() - from.j(), to.i() - from.i())
                            - Math.atan2(ray.getLast().j(), ray.getLast().i());
                    turns.add(Math.abs(Math.IEEEremainder(turn, 2.0 * Math.PI)));
                    forkLengths.add(stroke.size() - 1);
                }
            }
            helper.assertTrue(angles.size() == 3 || angles.size() == 4, "seed " + n + ": " + angles.size() + " rays");
            angles.sort(null);
            for (int k = 0; k < angles.size(); k++) {
                double next = k + 1 < angles.size() ? angles.get(k + 1) : angles.getFirst() + 2.0 * Math.PI;
                double share = (next - angles.get(k)) * angles.size() / (2.0 * Math.PI);
                gapSum += share;
                gapSquares += share * share;
                gaps++;
            }
        }
        // every way the growth can lose its randomness is reported, not only the first
        List<String> fixed = new ArrayList<>();
        for (int o = 0; o < 8; o++) {
            double part = firstRay[o] / (double) SEEDS;
            if (part < 0.06 || part > 0.2) {
                fixed.add("the first ray must leave in any direction: octant " + o + " has " + part + " of the fractures");
            }
        }
        double mean = gapSum / gaps;
        double spread = Math.sqrt(gapSquares / gaps - mean * mean);
        if (spread < 0.2) {
            fixed.add("the angles between the rays must vary, not split the circle evenly: spread " + spread);
        }
        double turnMean = turns.stream().mapToDouble(d -> d).average().orElse(0.0);
        double turnSpread = Math.sqrt(turns.stream().mapToDouble(d -> (d - turnMean) * (d - turnMean)).average()
                .orElse(0.0));
        if (turnSpread < 0.28) {
            fixed.add("the forks must turn off by random amounts: spread " + turnSpread);
        }
        if (forkLengths.size() < 5) {
            fixed.add("the forks must run random lengths: " + forkLengths);
        }
        helper.assertTrue(fixed.isEmpty(), String.join("; ", fixed));
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_mark_cracks")
    public static void theFractureStaysOneConnectedCrackRoundTheTouch(GameTestHelper helper) {
        for (int n = 0; n < SEEDS; n++) {
            List<MarkCracks.Crack> cracks = MarkCracks.clusters(seed(n));
            Set<Long> grown = new HashSet<>(Set.of(MarkCracks.pack(0, 0)));
            int texels = 0;
            for (MarkCracks.Crack c : cracks) {
                for (List<MarkCracks.Texel> stroke : c.strokes()) {
                    MarkCracks.Texel first = stroke.getFirst();
                    helper.assertTrue(grown.contains(MarkCracks.pack(first.i(), first.j())),
                            "seed " + n + ": a stroke starts off the fracture at " + first);
                    MarkCracks.Texel prev = null;
                    for (MarkCracks.Texel x : stroke) {
                        helper.assertTrue(prev == null || Math.abs(x.i() - prev.i()) <= 1 && Math.abs(x.j() - prev.j()) <= 1,
                                "seed " + n + ": a stroke jumps from " + prev + " to " + x);
                        helper.assertTrue(Math.hypot(x.i(), x.j()) <= 28.0,
                                "seed " + n + ": the fracture runs too far, to " + x);
                        grown.add(MarkCracks.pack(x.i(), x.j()));
                        prev = x;
                        texels++;
                    }
                }
            }
            helper.assertTrue(texels >= 40 && texels <= 140, "seed " + n + ": " + texels + " texels of crack");
            helper.assertTrue(cracks.size() == MarkCracks.CLUSTERS && cracks.getFirst().i() == 0
                    && cracks.getFirst().j() == 0, "seed " + n + ": the fracture must start at the touch");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_mark_cracks")
    public static void theCracksHoldAboutFiveTicksAndCloseFromTheTipsOverTen(GameTestHelper helper) {
        helper.assertTrue(MarkCracks.HOLD == 5.0F && MarkCracks.FADE == 10.0F && MarkCracks.TICKS == 23.0F,
                "the owner's timeline: spread 8, hold 5, fade 10 (23 ticks), not " + MarkCracks.SPREAD + "/"
                        + MarkCracks.HOLD + "/" + MarkCracks.FADE);
        for (int n = 0; n < 40; n++) {
            List<MarkCracks.Crack> cracks = MarkCracks.clusters(seed(n));
            Long2IntLinkedOpenHashMap whole = MarkCracks.texels(cracks, MarkCracks.SPREAD);
            for (double t = MarkCracks.SPREAD; t < HOLD_END; t += 0.5) {
                helper.assertTrue(MarkCracks.texels(cracks, t).equals(whole), "seed " + n + ": the fracture changes at "
                        + t + ", inside the hold");
            }
            Set<Long> before = cores(whole);
            for (double t = HOLD_END; t < MarkCracks.TICKS; t += 0.5) {
                Set<Long> now = cores(MarkCracks.texels(cracks, t));
                helper.assertTrue(before.containsAll(now), "seed " + n + ": a gap texel comes back at " + t);
                before = now;
            }
            double half = cores(MarkCracks.texels(cracks, HOLD_END + 0.5 * MarkCracks.FADE)).size()
                    / (double) cores(whole).size();
            helper.assertTrue(half >= 0.3 && half <= 0.9, "seed " + n + ": half way through the fade " + half
                    + " of the gap is left");
            helper.assertTrue(radius(MarkCracks.texels(cracks, HOLD_END + 0.8 * MarkCracks.FADE)) <= 0.5 * radius(whole),
                    "seed " + n + ": the tips must close first");
            helper.assertTrue(MarkCracks.texels(cracks, MarkCracks.TICKS).isEmpty()
                            && MarkCracks.lines(cracks, MarkCracks.TICKS).isEmpty()
                            && MarkCracks.impact(MarkCracks.TICKS) == 0.0 && MarkCracks.spark(2.0).isEmpty(),
                    "seed " + n + ": something is left when the effect ends");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_mark_cracks")
    public static void classicStrokesAreAGapWithALitLip(GameTestHelper helper) {
        Set<Integer> palette = Set.of(MarkCracks.CORE, MarkCracks.DEEP, MarkCracks.LIP, MarkCracks.LIP_DIM);
        Set<Integer> lit = Set.of(MarkCracks.CORE, MarkCracks.LIP, MarkCracks.LIP_DIM);
        int shaded = 0;
        for (int n = 0; n < 40; n++) {
            List<MarkCracks.Crack> cracks = MarkCracks.clusters(seed(n));
            for (double t = 0.0; t < MarkCracks.TICKS; t += 0.5) {
                Long2IntLinkedOpenHashMap texels = MarkCracks.texels(cracks, t);
                int deep = 0;
                for (var e : texels.long2IntEntrySet()) {
                    int colour = e.getIntValue();
                    helper.assertTrue(palette.contains(colour), "seed " + n + " t " + t + ": colour "
                            + Integer.toHexString(colour));
                    int i = MarkCracks.unpackI(e.getLongKey());
                    int j = MarkCracks.unpackJ(e.getLongKey());
                    if (colour == MarkCracks.CORE) {
                        helper.assertTrue(lit.contains(texels.getOrDefault(MarkCracks.pack(i + 1, j), -1))
                                        && lit.contains(texels.getOrDefault(MarkCracks.pack(i, j - 1), -1)),
                                "seed " + n + " t " + t + ": the gap at " + i + "," + j
                                        + " must have its lit lip (or more gap) right of it and below it");
                    }
                    deep += colour == MarkCracks.DEEP ? 1 : 0;
                    helper.assertTrue(t < HOLD_END + MarkCracks.DIM * MarkCracks.FADE
                                    ? colour != MarkCracks.LIP_DIM : colour != MarkCracks.LIP,
                            "seed " + n + " t " + t + ": the lip must dim once the crack is closing, and only then");
                }
                boolean impact = MarkCracks.closing(t) < 0.97;
                for (long key : new long[] {MarkCracks.pack(0, 0), MarkCracks.pack(-1, 0), MarkCracks.pack(0, 1),
                        MarkCracks.pack(-1, 1)}) {
                    helper.assertTrue(!impact || texels.get(key) == MarkCracks.CORE,
                            "seed " + n + " t " + t + ": the gap at the impact must be two texels across");
                }
                shaded += t == MarkCracks.SPREAD && deep >= 2 ? 1 : 0;
            }
        }
        // the wide gap's near wall shows in shadow unless other strokes' lips cover it (2 of these 40 fractures)
        helper.assertTrue(shaded >= 34, "the wide gap near the impact must show its wall in shadow: " + shaded + " of 40");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_mark_cracks")
    public static void realisticCracksTaperFromTheImpact(GameTestHelper helper) {
        for (int n = 0; n < 40; n++) {
            List<MarkCracks.Crack> cracks = MarkCracks.clusters(seed(n));
            List<MarkCracks.Line> lines = MarkCracks.lines(cracks, HOLD_END - 0.5);
            double far = 0.0;
            for (MarkCracks.Line l : lines) {
                helper.assertTrue(l.width() > 0.0 && l.width() <= MarkCracks.WIDTH_ROOT && l.light() > 0.0
                        && l.light() <= 1.0, "seed " + n + ": a line of width " + l.width() + " and light " + l.light());
                far = Math.max(far, mid(l));
            }
            double root = 0.0;
            double tip = 0.0;
            int roots = 0;
            int tips = 0;
            for (MarkCracks.Line l : lines) {
                if (mid(l) <= 3.0 / 16.0) {
                    root += l.width();
                    roots++;
                }
                if (mid(l) >= 0.8 * far) {
                    tip += l.width();
                    tips++;
                }
            }
            helper.assertTrue(roots > 0 && tips > 0 && root / roots >= 2.0 * (tip / tips),
                    "seed " + n + ": the crack must be at least twice as wide at the impact as at its tips");
            int open = lines.size();
            int closing = MarkCracks.lines(cracks, HOLD_END + 0.5 * MarkCracks.FADE).size();
            helper.assertTrue(closing < open, "seed " + n + ": the realistic cracks must close with the classic ones");
            double left = 0.0;
            for (MarkCracks.Line l : MarkCracks.lines(cracks, HOLD_END + 0.8 * MarkCracks.FADE)) {
                left = Math.max(left, mid(l));
            }
            helper.assertTrue(left <= 0.5 * far, "seed " + n + ": the realistic cracks must close from the tips");
        }
        helper.succeed();
    }

    /**
     * Coordinator, 2026-12-17: the realistic lines read as tubes of light. Every run between two corners bends at least
     * once by a small kink and still joins its corners, and its width varies along it: with the taper alone a crack
     * only narrows outward (measured offline over these seeds: 10 % of the joints widen by more than 3 %).
     */
    @GameTest(template = "empty", batch = "twoh_mark_cracks")
    public static void realisticRunsBreakLikeAFracture(GameTestHelper helper) {
        double px = 1.0 / 16.0;
        int joints = 0;
        int wider = 0;
        for (int n = 0; n < 40; n++) {
            List<MarkCracks.Crack> cracks = MarkCracks.clusters(seed(n));
            int pieces = 0;
            for (MarkCracks.Crack c : cracks) {
                for (List<MarkCracks.Texel> stroke : c.strokes()) {
                    MarkCracks.Texel a = null;
                    for (MarkCracks.Texel x : stroke) {
                        if (!x.node()) {
                            continue;
                        }
                        if (a != null) {
                            double[][] path = MarkCracks.kinked(a, x);
                            double[] pa = MarkCracks.corner(a);
                            double[] pb = MarkCracks.corner(x);
                            int last = path.length - 1;
                            helper.assertTrue(last >= 2 && path[0][0] == pa[0] && path[0][1] == pa[1]
                                    && path[last][0] == pb[0] && path[last][1] == pb[1],
                                    "seed " + n + ": a run must bend at least once and still join its corners");
                            double len = Math.hypot(pb[0] - pa[0], pb[1] - pa[1]);
                            double reach = Math.min(MarkCracks.KINK * px, MarkCracks.KINK_SHARE * len);
                            for (int m = 1; m < last; m++) {
                                double off = Math.abs((path[m][0] - pa[0]) * (pb[1] - pa[1])
                                        - (path[m][1] - pa[1]) * (pb[0] - pa[0])) / len;
                                helper.assertTrue(path[m][2] > path[m - 1][2] && off >= 0.3 * reach
                                        && off <= MarkCracks.KINK * px + 1.0e-9,
                                        "seed " + n + ": a bend " + off / px + " texels off its run");
                            }
                            for (double[] p : path) {
                                helper.assertTrue(Math.abs(p[3] - 1.0) <= MarkCracks.WIDTH_JITTER + 1.0e-9,
                                        "seed " + n + ": a width factor of " + p[3]);
                            }
                            pieces += last;
                        }
                        a = x;
                    }
                }
            }
            List<MarkCracks.Line> lines = MarkCracks.lines(cracks, HOLD_END - 0.5);
            helper.assertValueEqual(lines.size(), pieces, "seed " + n + ": realistic pieces while the fracture holds");
            for (int i = 0; i + 1 < lines.size(); i++) {
                MarkCracks.Line p = lines.get(i);
                MarkCracks.Line q = lines.get(i + 1);
                if (p.bx() == q.ax() && p.by() == q.ay()) {
                    joints++;
                    if (q.width() > 1.03 * p.width()) {
                        wider++;
                    }
                }
            }
        }
        helper.assertTrue(joints > 0 && wider >= 0.05 * joints, "Only " + wider + " of " + joints
                + " joints widen outward: the width does not vary along the runs");
        helper.succeed();
    }

    private static double mid(MarkCracks.Line l) {
        return Math.hypot(l.ax() + l.bx(), l.ay() + l.by()) / 2.0;
    }

    private static Set<Long> cores(Long2IntLinkedOpenHashMap texels) {
        Set<Long> out = new HashSet<>();
        for (var e : texels.long2IntEntrySet()) {
            if (e.getIntValue() == MarkCracks.CORE) {
                out.add(e.getLongKey());
            }
        }
        return out;
    }

    private static double radius(Long2IntLinkedOpenHashMap texels) {
        double r = 0.0;
        for (long key : cores(texels)) {
            r = Math.max(r, Math.hypot(MarkCracks.unpackI(key) + 0.5, MarkCracks.unpackJ(key) + 0.5));
        }
        return r;
    }
}
