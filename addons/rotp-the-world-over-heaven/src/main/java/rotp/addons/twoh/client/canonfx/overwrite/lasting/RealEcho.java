package rotp.addons.twoh.client.canonfx.overwrite.lasting;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.overwrite.real.AuraFlames;
import rotp.addons.twoh.client.canonfx.overwrite.real.FlameStance;
import rotp.addons.twoh.client.canonfx.real.RealFx;
import rotp.addons.twoh.client.canonfx.real.RealFxBatch;
import rotp.addons.twoh.client.canonfx.real.RealFxFrame;
import rotp.addons.twoh.client.canonfx.real.RealFxGl;
import rotp.addons.twoh.client.canonfx.real.RealFxInstances;
import rotp.addons.twoh.client.canonfx.real.RealFxShaders;
import rotp.addons.twoh.client.canonfx.refvideo.real.RealRefAura;

/**
 * Where a body was and would be put back to: a body of black smoke with a lavender edge in each recorded pose, the oldest the
 * most solid, and a soft light on the ground where it would land. The faces of the bodies come from PositionEchoFx.
 */
@OnlyIn(Dist.CLIENT)
public final class RealEcho extends LastingItem {
    public static final RealEcho INSTANCE = new RealEcho();
    private static final RealFxShaders.Spec PROGRAM = new RealFxShaders.Spec("ow_echo", "ow_echo.vsh", "ow_echo.fsh",
            List.of("aCorner", "aAlong", "aUp", "aFeet"));
    /** How far beyond a face its smoke frays and its edge glows, in blocks. */
    private static final float MARGIN = 0.14F;
    /**
     * How solid the smoke of the oldest sample looks, where the body would land, and of the youngest: as seen, not as mixed
     * (ow_echo.fsh). Less, and a head before the sky is a pane and no smoke; so the edge tells the samples apart as well.
     */
    private static final float OLDEST_SOLID = 0.86F;
    private static final float YOUNGEST_SOLID = 0.72F;
    private static final float YOUNGEST_EDGE = 0.30F;
    private static final float LANDING_LIGHT = 0.16F;
    private static final int CORNER_FLOATS = 12;
    /** Seeds no entity has. */
    private static final long FIRST_SEED = -7001L;

    /** ow_echo.fsh's Mode. */
    private enum Step { SMOKE, EDGE, EDGE_TAKEN_BACK }

    private final RealFxInstances faces = new RealFxInstances(4, 4, 4, 4);
    private Source source = () -> null;

    /**
     * One recorded body.
     *
     * @param feet    in the world
     * @param width   in blocks, as is the height
     * @param solid   0 to 1; {@code edge} how strong its edge is
     * @param corners of its faces, four a face and x y z each, from its feet, in blocks; null where there is no body to
     *                be drawn: a flame stands there instead
     */
    public record Shape(Vec3 feet, float width, float height, float solid, float edge, @Nullable float[] corners) {
        /** In it or right beside it the smoke would black out the view. */
        public boolean holds(Vec3 eye) {
            double reach = 0.5 * width + 0.35;
            return Math.abs(eye.x - feet.x) < reach && Math.abs(eye.z - feet.z) < reach && eye.y > feet.y - 0.2
                    && eye.y < feet.y + height + 0.2;
        }
    }

    /** @param landing where it would be put, on the ground */
    public record Echo(Vec3 landing, List<Shape> shapes) {}

    /** PositionEchoFx: what is shown now, or null. */
    public interface Source {
        @Nullable
        Echo echo();
    }

    private RealEcho() {
        super(RealFx.Item.POSITION_ECHO);
    }

    public void from(Source source) {
        this.source = source;
    }

    /** Of the smoke of sample {@code index} of {@code count}, the oldest first; 0 to 1. */
    public static float solid(int index, int count) {
        return Mth.lerp(younger(index, count), OLDEST_SOLID, YOUNGEST_SOLID);
    }

    /** Of the light along its edge; 0 to 1. */
    public static float edge(int index, int count) {
        return Mth.lerp(younger(index, count), 1.0F, YOUNGEST_EDGE);
    }

    private static float younger(int index, int count) {
        return count > 1 ? index / (count - 1.0F) : 0.0F;
    }

