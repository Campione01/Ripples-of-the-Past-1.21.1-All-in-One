package rotp.addons.twoh.client.canonfx.overwrite.pixel;

import java.util.List;

import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.overwrite.lasting.RealEcho;
import rotp.addons.twoh.client.canonfx.overwrite.lasting.RealEcho.Shape;
import rotp.addons.twoh.client.canonfx.overwrite.real.FlameStance;

/**
 * Where a body was and would be put back to, in cells: black smoke in each recorded pose, the oldest the blackest and with
 * the lightest edge. The poses do not move, so the smoke is one picture for all ({@link PixelStill}), and each face of a body
 * is laid once over its part of it.
 */
@OnlyIn(Dist.CLIENT)
final class PixelEchoes {
    private static final int CORNERS = 12;
    /** Two cells to a texel of the body's own skin. */
    private static final float CELL_OF_HEIGHT = 1.0F / 64.0F;
    /** How far the light stands behind the whole body, as a multiple of its width: only what is outside its outline is seen. */
    private static final float EDGE_BEHIND = 1.2F;
    private static final float SMALLEST_FACE = 1.0E-3F;
    private static final float LANDING_LIFT = 0.02F;
    private static final float LANDING_CELL = 1.5F / 32.0F;

    /** Takes the flames of those samples that have no body to be drawn. */
    interface Flames {
        void stand(long seed, Vec3 feet, double height, double width, FlameStance stance);
    }

    private PixelEchoes() {}

    static void flames(Flames flames) {
        RealEcho.Echo echo = RealEcho.INSTANCE.echo();
        if (echo == null) {
            return;
        }
        for (int i = 0; i < echo.shapes().size(); i++) {
            Shape shape = echo.shapes().get(i);
            if (shape.corners() == null) {
                flames.stand(RealEcho.flameSeed(i), shape.feet(), shape.height(), shape.width(), RealEcho.flame(shape));
            }
        }
    }

    static void render(PixelFrame frame, PixelStill still) {
        RealEcho.Echo echo = RealEcho.INSTANCE.echo();
        if (echo == null || !still.ready(frame)) {
            return;
        }
        List<Shape> shapes = echo.shapes();
        if (shapes.isEmpty()) {
            // a return point without a body: its light alone, on the ground
            Vector3f at = frame.relative(echo.landing()).add(0.0F, LANDING_LIFT, 0.0F);
            PixelSheet.lay(PixelSheet.buffer(frame.ctx().buffers()),
                    frame.plane().set(frame.ctx().pose(), at, new Vector3f(1.0F, 0.0F, 0.0F), new Vector3f(0.0F, 0.0F, -1.0F), LANDING_CELL),
                    still.place(PixelStill.SPARK), still.picture(PixelStill.SPARK));
            return;
        }
        VertexConsumer out = PixelSheet.buffer(frame.ctx().buffers());
        for (int i = 0; i < shapes.size(); i++) {
            Shape shape = shapes.get(i);
            if (shape.corners() == null || shape.holds(frame.ctx().camera())) {
                continue;
            }
            // of any number of samples the first is the oldest and the last the youngest
            body(frame, out, still, shape, shapes.size() == 1 ? 0 : Math.round(i * (PixelPlaces.SMOKES - 1) / (shapes.size() - 1.0F)));
        }
    }

    /** @param age which of the smokes: 0 the oldest body's */
    private static void body(PixelFrame frame, VertexConsumer out, PixelStill still, Shape shape, int age) {
        Vector3f feet = frame.relative(shape.feet());
        float distance = Math.max(new Vector3f(feet).add(0.0F, 0.5F * shape.height(), 0.0F).length(), 0.5F);
        float away = 1.0F + EDGE_BEHIND * shape.width() / distance;
        float cell = shape.height() * CELL_OF_HEIGHT;
        for (int face = 0; (face + 1) * CORNERS <= shape.corners().length; face++) {
            for (int ring = PixelStill.EDGE_RINGS - 1; ring >= 0; ring--) {
                face(frame, out, still.place(PixelStill.EDGE), PixelStill.EDGE_RINGS * age + ring, shape.corners(), face, feet, cell,
                        ring + 1, away * (1.0F + 0.004F * ring));
            }
            face(frame, out, still.place(PixelStill.SMOKE), age, shape.corners(), face, feet, cell, 0, 1.0F);
        }
    }

    /**
     * @param tile  which square of the picture, counted from its left
     * @param wider by how many cells the face is larger to every side
     * @param away  moves it away from the eye along the line of sight, so that on the screen it stays where it is
     */
    private static void face(PixelFrame frame, VertexConsumer out, PixelSheet.Place place, int tile, float[] corners, int face, Vector3f feet,
                             float cell, int wider, float away) {
        int o = face * CORNERS;
        Vector3f first = new Vector3f(corners[o], corners[o + 1], corners[o + 2]);
        Vector3f along = new Vector3f(corners[o + 3], corners[o + 4], corners[o + 5]).sub(first);
        Vector3f down = new Vector3f(corners[o + 9], corners[o + 10], corners[o + 11]).sub(first);
        float across = along.length();
        float high = down.length();
        if (across < SMALLEST_FACE || high < SMALLEST_FACE) {
            return;
        }
        // a large body's faces have larger cells, or they would not fit the picture
        float size = cell;
        while (Math.max(across, high) / size + 2 * wider > PixelPlaces.SMOKE_SIDE) {
            size *= 2.0F;
        }
        float grown = wider * size;
        along.div(across);
        down.div(high);
        first.fma(-grown, along).fma(-grown, down).add(feet);
        across += 2.0F * grown;
        high += 2.0F * grown;
        float cellsAcross = across / size;
        float cellsHigh = high / size;
        float u = place.u() + tile * PixelPlaces.SMOKE_SIDE + from(face * 13, cellsAcross);
        float v = place.v() + from(face * 29, cellsHigh);
        corner(frame, out, first, along, 0.0F, down, 0.0F, away, u, v);
        corner(frame, out, first, along, across, down, 0.0F, away, u + cellsAcross, v);
        corner(frame, out, first, along, across, down, high, away, u + cellsAcross, v + cellsHigh);
        corner(frame, out, first, along, 0.0F, down, high, away, u, v + cellsHigh);
    }

    /** Each face has another part of the picture. */
    private static int from(int number, float cells) {
        return number % Math.max(PixelPlaces.SMOKE_SIDE - (int) Math.ceil(cells) + 1, 1);
    }

    private static void corner(PixelFrame frame, VertexConsumer out, Vector3f first, Vector3f along, float a, Vector3f down, float d, float away,
                               float u, float v) {
        Vector3f p = new Vector3f(first).fma(a, along).fma(d, down).mul(away);
        PixelSheet.corner(out, frame.ctx().pose(), p.x, p.y, p.z, u, v, -1);
    }
}
