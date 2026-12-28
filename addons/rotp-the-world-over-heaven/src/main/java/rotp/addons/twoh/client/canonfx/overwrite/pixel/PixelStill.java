package rotp.addons.twoh.client.canonfx.overwrite.pixel;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.overwrite.lasting.RealEcho;
import rotp.addons.twoh.client.canonfx.real.RealFxTables;

/**
 * The pictures that are painted once and kept: the smoke of recorded bodies and the light along their edges, the line of a
 * place in four sizes of cell, a write's light for the farthest of a crowd.
 */
@OnlyIn(Dist.CLIENT)
final class PixelStill {
    static final int SMOKE = 0;
    static final int EDGE = 1;
    static final int LINE = 2;
    static final int SPARK = 3;
    /** Rows of the line in one size of cell, from the inner side to the outer; the last has gaps. */
    static final int LINE_ROWS = 3;
    static final int LINE_SIZES = 4;
    static final int EDGE_RINGS = 2;
    private static final int FOR_EVER = 1 << 30;
    private static final double CELL = 1.0 / 32.0;

    private final PixelSlot slot = PixelPlaces.still();

    /** False until they are painted. */
    boolean ready(PixelFrame frame) {
        slot.receive(frame.sheet());
        double at = slot.due(frame.now(), FOR_EVER, 0L);
        if (!Double.isNaN(at)) {
            slot.ask(frame.worker(), at, FOR_EVER, (painter, into) -> paint(painter, into));
        }
        return slot.picture(SPARK) != null;
    }

    PixelSheet.Place place(int which) {
        return slot.places[which];
    }

    /** Once {@link #ready}. */
    PixelPicture picture(int which) {
        return slot.picture(which);
    }

    private static void paint(PixelPainter painter, PixelPicture[] into) {
        for (PixelPicture picture : into) {
            picture.clear();
        }
        int side = PixelPlaces.SMOKE_SIDE;
        for (int age = 0; age < PixelPlaces.SMOKES; age++) {
            smoke(into[SMOKE], age * side, age);
            for (int ring = 0; ring < EDGE_RINGS; ring++) {
                edge(into[EDGE], (EDGE_RINGS * age + ring) * side, age, ring);
            }
        }
        line(into[LINE]);
        painter.spark(into[SPARK]);
        for (PixelPicture picture : into) {
            picture.close();
        }
    }

    /** From ink to the deepest violet and no lighter: the oldest is nearly all ink, the younger one is, the more curls through it. */
    private static void smoke(PixelPicture picture, int from, int age) {
        PixelHues hues = PixelHues.PLAIN;
        double solid = (RealEcho.solid(age, PixelPlaces.SMOKES) - RealEcho.solid(PixelPlaces.SMOKES - 1, PixelPlaces.SMOKES))
                / (RealEcho.solid(0, PixelPlaces.SMOKES) - RealEcho.solid(PixelPlaces.SMOKES - 1, PixelPlaces.SMOKES));
        double late = 0.11 * (1.0 - solid);
        for (int y = 0; y < picture.height; y++) {
            for (int x = 0; x < PixelPlaces.SMOKE_SIDE; x++) {
                double n = noise(x, y, 3.3 * age);
                picture.put(from + x, y, n > 0.68 - late ? hues.deep : n > 0.58 - late ? hues.dusk : hues.ink);
            }
        }
    }

    /** {@code ring} 0 lies close to the body and is the lighter one. */
    private static void edge(PixelPicture picture, int from, int age, int ring) {
        double much = RealEcho.edge(age, PixelPlaces.SMOKES);
        for (int y = 0; y < picture.height; y++) {
            for (int x = 0; x < PixelPlaces.SMOKE_SIDE; x++) {
                picture.put(from + x, y, PixelHues.PLAIN.of((ring == 0 ? 0.95 : 0.42) * much + 1.5 * (noise(x, y, 3.3 * age + 1.7) - 0.5)));
            }
        }
    }

    private static double noise(int x, int y, double z) {
        return RealFxTables.fbm((x + 0.5) * CELL * 3.1, (y + 0.5) * CELL * 3.1, z, 2);
    }

    private static void line(PixelPicture picture) {
        double[] light = {0.62, 0.90, 0.34};
        for (int size = 0; size < LINE_SIZES; size++) {
            double cell = CELL * (1 << size);
            for (int x = 0; x < picture.width; x++) {
                double n = 1.4 * (RealFxTables.fbm((x + 0.5) * cell * 0.9, 0.5, 0.0, 2) - 0.5);
                for (int row = 0; row < LINE_ROWS; row++) {
                    double v = light[row] + n;
                    if (row < LINE_ROWS - 1 || v >= 0.22) {
                        picture.put(x, size * LINE_ROWS + row, PixelHues.PLAIN.of(v));
                    }
                }
            }
        }
    }
}
