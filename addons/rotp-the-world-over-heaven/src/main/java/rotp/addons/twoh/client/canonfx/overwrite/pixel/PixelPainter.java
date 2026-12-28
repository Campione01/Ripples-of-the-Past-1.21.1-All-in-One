package rotp.addons.twoh.client.canonfx.overwrite.pixel;

import java.util.ArrayList;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import rotp.addons.twoh.client.canonfx.overwrite.real.AuraFlare;
import rotp.addons.twoh.client.canonfx.overwrite.real.FlameStance;
import rotp.addons.twoh.client.canonfx.overwrite.real.WrittenBody;
import rotp.addons.twoh.client.canonfx.real.RealFxTables;
import rotp.addons.twoh.client.canonfx.refvideo.RefAura;

/**
 * Paints a body's pictures from its {@link PixelOrder}: behind the body the flame and what stands out of its outline, before
 * it the flame's solid tongues, the light at the breast and what points at the viewer, and the veil ({@link PixelFront}).
 * Worker thread only.
 */
final class PixelPainter {
    private static final float PLAYER_HEIGHT = 1.8F;
    /** Half the width of a tongue in the viewer's own view, at most, as a share of its length. */
    private static final double WIDTH_OF_LENGTH = 0.24;
    /** The light at the breast on a player's body: half its width and height, in blocks. */
    private static final double PATCH_WIDE = 0.165;
    private static final double PATCH_HIGH = 0.205;
    private static final double LONGER_IN_A_WRITE = 0.30;
    /** AuraFlare's light there at its height; below this share of it nothing is to be seen. */
    private static final float WHOLE_LIGHT = 0.50F;
    private static final double LEAST_GROWN = 0.45;
    private static final double RAGGED = 0.34;
    /** Where the aura is taken back it goes to its deepest violet, and nearer to the middle to ink. */
    private static final double DEEP_FROM = 0.20;
    private static final double INK_FROM = 0.55;
    /** Round a blow that is seen end-on the flame stays to be seen, at most so many steps deeper. */
    private static final int DIM_STEPS = 2;
    /** The light of such a blow, by the radius of the dark round it; and how much lighter it is than a write's. */
    private static final float BLOW_SIZE = 1.2F;
    private static final float BLOW_BRIGHTER = 0.13F;
    private static final double LIGHTER_CELL = 0.60;

    private final PixelTongue tongue = new PixelTongue();

    private final PixelFront front = new PixelFront();
    /** The light at the breast, before it goes into the veil. */
    private final PixelPicture breast = new PixelPicture(PixelPlaces.BODY_WIDE, PixelPlaces.BODY_HIGH, PixelPlaces.BODY_BELOW);

