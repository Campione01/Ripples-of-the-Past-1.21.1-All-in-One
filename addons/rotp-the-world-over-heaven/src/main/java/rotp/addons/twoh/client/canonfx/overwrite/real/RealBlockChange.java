package rotp.addons.twoh.client.canonfx.overwrite.real;

import rotp.addons.twoh.client.canonfx.CanonRandom;
import rotp.addons.twoh.client.canonfx.bolt.real.ElectricSink;

/**
 * A block that is written, whatever becomes of it: a front of violet black runs over it from the side it is seen from
 * (ow_dark.fsh), and off its open faces goes a breath of the old block's dust, drawn here. The same for a thing that is not
 * alive and is taken away. Pure, as {@link RealHealing}.
 */
public final class RealBlockChange {
    /** How long the front and the dust last. */
    public static final float TICKS = 10.0F;
    static final int DUST_COUNT = 12;
    /** Drag of the dust, per tick. */
    private static final double DRAG = 0.86;

    private RealBlockChange() {}

    /**
     * The box the front runs over, at one moment. Positions in the world, lengths in blocks.
     *
     * @param x        its lowest corner
     * @param open     which faces have air before them: down, up, north, south, west, east
     * @param oldColour what it was before, linear, as bright as it is
     * @param age      ticks since the write, with the partial tick
     */
    public record Change(double x, double y, double z, double sizeX, double sizeY, double sizeZ, boolean[] open, float[] oldColour,
                  long seed, float age) {
        float phase() {
            return (float) (Math.floorMod(seed * 7919L + 104729L, 9973L) / 9973.0);
        }
    }

    static void dust(ElectricSink out, Change change, int count) {
        double[] size = {change.sizeX(), change.sizeY(), change.sizeZ()};
        for (int i = 0; i < count; i++) {
            CanonRandom random = new CanonRandom(change.seed() * 6151L + i * 104729L + 37L);
            // it leaves with the glint of every other write's dust, and is then seen in the old block's own colour
            float[] hot = WriteHues.VIOLET;
            float born = 0.4F + 3.6F * random.f();
            float life = 4.5F + 1.3F * random.f();
            float age = change.age() - born;
            float k = age / life;
            int face = openFace(change.open(), random.f());
            if (age < 0.0F || k >= 1.0F || face < 0) {
                continue;
            }
            int axis = face < 2 ? 1 : face < 4 ? 2 : 0;
            double out1 = face % 2 == 0 ? -1.0 : 1.0;
            double run = (1.0 - Math.pow(DRAG, age)) / (1.0 - DRAG);
            double[] p = {random.f() * size[0], random.f() * size[1], random.f() * size[2]};
            p[axis] = (out1 < 0.0 ? -0.02 : size[axis] + 0.02) + out1 * (0.015 + 0.02 * random.f()) * run;
            p[1] += (0.02 + 0.03 * random.f()) * run;
            p[0] += RealHealing.curl(p[0], p[1], random.f() * 9.0F, age) * 0.5 * k;
            p[2] += RealHealing.curl(p[2], p[1], random.f() * 9.0F + 13.0F, age) * 0.5 * k;
            float radius = 0.010F + 0.008F * random.f();
            float turned = 6.28F * random.f() + 0.3F * age;
            float left = RealHealing.smooth(age / 0.8F) * (1.0F - RealHealing.smooth((k - 0.4F) / 0.6F));
            double x = change.x() + p[0];
            double y = change.y() + p[1];
            double z = change.z() + p[2];
            float[] c = change.oldColour();
            out.flake(x, y, z, radius, turned, c[0], c[1], c[2], 0.75F * left, 0.02F, true);
            out.flakeGlow(x, y, z, radius * 0.9F, turned, hot[0], hot[1], hot[2],
                    RealHealing.GLINT * RealHealing.smooth(age / 0.5F) * (float) Math.exp(-age / 1.8));
        }
    }

    private static int openFace(boolean[] open, float pick) {
        int n = 0;
        for (boolean is : open) {
            n += is ? 1 : 0;
        }
        int left = (int) (pick * n);
        for (int face = 0; face < open.length; face++) {
            if (open[face] && left-- == 0) {
                return face;
            }
        }
        return -1;
    }
}