    @Override
    public boolean ready() {
        return true;
    }

    @Override
    public boolean active() {
        return source.echo() != null;
    }

    @Override
    public List<RealFxShaders.Spec> programs() {
        return List.of(PROGRAM);
    }

    /** What is to be seen now, for either style, or null. */
    @Nullable
    public Echo echo() {
        return source.echo();
    }

    /** The seed of the flame that stands where sample {@code index} has no body to be drawn, and how it stands. */
    public static long flameSeed(int index) {
        return FIRST_SEED - index;
    }

    public static FlameStance flame(Shape shape) {
        return FlameStance.of(0.6F * shape.edge());
    }

    @Override
    public void collect(RealFxFrame frame) {
        Echo echo = source.echo();
        if (echo == null) {
            return;
        }
        faces.clear();
        float[] box = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        for (int i = 0; i < echo.shapes().size(); i++) {
            Shape shape = echo.shapes().get(i);
            if (shape.holds(frame.camera())) {
                continue;
            }
            if (shape.corners() == null) {
                AuraFlames.stand(flameSeed(i), shape.feet(), shape.height(), shape.width(), flame(shape));
            } else {
                add(frame, shape, i, box);
            }
        }
        if (!faces.isEmpty()) {
            for (Step step : Step.values()) {
                draw(frame, step, box);
            }
        }
        landing(frame, echo.landing());
    }

    private void add(RealFxFrame frame, Shape shape, int index, float[] box) {
        float x = frame.rx(shape.feet().x);
        float y = frame.ry(shape.feet().y);
        float z = frame.rz(shape.feet().z);
        float[] c = shape.corners();
        for (int o = 0; o + CORNER_FLOATS <= c.length; o += CORNER_FLOATS) {
            faces.add(x + c[o], y + c[o + 1], z + c[o + 2], shape.solid(), c[o + 3] - c[o], c[o + 4] - c[o + 1], c[o + 5] - c[o + 2],
                    shape.edge(), c[o + 9] - c[o], c[o + 10] - c[o + 1], c[o + 11] - c[o + 2], 3.3F * index, x, y, z, shape.height());
            for (int v = o; v < o + CORNER_FLOATS; v += 3) {
                box[0] = Math.min(box[0], x + c[v] - MARGIN);
                box[1] = Math.min(box[1], y + c[v + 1] - MARGIN);
                box[2] = Math.min(box[2], z + c[v + 2] - MARGIN);
                box[3] = Math.max(box[3], x + c[v] + MARGIN);
                box[4] = Math.max(box[4], y + c[v + 1] + MARGIN);
                box[5] = Math.max(box[5], z + c[v + 2] + MARGIN);
            }
        }
    }

    /** The faces lie over one another by their most, or a seam would show wherever two of them meet. */
    private void draw(RealFxFrame frame, Step step, float[] box) {
        float mx = 0.5F * (box[0] + box[3]);
        float my = 0.5F * (box[1] + box[4]);
        float mz = 0.5F * (box[2] + box[5]);
        float clock = frame.now();
        frame.batch().draw(step == Step.SMOKE ? RealFxBatch.Layer.VOLUME : RealFxBatch.Layer.SURFACE, PROGRAM.name(),
                (float) Math.sqrt(mx * mx + my * my + mz * mz), faces,
                step == Step.EDGE_TAKEN_BACK ? RealFxGl.Blend.MIN : RealFxGl.Blend.MAX, box[0], box[1], box[2], box[3], box[4], box[5],
                p -> {
                    AuraHues.set(p);
                    p.setInt("Mode", step.ordinal()).set("Clock", clock).set("Margin", MARGIN);
                });
    }

    private static void landing(RealFxFrame frame, Vec3 at) {
        float[] lite = RealRefAura.LITE_GLOW;
        float[] mid = RealRefAura.MID_GLOW;
        frame.batch().surfaceGlow(frame.rx(at.x), frame.ry(at.y), frame.rz(at.z), 1.3F, 0.4F,
                new float[] {lite[0], lite[1], lite[2], 0.30F, mid[0], mid[1], mid[2], 0.65F, 0, 0, 0, 1}, LANDING_LIGHT);
    }

    @Override
    public void close() {
        faces.close();
    }
}