    /** @param into in the order of {@link PixelPlaces#body}'s */
    void paint(PixelOrder order, PixelPicture[] into) {
        PixelPicture behind = into[PixelPlaces.BEHIND];
        PixelPicture before = into[PixelPlaces.BEFORE];
        PixelPicture veil = into[PixelPlaces.VEIL];
        PixelHues hues = order.pale() > 0.0F ? new PixelHues(order.pale()) : PixelHues.PLAIN;
        for (PixelPicture picture : into) {
            picture.clear();
        }
        double cell = order.cell();
        PixelOrder.Flame f = order.flame();
        AuraFlare flare = null;
        if (f != null && (f.base() > 0.0F || f.write() != null || !f.stances().isEmpty())) {
            flare = flare(f, f.stances());
            flame(behind, hues, flare, true, cell);
            sparks(behind, hues, f, cell);
        }
        boolean stands = false;
        if (f != null && order.shape() != null) {
            List<FlameStance> all = f.stances();
            if (f.few() != null) {
                all = new ArrayList<>(all);
                all.add(f.few());
            }
            stands = front.begin(order.shape(), all == f.stances() ? flare : flare(f, all), longer(f.write(), all), cell);
        }
        if (stands) {
            front.gaps(behind, hues);
            if (f.write() != null && f.base() <= 0.0F && AuraFlare.tearsOff(f.write())) {
                front.downToTheBody(behind);
            }
            front.outline(before, hues);
        }
        // a blow from straight ahead has its place before the body, and one light there in place of a fan
        boolean ahead = order.before() != null && order.before().hazeRadius > 0.0F;
        if (order.behind() != null) {
            dark(behind, hues, order.behind(), ahead, cell);
            dark(before, hues, order.behind(), ahead, cell);
            strokes(behind, hues, order.behind(), cell);
            if (stands && !ahead && order.behind().hazeRadius > 0.0F) {
                // the core of a blow lies over all of the flame
                strokes(before, hues, order.behind(), cell);
            }
        }
        // on a body that stands in its flame the light shines through the veil; else it is a patch of its own
        PixelPicture light = null;
        if (flare != null && flare.breast() > 0.0F && f.breastSeen()) {
            light = stands ? breast : null;
            breast.clear();
            patch(stands ? breast : before, hues, 0.0F, order.seen() * flare.breastY(), (float) f.height() / PLAYER_HEIGHT, flare.breast() / WHOLE_LIGHT, 0.0F, cell,
                    order.beat());
        }
        if (order.patch() != null) {
            patch(before, hues, 0.0F, order.seen() * order.patch().high(), order.patch().size(), order.patch().much(), 0.0F, cell, order.beat());
        }
        if (order.before() != null && !ahead) {
            strokes(before, hues, order.before(), cell);
        }
        if (ahead) {
            PixelStrokes blow = order.before();
            patch(before, hues, blow.hazeX, blow.hazeY, BLOW_SIZE * blow.hazeRadius, blow.hazeMuch, BLOW_BRIGHTER, cell, order.beat());
        }
        if (stands) {
            front.veil(veil, before, hues);
            if (light != null) {
                front.lighten(veil, light, before, hues);
            }
            if (order.behind() != null) {
                dark(veil, hues, order.behind(), ahead, cell);
            }
        }
        for (PixelPicture picture : into) {
            picture.close();
        }
    }

    private static AuraFlare flare(PixelOrder.Flame f, List<FlameStance> stances) {
        return AuraFlare.of(f.write(), f.whole(), stances, f.height(), f.width(), f.seed(), f.now(), f.armament(), f.base());
    }

    /** By what the tongues before the body are longer than the aura's, as those behind it are. */
    private static double longer(@Nullable WrittenBody write, List<FlameStance> stances) {
        double longer = write == null ? 1.0 : 1.0 + LONGER_IN_A_WRITE * AuraFlare.stands(write);
        for (FlameStance stance : stances) {
            longer *= stance.longer();
        }
        return longer;
    }

    /** The aura goes dark round a blow, behind the body and before it. */
    private static void dark(PixelPicture picture, PixelHues hues, PixelStrokes at, boolean ahead, double cell) {
        if (ahead) {
            dim(picture, hues, at, cell);
        } else {
            takeBack(picture, hues, at, cell);
        }
    }

    /** The aura's shards and its glints, behind the body like the flame: small and dark, with one lighter cell each. */
    private static void sparks(PixelPicture picture, PixelHues hues, PixelOrder.Flame f, double cell) {
        for (RefAura.Shard shard : RefAura.shards(f.seed(), f.now(), f.height(), f.width(), f.armament())) {
            // the Stand's aura comes and goes with its cast: with it the shards, one after another
            if (f.base() <= (double) shard.k() / RefAura.SHARDS) {
                continue;
            }
            int[][] cells = RefAura.shardCells(shard);
            int left = (int) Math.ceil(shard.fade() * cells.length);
            int i = (int) Math.floor(shard.x() / cell);
            int j = (int) Math.floor(shard.y() / cell);
            for (int n = left - 1; n >= 0; n--) {
                picture.set(i + cells[n][0], j + cells[n][1], n == 0 ? hues.of(LIGHTER_CELL) : hues.deep);
            }
        }
        if (f.base() <= 0.0F) {
            return;
        }
        for (RefAura.Glint glint : RefAura.glints(f.seed(), f.now(), f.height(), f.width())) {
            int i = (int) Math.floor(glint.x() / cell);
            int j = (int) Math.floor(glint.y() / cell);
            for (int m = 1; m <= glint.arm(); m++) {
                picture.set(i + m, j, hues.deep);
                picture.set(i - m, j, hues.deep);
                picture.set(i, j + m, hues.deep);
                picture.set(i, j - m, hues.deep);
            }
            picture.set(i, j, hues.of(1.0));
        }
    }

