package rotp.addons.twoh.client.canonfx.bolt.real;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.real.RealFxBatch;
import rotp.addons.twoh.client.canonfx.real.RealFxFrame;

/**
 * The electric effects' calls into the shared pipeline's batch (CANON-FX.md 12.13), positions made camera-relative: a
 * line's core and glow as separate instances; puffs, flakes and glows as sprites; the scorch and embers as the shared
 * marks; heat as the shared box shimmer, its noise drifting up 0.12 a tick (realfx_items._shimmer_box).
 */
@OnlyIn(Dist.CLIENT)
public final class FrameSink implements ElectricSink {
    private final RealFxFrame frame;
    private final RealFxBatch batch;

    public FrameSink(RealFxFrame frame) {
        this.frame = frame;
        this.batch = frame.batch();
    }

    @Override
    public void ribbon(double ax, double ay, double az, double bx, double by, double bz, float coreR, float coreG, float coreB,
                       float coreI, float coreW, float glowR, float glowG, float glowB, float glowI, float glowW, float tintR,
                       float tintG, float tintB, float tintA, float i0, float i1) {
        float rax = frame.rx(ax);
        float ray = frame.ry(ay);
        float raz = frame.rz(az);
        float rbx = frame.rx(bx);
        float rby = frame.ry(by);
        float rbz = frame.rz(bz);
        if (coreI > 0.0F) {
            batch.lineCore(rax, ray, raz, i0, rbx, rby, rbz, i1, coreR * coreI, coreG * coreI, coreB * coreI, coreW);
        }
        if (glowI > 0.0F || tintA > 0.0F) {
            batch.lineGlow(rax, ray, raz, i0, rbx, rby, rbz, i1, glowR * glowI, glowG * glowI, glowB * glowI, glowW, tintR,
                    tintG, tintB, tintA);
        }
    }

    @Override
    public void glow(double x, double y, double z, float radius, float r, float g, float b, float intensity) {
        batch.sprite(RealFxBatch.SPRITE_GLOW, frame.rx(x), frame.ry(y), frame.rz(z), radius, r * intensity, g * intensity,
                b * intensity, 1.0F, 0, 0.0F, 0.05F, 0.0F, 0.0F, 0.0F, false);
    }

    @Override
    public void smoke(double x, double y, double z, float radius, float r, float g, float b, float alpha, int seed, float rot,
                      float soft, boolean skyLit) {
        batch.sprite(RealFxBatch.SPRITE_SMOKE, frame.rx(x), frame.ry(y), frame.rz(z), radius, r, g, b, alpha, seed, rot, soft,
                0.0F, 0.0F, 0.0F, skyLit);
    }

    @Override
    public void flake(double x, double y, double z, float radius, float rot, float r, float g, float b, float alpha, float soft,
                      boolean skyLit) {
        batch.sprite(RealFxBatch.SPRITE_FLAKE, frame.rx(x), frame.ry(y), frame.rz(z), radius, r, g, b, alpha, 0, rot, soft,
                0.0F, 0.0F, 0.0F, skyLit);
    }

    @Override
    public void flakeGlow(double x, double y, double z, float radius, float rot, float r, float g, float b, float intensity) {
        batch.sprite(RealFxBatch.SPRITE_GLOW_FLAKE, frame.rx(x), frame.ry(y), frame.rz(z), radius, r * intensity,
                g * intensity, b * intensity, 1.0F, 0, rot, 0.05F, 0.0F, 0.0F, 0.0F, false);
    }

    @Override
    public void light(double x, double y, double z, float r, float g, float b, float intensity, float r0, float rMax) {
        batch.light(frame.rx(x), frame.ry(y), frame.rz(z), r * intensity, g * intensity, b * intensity, r0, rMax);
    }

    @Override
    public void scorch(double x, double y, double z, float seedPhase, float age, float level) {
        float rx = frame.rx(x);
        float ry = frame.ry(y);
        float rz = frame.rz(z);
        if (level > 0.0F) {
            batch.scorch(rx, ry, rz, RealBoltTimeline.MARK_BOUND, RealBoltTimeline.MARK_TOLERANCE,
                    RealBoltTimeline.SCORCH_EDGE0, RealBoltTimeline.SCORCH_EDGE1, RealBoltTimeline.MARK_RAGGED,
                    RealBoltTimeline.MARK_NOISE_SCALE, seedPhase, RealBoltTimeline.SCORCH_DARK * level);
        }
        if (age >= 0.5F && age < RealBoltTimeline.EMBER_TICKS) {
            float[] c = ElectricColours.blackbody(RealBoltTimeline.EMBER_KELVIN);
            float i = RealBoltTimeline.EMBER_I;
            batch.embers(rx, ry, rz, RealBoltTimeline.MARK_BOUND, RealBoltTimeline.MARK_TOLERANCE, c[0] * i, c[1] * i, c[2] * i,
                    RealBoltTimeline.EMBER_THRESHOLD, RealBoltTimeline.EMBER_INNER, RealBoltTimeline.MARK_RAGGED,
                    RealBoltTimeline.MARK_NOISE_SCALE, seedPhase, 1.0F - age / RealBoltTimeline.EMBER_TICKS);
        }
    }

    @Override
    public void heat(double x0, double y0, double z0, double x1, double y1, double z1, float ampPx, float t) {
        batch.heat(frame.rx(x0), frame.ry(y0), frame.rz(z0), frame.rx(x1), frame.ry(y1), frame.rz(z1), ampPx, 0.0F,
                t * HEAT_RISE, HEAT_Z);
    }

    @Override
    public void surfaceGlow(double x, double y, double z, float bound, float tolerance, float[] gaussians, float amount) {
        batch.surfaceGlow(frame.rx(x), frame.ry(y), frame.rz(z), bound, tolerance, gaussians, amount);
    }

    @Override
    public void ring(double x, double y, double z, float nx, float ny, float nz, float radius, float width,
                     float strength, float vapour, float noiseOffset) {
        batch.ring(frame.rx(x), frame.ry(y), frame.rz(z), nx, ny, nz, radius, width, strength, vapour, noiseOffset);
    }

    /** The heat noise's drift per tick and its fixed third coordinate (realfx_items._shimmer_box). */
    static final float HEAT_RISE = 0.12F;
    static final float HEAT_Z = 4.2F;
}
