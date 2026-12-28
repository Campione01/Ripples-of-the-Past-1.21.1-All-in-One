package rotp.addons.twoh.client.canonfx.overwrite.lasting;

import java.util.List;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.real.RealFxBatch;
import rotp.addons.twoh.client.canonfx.real.RealFxGl;
import rotp.addons.twoh.client.canonfx.real.RealFxInstances;
import rotp.addons.twoh.client.canonfx.real.RealFxShaders;

/**
 * Single tongues of the Stand's aura that stand in the room, wherever it is not a whole body that wears the flame: each from
 * a root over a middle point to its tip, lavender at the root and black at the tip. All of one frame are drawn in two calls.
 * Positions are camera-relative, lengths in blocks.
 */
@OnlyIn(Dist.CLIENT)
final class Tongues implements TongueSink {
    static final RealFxShaders.Spec PROGRAM = new RealFxShaders.Spec("ow_tongue", "ow_tongue.vsh", "ow_tongue.fsh",
            List.of("aRoot", "aMid", "aTip", "aMore", "aClock"));
    private static final List<RealFxBatch.Layer> LAYERS = List.of(RealFxBatch.Layer.VOLUME, RealFxBatch.Layer.EMISSION);

    private final RealFxInstances instances = new RealFxInstances(4, 4, 4, 4, 1);
    private final Vector3f low = new Vector3f();
    private final Vector3f high = new Vector3f();
    private float clock;

    /** @param now the clock of the frame, in ticks, for the smoke that runs along the tongues */
    void begin(float now) {
        clock = now;
        instances.clear();
        low.set(Float.MAX_VALUE);
        high.set(-Float.MAX_VALUE);
    }

    void close() {
        instances.close();
    }

    @Override
    public void runBy(float clock) {
        this.clock = clock;
    }

    @Override
    public void add(Vector3f root, Vector3f mid, Vector3f tip, float halfWide, float much, float number, Vector3f middle, float haze) {
        if (much <= 0.004F) {
            return;
        }
        instances.add(root.x, root.y, root.z, halfWide, mid.x, mid.y, mid.z, much, tip.x, tip.y, tip.z, number, middle.x, middle.y,
                middle.z, haze, clock);
        reach(root, 2.0F * halfWide);
        reach(mid, 2.0F * halfWide);
        reach(tip, 2.0F * halfWide);
        reach(middle, 1.3F * haze);
    }

    private void reach(Vector3f at, float round) {
        low.min(new Vector3f(at).sub(round, round, round));
        high.max(new Vector3f(at).add(round, round, round));
    }

    void draw(RealFxBatch batch) {
        draw(batch, new Vector3f(low).add(high).mul(0.5F).length());
    }

    /** @param distance from the camera, in blocks: smoke that is farther away than this lies under them */
    void draw(RealFxBatch batch, float distance) {
        for (RealFxBatch.Layer layer : LAYERS) {
            draw(batch, layer, distance, null, layer == RealFxBatch.Layer.VOLUME ? 0 : 1);
        }
    }

    /**
     * Draws no tongues: within the haze's radius of each the light and the colour of what has been drawn so far, and lies
     * farther away than {@code distance}, are taken back, except where the scene hides it: where a surface lies nearer than the
     * root by more than the tongue's half width. What draws itself later in the frame stays.
     */
    void takeBack(RealFxBatch batch, float distance) {
        for (RealFxBatch.Layer layer : LAYERS) {
            draw(batch, layer, distance, RealFxGl.Blend.LIT, 2);
        }
    }

    private void draw(RealFxBatch batch, RealFxBatch.Layer layer, float distance, @Nullable RealFxGl.Blend blend, int mode) {
        batch.draw(layer, PROGRAM.name(), distance, instances, blend, low.x, low.y, low.z, high.x, high.y, high.z, p -> {
            AuraHues.set(p);
            p.setInt("Mode", mode);
        });
    }
}
