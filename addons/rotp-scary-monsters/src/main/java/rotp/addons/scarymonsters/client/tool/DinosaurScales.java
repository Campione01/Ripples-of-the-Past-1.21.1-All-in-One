package rotp.addons.scarymonsters.client.tool;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The scales of a dinosaurized item (owner, 12-27: on every tool, not filled in, a little sparse), computed from its own texture: single
 * ones in loose groups, rather toward the grip than toward the point, so that the item's own picture is seen between them. Pure, as
 * {@link DinosaurTeeth} is.
 */
public final class DinosaurScales {
    /** How wide the game's own textures are: of an item, and of armour that is worn. */
    public static final int ITEM = 16;
    public static final int ARMOUR = 64;
    /** The skin of the half dragon, light to dark. */
    public static final int LIGHT = 0xFF94D1C0;
    public static final int MIDDLE = 0xFF62AAA7;
    public static final int LOW = 0xFF46737A;
    public static final int GAP = 0xFF2B5A5F;
    /** This share of the item is under scales. */
    public static final float COVERS = 0.25F;
    /** Texels of a scale for each of the game's own, however fine the texture is that a resource pack gives. */
    private static final int FINE = 2;
    private static final int SCALE = 3;
    /** Of every scale at least this share has to lie on the item. */
    private static final float LIES_ON_IT = 0.75F;
    /** From here on toward the point of a tool there are none. */
    private static final float FREE_FROM = 0.85F;

    /** Which way the points of the scales look; those of a tool look away from the grip. */
    private enum Way {
        UP_RIGHT, UP_LEFT, DOWN;

        /** A scale is a square that stands on its corner, seen along the tool: so both of its sides are steps toward the point. */
        int one(int x, int y, int height) {
            return switch (this) {
                case UP_RIGHT -> x;
                case UP_LEFT -> 4 * height - x;
                case DOWN -> Math.floorDiv(x + y, 2);
            };
        }

        int other(int x, int y, int height) {
            return this == DOWN ? Math.floorDiv(4 * height + y - x, 2) : height - 1 - y;
        }
    }

    /** Where a scale can be. */
    private static final class Place {
        final int one;
        final int other;
        int texels;
        int on;
        int inside;

        Place(int one, int other) {
            this.one = one;
            this.other = other;
        }

        int along() {
            return one + other;
        }
    }

    private DinosaurScales() {}

    /** How many times finer than the texture the layer with the scales is. @param usual {@link #ITEM} or {@link #ARMOUR} */
    public static int finer(int width, int usual) {
        return Math.max(1, FINE * usual / width);
    }

    /**
     * @param argb the item's texture
     * @param teeth its layer of teeth, of the same size: no scale lies on one
     * @param usual {@link #ITEM}, or {@link #ARMOUR} for what is worn: that does not lie across its texture as a tool does
     * @return teeth and scales in one layer, {@link #finer} times as wide and high as the texture
     */
    public static int[] withTeeth(int[] argb, int[] teeth, int width, int height, int usual) {
        int finer = finer(width, usual);
        int[] out = overlay(argb, teeth, width, height, usual);
        for (int i = 0; i < out.length; i++) {
            int tooth = teeth[i / (width * finer) / finer * width + i % (width * finer) / finer];
            if (DinosaurTeeth.alpha(tooth) != 0) out[i] = tooth;
        }
        return out;
    }

    /** The scales alone, as {@link #withTeeth} has them. */
    static int[] overlay(int[] argb, int[] teeth, int width, int height, int usual) {
        int finer = finer(width, usual);
        // so many texels of the layer are one of a scale
        int unit = Math.max(1, width * finer / (FINE * usual));
        int w = Math.ceilDiv(width * finer, unit);
        int h = Math.ceilDiv(height * finer, unit);
        boolean[] item = new boolean[w * h];
        boolean[] free = new boolean[w * h];
        int size = 0;
        for (int i = 0; i < item.length; i++) {
            int at = i / w * unit / finer * width + i % w * unit / finer;
            item[i] = DinosaurTeeth.alpha(argb[at]) >= DinosaurTeeth.ALPHA_MIN;
            free[i] = item[i] && DinosaurTeeth.alpha(teeth[at]) == 0;
            size += item[i] ? 1 : 0;
        }
        Way way = usual == ARMOUR ? Way.DOWN : way(item, w, h);
        Map<Long, Place> chosen = choose(way, item, free, w, h, Math.round(COVERS * size));
        int[] out = new int[width * finer * height * finer];
        for (int i = 0; i < out.length; i++) {
            int x = i % (width * finer) / unit, y = i / (width * finer) / unit;
            int one = way.one(x, y, h), other = way.other(x, y, h);
            Place place = chosen.get(key(Math.floorDiv(one, SCALE), Math.floorDiv(other, SCALE)));
            // the finer texel can lie on another of the texture's than the one its scale was chosen by
            int at = i / (width * finer) / finer * width + i % (width * finer) / finer;
            boolean seen = DinosaurTeeth.alpha(argb[at]) >= DinosaurTeeth.ALPHA_MIN && DinosaurTeeth.alpha(teeth[at]) == 0;
            if (place != null && seen) out[i] = colour(Math.floorMod(one, SCALE), Math.floorMod(other, SCALE), place);
        }
        return out;
    }