    /**
     * The aura's own tongues and those of a write, the later over the earlier.
     *
     * @param sided on a body: their side towards the picture's middle has the ink; false in the viewer's own view
     * @param cell  in the flare's own lengths
     */
    void flame(PixelPicture picture, PixelHues hues, AuraFlare flare, boolean sided, double cell) {
        float[] packed = flare.packed();
        for (int n = 0; n < flare.count(); n++) {
            int o = n * AuraFlare.STRIDE;
            int more = o + 2 * RefAura.SPINE;
            double wide = 0.5 * packed[more] * RefAura.PX;
            if (!sided) {
                // no body hides the roots there: one that has hardly grown yet would be a block
                wide = Math.min(wide, WIDTH_OF_LENGTH * length(packed, o, RefAura.SPINE));
            }
            tongue.draw(picture, hues, packed, o, RefAura.SPINE, wide, Math.sqrt(Math.min(packed[more + 2], 1.0F)), packed[more + 3], sided,
                    cell);
        }
    }

    private static double length(float[] spine, int at, int points) {
        double length = 0.0;
        for (int o = at; o < at + 2 * (points - 1); o += 2) {
            length += Math.hypot(spine[o + 2] - spine[o], spine[o + 3] - spine[o + 1]);
        }
        return length;
    }

    /** A write's light alone, in the middle of its own picture. */
    void spark(PixelPicture picture) {
        patch(picture, PixelHues.PLAIN, 0.0F, 0.0F, 1.0F, 0.6F, 0.0F, 1.0F / 32.0F, 0L);
    }

    /** The small dark patch along a projectile: ink, and violet at its rim. */
    void haze(PixelPicture picture, PixelHues hues, PixelStrokes at, double cell) {
        if (at.hazeRadius <= 0.0F) {
            return;
        }
        double radius = 0.85 * at.hazeRadius * Math.sqrt(Math.min(1.5F * at.hazeMuch, 1.0F));
        int reach = (int) Math.ceil(1.1 * radius / cell);
        int mi = (int) Math.floor(at.hazeX / cell);
        int mj = (int) Math.floor(at.hazeY / cell);
        for (int j = mj - reach; j <= mj + reach; j++) {
            for (int i = mi - reach; i <= mi + reach; i++) {
                double x = (i + 0.5) * cell - at.hazeX;
                double y = (j + 0.5) * cell - at.hazeY;
                double along = x * at.hazeWayX + y * at.hazeWayY;
                double across = y * at.hazeWayX - x * at.hazeWayY;
                // it frays upwards
                double e = Math.hypot(along, across * (y > 0.0 ? 2.0 : 3.6)) / radius
                        + 0.9 * (RealFxTables.fbm(5.0 * x, 5.0 * y, at.hazeNumber, 2) - 0.5);
                if (e < 0.60) {
                    picture.set(i, j, e < 0.40 ? hues.ink : e < 0.50 ? hues.dusk : hues.deep);
                }
            }
        }
    }

    void strokes(PixelPicture picture, PixelHues hues, PixelStrokes strokes, double cell) {
        float[] n = strokes.numbers;
        for (int i = 0; i < strokes.count; i++) {
            int o = i * PixelStrokes.NUMBERS;
            tongue.draw(picture, hues, n, o, PixelStrokes.POINTS, n[o + 6], n[o + 7], n[o + 8], false, cell);
        }
    }

