package rotp.addons.twoh.client.canonfx.overwrite.lasting;

import java.util.List;

import net.minecraft.core.Direction;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.real.RealFx;
import rotp.addons.twoh.client.canonfx.real.RealFxBatch;
import rotp.addons.twoh.client.canonfx.real.RealFxFrame;
import rotp.addons.twoh.client.canonfx.real.RealFxGl;
import rotp.addons.twoh.client.canonfx.real.RealFxInstances;
import rotp.addons.twoh.client.canonfx.real.RealFxShaders;
import rotp.addons.twoh.client.overwrite.fx.AreaPlaceFx;

/**
 * The edge of a place: a thin line of violet light on the ground, for an area that is aimed at and written (AreaLineFx) and
 * for a place that goes back ({@link AreaPlaceFx}). Where it runs, and how long, is theirs.
 */
@OnlyIn(Dist.CLIENT)
public final class RealPlace extends LastingItem {
    public static final RealPlace INSTANCE = new RealPlace();
    private static final RealFxShaders.Spec PROGRAM = new RealFxShaders.Spec("ow_border", "ow_border.vsh", "ow_border.fsh",
            List.of("aFrom", "aTo", "aAcross"));
    /** Over the ground, so that the line is not lost in it by the depth's own steps. */
    public static final double LIFT = 0.02;
    /** How far to either side of the line its breath of light reaches, in blocks. */
    private static final float HALF_WIDE = 0.45F;

    private final RealFxInstances stretches = new RealFxInstances(4, 4, 4);
    private Source aimed = Source.NOTHING;

    /** Whoever knows where a border runs. */
    public interface Source {
        Source NOTHING = new Source() {
            @Override
            public boolean shown() {
                return false;
            }

            @Override
            public void trace(Border border) {}
        };

        boolean shown();

        void trace(Border border);
    }

    /** Takes the stretches of a border one by one, in world positions. */
    public interface Border {
        /**
         * @param along  how far along the border it begins, in blocks: the light's unevenness goes on from the one before
         * @param across the axis that crosses the border on the ground
         * @param much   0 to 1
         */
        void stretch(double x0, double y0, double z0, double x1, double y1, double z1, float along, Direction.Axis across, float much);
    }

    /** All borders that are to be seen in this frame, for either style. */
    public void trace(Border border) {
        aimed.trace(border);
        AreaPlaceFx.EDGES.trace(border);
    }

    private RealPlace() {
        super(RealFx.Item.PLACE);
    }

    /** The area that is aimed at. */
    public void from(Source aimed) {
        this.aimed = aimed;
    }

    @Override
    public boolean ready() {
        return true;
    }

    @Override
    public boolean active() {
        return aimed.shown() || AreaPlaceFx.EDGES.shown();
    }

    @Override
    public List<RealFxShaders.Spec> programs() {
        return List.of(PROGRAM);
    }

    @Override
    public void collect(RealFxFrame frame) {
        stretches.clear();
        trace((x0, y0, z0, x1, y1, z1, along, across, much) -> {
            float length = (float) (Math.abs(x1 - x0) + Math.abs(y1 - y0) + Math.abs(z1 - z0));
            stretches.add(frame.rx(x0), frame.ry(y0 + LIFT), frame.rz(z0), along, frame.rx(x1), frame.ry(y1 + LIFT), frame.rz(z1),
                    along + length, across == Direction.Axis.X ? 1.0F : 0.0F, 0.0F, across == Direction.Axis.Z ? 1.0F : 0.0F, much);
        });
        if (stretches.isEmpty()) {
            return;
        }
        float[] box = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        float nearest = Float.MAX_VALUE;
        for (int i = 0; i < stretches.count(); i++) {
            for (int end = 0; end < 8; end += 4) {
                float x = stretches.get(i, end);
                float y = stretches.get(i, end + 1);
                float z = stretches.get(i, end + 2);
                box[0] = Math.min(box[0], x - HALF_WIDE);
                box[1] = Math.min(box[1], y - HALF_WIDE);
                box[2] = Math.min(box[2], z - HALF_WIDE);
                box[3] = Math.max(box[3], x + HALF_WIDE);
                box[4] = Math.max(box[4], y + HALF_WIDE);
                box[5] = Math.max(box[5], z + HALF_WIDE);
                nearest = Math.min(nearest, x * x + y * y + z * z);
            }
        }
        float clock = frame.now();
        frame.batch().draw(RealFxBatch.Layer.SURFACE, PROGRAM.name(), (float) Math.sqrt(nearest), stretches, RealFxGl.Blend.MAX,
                box[0], box[1], box[2], box[3], box[4], box[5], p -> {
                    AuraHues.set(p);
                    p.set("Clock", clock).set("HalfWide", HALF_WIDE);
                });
    }

    @Override
    public void close() {
        stretches.close();
    }
}
