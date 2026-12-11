package rotp.addons.twoh.client.env;

import java.util.ArrayList;
import java.util.List;

/**
 * The faint hint of a gravity rule (ADDENDUM-52 section 3; the prototype's env_zone.gravity_motes), pure: motes over the
 * ground in the rule's columns near the camera, anchored to the world's blocks (a column holds one by a hash), each on a
 * life cycle of its own. No gravity: they hover 0.2-2.2 blocks up, rising 0.06 block/s, drifting and bobbing. Low (g < 1):
 * they rise a little and settle (0.35 g block/s). Strong (g > 1): they fall from 0.6-2 blocks at 0.6 g block/s, slow
 * enough to be seen falling, then the dust lies in a layer under 0.08 / sqrt(g) block, sliding outward.
 */
public final class EnvGravity {
    public static final int RADIUS = 10;
    public static final float DENSITY = 0.45F;

    /** A mote: where, its vertical speed, its size (blocks), kind 0 a mote, 1 pressed dust lying flat, its opacity. */
    public record Mote(double x, double y, double z, float vy, float size, int kind, float alpha) {}

    /** The top of the ground in a block column. */
    public interface Ground {
        double at(int x, int z);
    }

    private EnvGravity() {}

    /** The prototype's column hash (32-bit), 0..1. */
    public static double hash(int ix, int iz, int seed) {
        int v = ix * 374761393 + iz * 668265263 + seed * 2147483647;
        v = (v ^ (v >>> 13)) * 1274126177;
        return ((v ^ (v >>> 16)) & 0xFFFFFF) / (double) (1 << 24);
    }

    /** The motes of one rule around the camera at (camX, camZ); {@code t} in seconds, {@code weight} its presence. */
    public static List<Mote> motes(EnvZone zone, double camX, double camZ, double t, Ground ground, float weight) {
        List<Mote> out = new ArrayList<>();
        float g = zone.gravity();
        int cx = (int) Math.floor(camX);
        int cz = (int) Math.floor(camZ);
        for (int z = cz - RADIUS; z <= cz + RADIUS; z++) {
            for (int x = cx - RADIUS; x <= cx + RADIUS; x++) {
                if (hash(x, z, 11) > DENSITY) {
                    continue;
                }
                double bx = x + hash(x, z, 12);
                double bz = z + hash(x, z, 13);
                double depth = zone.depthIn(bx, bz);
                if (depth <= 0.0) {
                    continue;
                }
                double gy = ground.at(x, z);
                double edge = Math.min(1.0, depth);
                double life = 3.0 + 3.0 * hash(x, z, 14);
                double ph = frac(t / life + hash(x, z, 15));
                double env = Math.sin(ph * Math.PI);
                double sz = 0.045 + 0.045 * hash(x, z, 16);
                double a0 = 0.95 * env * edge * weight;
                if (g <= 0.01F) {
                    double h0 = 0.2 + 2.0 * hash(x, z, 17);
                    double y = gy + h0 + 0.06 * ph * life + 0.08 * Math.sin(2.0 * Math.PI * (t / 2.3 + hash(x, z, 18)));
                    double dx = 0.25 * Math.sin(2.0 * Math.PI * (t / 5.1 + hash(x, z, 19)));
                    double dz = 0.25 * Math.cos(2.0 * Math.PI * (t / 6.3 + hash(x, z, 20)));
                    out.add(new Mote(bx + dx, y, bz + dz, 0.06F, (float) sz, 0, (float) a0));
                } else if (g < 1.0F) {
                    double h0 = 0.3 + 1.2 * hash(x, z, 17);
                    double y = gy + Math.max(0.0, h0 + 0.25 * Math.sin(ph * Math.PI) - 0.35 * g * ph * life);
                    double dx = 0.15 * Math.sin(2.0 * Math.PI * (t / 4.7 + hash(x, z, 19)));
                    out.add(new Mote(bx + dx, y, bz, -0.35F * g, (float) sz, 0, (float) (a0 * (y > gy + 0.02 ? 1.0 : 0.3))));
                } else {
                    double h0 = 0.6 + 1.4 * hash(x, z, 17);
                    double fall = 0.6 * g;
                    double ft = h0 / fall / life;
                    if (ph < ft) {
                        double y = gy + h0 - fall * ph * life;
                        double aFall = 0.95 * edge * weight * Math.min(1.0, ph / (0.25 * ft));
                        out.add(new Mote(bx, y, bz, (float) -fall, (float) (sz * 0.8), 0, (float) aFall));
                    }
                    double lay = 0.08 / Math.sqrt(g);
                    double spread = Math.min(1.0, Math.max(0.0, (ph - ft) / Math.max(1.0e-6, 1.0 - ft)));
                    double ang = 2.0 * Math.PI * hash(x, z, 21);
                    for (int j = 0; j < 3; j++) {
                        double aj = ang + j * 2.1;
                        double r = 0.1 + 0.6 * spread * (0.6 + 0.4 * hash(x, z, 22 + j));
                        out.add(new Mote(bx + r * Math.cos(aj), gy + lay * hash(x, z, 25 + j), bz + r * Math.sin(aj), 0.0F,
                                (float) (sz * 1.1), 1, (float) (0.75 * edge * weight * Math.pow(1.0 - spread, 0.7))));
                    }
                }
            }
        }
        return out;
    }

    static double frac(double v) {
        return v - Math.floor(v);
    }
}