    /** Every cell of the flame round the struck place some steps deeper, fewer the farther off: its tongues stay to be seen. */
    private static void dim(PixelPicture picture, PixelHues hues, PixelStrokes at, double cell) {
        if (at.hazeRadius <= 0.0F) {
            return;
        }
        int reach = (int) Math.ceil(at.hazeRadius / cell);
        int mi = (int) Math.floor(at.hazeX / cell);
        int mj = (int) Math.floor(at.hazeY / cell);
        for (int j = mj - reach; j <= mj + reach; j++) {
            for (int i = mi - reach; i <= mi + reach; i++) {
                int colour = picture.get(i, j);
                if (colour == PixelPicture.EMPTY) {
                    continue;
                }
                double away = Math.hypot((i + 0.5) * cell - at.hazeX, (j + 0.5) * cell - at.hazeY) / at.hazeRadius;
                int steps = (int) Math.round(DIM_STEPS * at.hazeMuch * (1.0 - PixelTongue.smooth((away - 0.55) / 0.45)));
                picture.set(i, j, hues.deeper(colour, steps));
            }
        }
    }

    private static void takeBack(PixelPicture picture, PixelHues hues, PixelStrokes at, double cell) {
        if (at.hazeRadius <= 0.0F) {
            return;
        }
        int reach = (int) Math.ceil(1.3 * at.hazeRadius / cell);
        int mi = (int) Math.floor(at.hazeX / cell);
        int mj = (int) Math.floor(at.hazeY / cell);
        for (int j = mj - reach; j <= mj + reach; j++) {
            for (int i = mi - reach; i <= mi + reach; i++) {
                int colour = picture.get(i, j);
                if (colour == PixelPicture.EMPTY) {
                    continue;
                }
                double away = Math.hypot((i + 0.5) * cell - at.hazeX, (j + 0.5) * cell - at.hazeY) / at.hazeRadius;
                double ragged = 0.5 * (PixelTongue.chance(Math.floorDiv(i, 3) + at.hazeNumber, Math.floorDiv(j, 3)) - 0.5);
                double back = at.hazeMuch * (1.0 - PixelTongue.smooth((away + ragged - 0.40) / 0.60));
                if (back > INK_FROM) {
                    picture.set(i, j, PixelHues.inPlaceOf(colour, hues.ink));
                } else if (back > DEEP_FROM) {
                    picture.set(i, j, PixelHues.inPlaceOf(colour, hues.deep));
                }
            }
        }
    }

    /**
     * A small closed patch of light.
     *
     * @param right its place from the picture's middle, in blocks, as is {@code high}; {@code size}: 1 on a player's body
     * @param much  0 to 1
     * @param light how much lighter than a write's
     * @param beat  the number of the frame: its rim changes with every second
     */
    void patch(PixelPicture picture, PixelHues hues, float right, float high, float size, float much, float light, double cell, long beat) {
        double grown = Math.sqrt(Math.min(Math.max(much, 0.0F), 1.0F));
        if (grown < LEAST_GROWN) {
            return;
        }
        double wide = PATCH_WIDE * size * grown;
        double tall = PATCH_HIGH * size * grown;
        double middle = high - 0.04 * size;
        int middleI = (int) Math.round(right / cell);
        int reachI = (int) Math.ceil(1.2 * wide / cell);
        int from = (int) Math.floor((middle - 1.2 * tall) / cell);
        int to = (int) Math.ceil((middle + 1.2 * tall) / cell);
        // small numbers, or the sine they go into would have nothing left of them
        double flickers = 7.0 * Math.floorMod(Math.floorDiv(beat, 2L), 64L);
        for (int j = from; j <= to; j++) {
            for (int i = -reachI; i < reachI; i++) {
                double e = Math.hypot((i + 0.5) * cell / wide, ((j + 0.5) * cell - middle) / tall)
                        + RAGGED * (PixelTongue.chance(Math.floorDiv(i, 2) + flickers, Math.floorDiv(j, 2) + flickers) - 0.5);
                if (e < 1.0) {
                    picture.set(middleI + i, j, hues.of(1.02 + light - 0.85 * e));
                }
            }
        }
    }
}
