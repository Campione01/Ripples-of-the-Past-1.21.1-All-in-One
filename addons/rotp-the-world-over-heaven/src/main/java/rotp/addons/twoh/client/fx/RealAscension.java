package rotp.addons.twoh.client.fx;

import java.util.List;

import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.FxDraw;
import rotp.addons.twoh.client.canonfx.overwrite.real.AuraFlames;
import rotp.addons.twoh.client.canonfx.overwrite.real.FlameStance;
import rotp.addons.twoh.client.canonfx.real.RealFx;
import rotp.addons.twoh.client.canonfx.real.RealFxFrame;
import rotp.addons.twoh.client.canonfx.real.RealFxItem;

/**
 * The realistic version of the ascension (REALM-FX.md 11.5): the parts of the corpse with the world's solid things, the balls
 * of light round them, the injected gold light (6 blocks in the hand, 12 at the press and the burst), the ribbons the orbiting ones
 * leave and the burst's embers through the shared pipeline (what and where: AscensionRelics.realistic), the rising
 * gold motes, and the user's aura as it breaks out.
 */
@OnlyIn(Dist.CLIENT)
public final class RealAscension implements RealFxItem {
    public static final RealAscension INSTANCE = new RealAscension();
    private static final float[] MOTE_GOLD = linear(AscensionRelics.GOLD);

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

    /** The parts of the corpse, in the depth that is copied after this: the light behind them stays off them. */
    @Override
    public void solids(FxDraw.Ctx ctx, ClientLevel level, float partial) {
        AscensionFx.renderRelics(ctx, partial, false);
    }

    /** Whether the user's aura stands larger than usual in this frame ({@link AuraFlames}). */
    public boolean stands(int entityId, float partial) {
        return AscensionFx.auraStance(entityId, partial) != null;
    }

    @Override
    public void collect(RealFxFrame f) {
        for (AscensionFx.Live live : AscensionFx.live(f.partial())) {
            emit(f, AscensionRelics.realistic(live.tick(), live.pose(), f.camera(), live.rite()));
            FlameStance larger = AscensionFx.auraStance(live.user().getId(), f.partial());
            // it is not up for the user's own eyes, nor where the setting has it off
            if (larger != null && AuraFlames.auraIsUp(live.user().getId())) {
                AuraFlames.stand(f, live.user(), larger);
            }
        }
        for (AscensionFx.Mote mote : AscensionFx.motes(f.camera(), f.partial())) {
            f.glow(mote.at(), mote.large() ? 0.035F : 0.025F, MOTE_GOLD, 2.2F * mote.much());
            f.glow(mote.at(), 0.09F, MOTE_GOLD, 0.3F * mote.much());
        }
    }

    /** The glows, lights and ribbons of one frame's list. */
    static void emit(RealFxFrame f, List<AscensionRelics.Prim> prims) {
        for (AscensionRelics.Prim p : prims) {
            switch (p.kind()) {
                case GLOW -> f.glow(p.at(), (float) p.size(), linear(p.rgb()), (float) p.amount());
                case BALL -> f.ball(p.at(), (float) p.size(), linear(p.rgb()), (float) p.amount());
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
