package rotp.addons.twoh.client.canonfx.wind.real;

import java.util.ArrayList;
import java.util.List;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.real.RealFx;
import rotp.addons.twoh.client.canonfx.real.RealFxFrame;
import rotp.addons.twoh.client.canonfx.real.RealFxItem;
import rotp.addons.twoh.client.canonfx.wind.WindPressureFx;

/**
 * The realistic version of wind pressure (CANON-FX.md 12.4.3), drawn from WindPressureFx.waves(): per wave one shared
 * ring (RealFxBatch.wave, the realfx_ring the pipeline adopted): the lens at the front, its faint vapour, and the
 * turbulent cone behind it. Quiet; the classic's sound plays as before.
 */
@OnlyIn(Dist.CLIENT)
public final class RealWindPressure implements RealFxItem {
    public static final RealWindPressure INSTANCE = new RealWindPressure();

    /** One wave as drawn (WindPressureFx.Wave; the direction already a unit vector). */
    public record Wave(double x, double y, double z, float dx, float dy, float dz, float reach, long start, long seed) {}

    private RealWindPressure() {}

    @Override
    public RealFx.Item item() {
        return RealFx.Item.WIND_PRESSURE;
    }

    @Override
    public boolean ready() {
        return true;
    }

    @Override
    public boolean active() {
        return WindPressureFx.active() > 0;
    }

    @Override
    public void collect(RealFxFrame f) {
        List<Wave> waves = new ArrayList<>();
        for (WindPressureFx.Wave w : WindPressureFx.waves()) {
            waves.add(new Wave(w.from().x, w.from().y, w.from().z, w.dir().x(), w.dir().y(), w.dir().z(), w.reach(), w.start(),
                    w.seed()));
        }
        emit(f, waves);
    }

    public static void emit(RealFxFrame f, List<Wave> waves) {
        for (Wave w : waves) {
            RealWindPressureMath.Wave r = RealWindPressureMath.wave(w.reach(), f.now() - w.start(), w.seed());
            if (r == null) {
                continue;
            }
            f.batch().wave(f.rx(w.x()), f.ry(w.y()), f.rz(w.z()), w.dx(), w.dy(), w.dz(), r.len(), r.radius(), r.width(),
                    r.strength(), r.vapour(), r.vapourOffset(), r.spread0(), r.spreadPerBlock(), r.coneStrength(), r.rise0(),
                    r.rise1(), r.fall0(), r.fall(), r.ox(), r.oy(), r.oz(), r.noiseScale());
        }
    }
}