    /** @param texels so many of them are to be covered */
    private static Map<Long, Place> choose(Way way, boolean[] item, boolean[] free, int width, int height, int texels) {
        Map<Long, Place> places = new HashMap<>();
        for (int i = 0; i < item.length; i++) {
            int x = i % width, y = i / width;
            int one = Math.floorDiv(way.one(x, y, height), SCALE), other = Math.floorDiv(way.other(x, y, height), SCALE);
            Place place = places.computeIfAbsent(key(one, other), key -> new Place(one, other));
            place.texels++;
            if (free[i]) {
                place.on++;
                if (inside(item, width, height, x, y)) place.inside++;
            }
        }
        List<Place> there = new ArrayList<>(places.values());
        there.removeIf(place -> place.on < LIES_ON_IT * place.texels);
        int first = there.stream().mapToInt(Place::along).min().orElse(0);
        float length = Math.max(1, there.stream().mapToInt(Place::along).max().orElse(0) - first);
        there.sort(Comparator.<Place>comparingDouble(place -> rank(place, way == Way.DOWN ? 0.5F : (place.along() - first) / length))
                .thenComparingInt(place -> place.one).thenComparingInt(place -> place.other));
        Map<Long, Place> chosen = new HashMap<>();
        for (Place place : there) {
            if (texels <= 0) break;
            if (way != Way.DOWN && place.along() - first > FREE_FROM * length || closesSquare(chosen, place)) continue;
            chosen.put(key(place.one, place.other), place);
            texels -= place.on;
        }
        return chosen;
    }

    /** Four of them that lie together would be a patch without a gap. */
    private static boolean closesSquare(Map<Long, Place> chosen, Place place) {
        for (int one = -1; one <= 1; one += 2) {
            for (int other = -1; other <= 1; other += 2) {
                if (chosen.containsKey(key(place.one + one, place.other)) && chosen.containsKey(key(place.one, place.other + other))
                        && chosen.containsKey(key(place.one + one, place.other + other))) return true;
            }
        }
        return false;
    }

    /** The lowest ones are there: loose groups of some four scales, on their rim single ones. */
    private static float rank(Place place, float toPoint) {
        float group = noise(place.one / 1.9F + 7, place.other / 1.9F + 3);
        float single = part(place.one * 7919 + place.other, 3);
        float inside = (float) place.inside / place.on;
        return 0.5F * group + 0.5F * single + 0.12F * toPoint - 0.25F * inside;
    }

    /** Dark where it comes out from under the one before, light along the two sides of its point. */
    private static int colour(int one, int other, Place place) {
        int out = Math.max(one, other);
        if (out == SCALE - 1) {
            if (one == 0 || other == 0) return LOW;
            return part(place.one * 911 + place.other * 57, 41) < 0.3F ? MIDDLE : LIGHT;
        }
        return out == 0 ? GAP : one == other ? MIDDLE : LOW;
    }

    /** Tools lie from one corner to the other; what does not is taken as lying upright. */
    private static Way way(boolean[] item, int width, int height) {
        double n = 0, sx = 0, sy = 0, sxx = 0, syy = 0, sxy = 0;
        for (int i = 0; i < item.length; i++) {
            if (!item[i]) continue;
            int x = i % width, y = i / width;
            n++;
            sx += x;
            sy += y;
            sxx += x * x;
            syy += y * y;
            sxy += x * y;
        }
        if (n == 0) return Way.DOWN;
        double both = sxy / n - sx / n * sy / n;
        double lean = both / Math.sqrt(Math.max(1e-6, (sxx / n - sx / n * sx / n) * (syy / n - sy / n * sy / n)));
        return lean < -0.3 ? Way.UP_RIGHT : lean > 0.3 ? Way.UP_LEFT : Way.DOWN;
    }

    private static boolean inside(boolean[] item, int width, int height, int x, int y) {
        for (int dy = -2; dy <= 2; dy += 2) {
            for (int dx = -2; dx <= 2; dx += 2) {
                int nx = x + dx, ny = y + dy;
                if (nx < 0 || ny < 0 || nx >= width || ny >= height || !item[ny * width + nx]) return false;
            }
        }
        return true;
    }

    private static long key(int one, int other) {
        return (long) one << 32 | other & 0xFFFFFFFFL;
    }

    /** 0 to 1, the same every time. */
    private static float part(int seed, int salt) {
        int hash = seed * 0x9E3779B9 + salt * 0x7F4A7C15;
        hash = (hash ^ hash >>> 15) * 0x2C1B3C6D;
        hash = (hash ^ hash >>> 12) * 0x297A2D39;
        return ((hash ^ hash >>> 15) >>> 8) / (float) (1 << 24);
    }

    /** 0 to 1, without a jump. */
    private static float noise(float x, float y) {
        int left = (int) Math.floor(x), low = (int) Math.floor(y);
        float a = smooth(x - left), b = smooth(y - low);
        float near = at(left, low) + a * (at(left + 1, low) - at(left, low));
        float far = at(left, low + 1) + a * (at(left + 1, low + 1) - at(left, low + 1));
        return near + b * (far - near);
    }

    private static float at(int x, int y) {
        return part(x * 73856093 ^ y * 19349663, 0);
    }

    private static float smooth(float share) {
        return share * share * (3 - 2 * share);
    }
}
