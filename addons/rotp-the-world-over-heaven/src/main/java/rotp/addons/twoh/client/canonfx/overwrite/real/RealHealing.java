package rotp.addons.twoh.client.canonfx.overwrite.real;

import org.jetbrains.annotations.Nullable;

import rotp.addons.twoh.client.canonfx.CanonRandom;
import rotp.addons.twoh.client.canonfx.bolt.real.ElectricSink;

/**
 * The picture of every write on a body, first made for one that is made whole: the Stand's aura flares up on it
 * ({@link AuraFlare}, ow_dark.fsh), and in the flame rises a little dark dust with a violet glint, which is drawn here. Pure
 * functions of time into an {@link ElectricSink}, so that the tests can record them; times in ticks, lengths in blocks of a
 * player's body.
 */
final class RealHealing {
    static final float TICKS = 20.0F;
    /** Little of it: on grass more dark grains would be crumbs. */
    static final int DUST_COUNT = 4;
    static final int OWN_DUST_COUNT = 3;
    /** What a grain gives off as it leaves. */
    static final float GLINT = 0.9F;

    private RealHealing() {}

    /**
     * Dust that rises with the flame: it glints as it leaves the body and is then seen by the light of the place.
     *
     * @param eye the viewer's, in the world: what the body hides from it is left out
     */
    static void dust(ElectricSink out, WrittenBody body, @Nullable OwnView own, double[] eye, int count) {
        for (int i = 0; i < count; i++) {
            CanonRandom random = new CanonRandom(body.seed() * 6151L + i * 104729L + 11L);
            float born = 0.8F + 8.5F * random.f();
            float life = Math.min(7.5F + 3.5F * random.f(), TICKS - born);
            float age = body.age() - born;
            float k = age / life;
            if (age < 0.0F || k >= 1.0F) {
                continue;
            }
            float glow = body.strength() * GLINT * smooth(k / 0.2F) * (float) Math.pow(1.0 - k, 1.3);
            if (own != null) {
                ownMote(out, own, random, i, age * (0.010 + 0.008 * random.f()), 0.6F * glow, speck(k));
                continue;
            }
            float s = body.size();
            double angle = 2.0 * Math.PI * random.f();
            double from = 0.5 * body.width() + 0.06 * s;
            double radius = from + (0.75 * body.reach() - from) * random.f();
            double height = (0.08 + 0.57 * random.f()) * body.height() + (0.055 + 0.035 * random.f()) * s * age;
            double x = Math.cos(angle) * radius;
            double z = Math.sin(angle) * radius;
            double drift = 1.5 * s * k;
            x += curl(x / s, height / s, random.f() * 9.0F, age) * drift;
            z += curl(z / s, height / s, random.f() * 9.0F + 13.0F, age) * drift;
            double outside = Math.hypot(x, z) / body.reach();
            if (outside > 1.0) {
                x /= outside;
                z /= outside;
            }
            float size = (0.007F + 0.006F * random.f()) * Math.min(s, 1.35F);
            float turned = 6.28F * random.f() + 0.3F * age;
            float left = body.strength() * smooth(k / 0.2F) * (1.0F - smooth((k - 0.45F) / 0.55F));
            double y = body.y() + Math.min(height, body.top());
            if (body.hides(eye, body.x() + x, y, body.z() + z)) {
                continue;
            }
            float[] c = WriteHues.VIOLET;
            out.flake(body.x() + x, y, body.z() + z, size, turned, WriteHues.INK[0], WriteHues.INK[1], WriteHues.INK[2], 0.9F * left,
                    0.03F, true);
            out.flakeGlow(body.x() + x, y, body.z() + z, size * 0.9F, turned, c[0], c[1], c[2], glow);
        }
    }

    /** How dark a grain stands before one's own eyes, {@code k} of its life gone. */
    private static float speck(float k) {
        return 0.8F * smooth(k / 0.2F) * (1.0F - smooth((k - 0.5F) / 0.5F));
    }

    /** A round grain at the edge of the view: to either side and below, never near its middle; a dark speck with a glint. */
    private static void ownMote(ElectricSink out, OwnView own, CanonRandom random, int i, double risen, float glow, float dark) {
        double side = i % 2 == 0 ? 1.0 : -1.0;
        double across = side * (0.34 + 0.32 * random.f());
        double above = -0.52 + 0.55 * random.f() + risen;
        double[] p = own.at(across, above, 0.55 + 0.40 * random.f());
        if (dark > 0.0F) {
            out.flake(p[0], p[1], p[2], 0.004F, (float) (6.28 * (across + above)), WriteHues.INK[0], WriteHues.INK[1],
                    WriteHues.INK[2], dark, 0.01F, true);
        }
        out.glow(p[0], p[1], p[2], 0.003F + 0.003F * random.f(), WriteHues.VIOLET[0], WriteHues.VIOLET[1], WriteHues.VIOLET[2], glow);
    }

    /** How far a grain has wandered to one side, within 0.3 either way; {@code phase} is its own. */
    static double curl(double a, double y, double phase, float age) {
        return 0.2 * Math.sin(4.1 * y + 0.32 * age + phase) + 0.1 * Math.sin(7.3 * a + 0.21 * age + 1.7 * phase);
    }

    static float smooth(float x) {
        float k = Math.min(Math.max(x, 0.0F), 1.0F);
        return k * k * (3.0F - 2.0F * k);
    }
}
