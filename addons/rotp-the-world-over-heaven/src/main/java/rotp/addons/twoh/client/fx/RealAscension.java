package rotp.addons.twoh.client.fx;

import java.util.List;

import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.FxDraw;
import rotp.addons.twoh.client.canonfx.real.RealFx;
import rotp.addons.twoh.client.canonfx.real.RealFxFrame;
import rotp.addons.twoh.client.canonfx.real.RealFxItem;

/**
 * The realistic version of the ascension's relics (REALM-FX.md 11.5): the relics as the same gold geometry in the
 * world pass, their glows, the injected gold light (6 blocks in the hand, 12 at the press and the burst), the ribbons
 * the orbiting ones leave and the burst's ring and embers through the shared pipeline. What and where:
 * AscensionRelics.realistic.
 */
@OnlyIn(Dist.CLIENT)
public final class RealAscension implements RealFxItem {
    public static final RealAscension INSTANCE = new RealAscension();

    private RealAscension() {}

    @Override
    public RealFx.Item item() {
        return RealFx.Item.ASCENSION;
    }

    @Override
    public boolean ready() {
        return true;
    }

    @Override
    public boolean active() {
        return AscensionFx.running();
    }

    @Override
    public void world(FxDraw.Ctx ctx, ClientLevel level, float now, float partial) {
        for (AscensionFx.Live live : AscensionFx.live(partial)) {
            AscensionClassic.render(ctx, AscensionRelics.realistic(live.tick(), live.pose()).stream()
                    .filter(p -> p.kind() == AscensionRelics.Kind.RELIC).toList());
        }
    }

    @Override
    public void collect(RealFxFrame f) {
        for (AscensionFx.Live live : AscensionFx.live(f.partial())) {
            emit(f, AscensionRelics.realistic(live.tick(), live.pose()));
        }
    }

    /** The glows, lights and ribbons of one frame's list (the relics are drawn in the world pass). */
    static void emit(RealFxFrame f, List<AscensionRelics.Prim> prims) {
        for (AscensionRelics.Prim p : prims) {
            switch (p.kind()) {
                case GLOW -> f.glow(p.at(), (float) p.size(), linear(p.rgb()), (float) p.amount());
                case LIGHT -> f.light(p.at(), linear(p.rgb()), (float) p.amount(), (float) p.params()[0], (float) p.params()[1]);
                case PATH -> {
                    float[] inten = new float[p.inten().length];
                    for (int i = 0; i < inten.length; i++) {
                        inten[i] = (float) p.inten()[i];
                    }
                    double[] q = p.params();
                    f.path(p.path(), inten, scale(linear(p.rgb()), (float) q[0]), (float) q[1],
                            scale(linear((int) q[2]), (float) q[3]), (float) q[4], null, 0.0F, 1);
                }
                default -> { }
            }
        }
    }

    /** sRGB hex to linear, x^2.2 (the prototype's hexlin). */
    static float[] linear(int rgb) {
        return new float[] {(float) Math.pow(((rgb >> 16) & 255) / 255.0, 2.2), (float) Math.pow(((rgb >> 8) & 255) / 255.0, 2.2),
                (float) Math.pow((rgb & 255) / 255.0, 2.2)};
    }

    static float[] scale(float[] c, float k) {
        return new float[] {c[0] * k, c[1] * k, c[2] * k};
    }
}
