package rotp.addons.softandwet.client.film;

import java.util.Arrays;

/**
 * One frame's soap-film bubbles, in camera-relative world space, packed the way the film program reads them: five vec4
 * per bubble (centre and radius; style, alpha, light, seed; tint and flags; content kind and colour; wobble, film
 * thickness, progress, tint strength). A bubble drawn twice in one frame (an entity drawn again by another pass) is kept
 * once; past {@link #MAX} the farthest go first. Pure: the plain tests fill and sort it.
 */
public final class FilmQueue {
    public static final int FLOATS = 20;
    public static final int MAX = 1024;

    /** Styles: a soap film; a sheet of water; a popping film's ring; a droplet; the charged bomb. */
    public static final int SOAP = 0;
    public static final int WATER = 1;
    public static final int RING = 2;
    public static final int DROP = 3;
    public static final int CHARGED = 4;

    /** What a bubble holds, drawn faintly between its two films. */
    public static final int NONE = 0;
    public static final int STAR = 1;
    public static final int SIGHT = 2;
    public static final int FRICTION = 3;
    public static final int SOUND = 4;
    public static final int WATER_IN = 5;
    public static final int LAVA_IN = 6;
    public static final int AIR = 7;
    public static final int FIRE = 8;
    public static final int HEAT = 9;
    public static final int GAS = 10;
    public static final int CORE = 11;
    public static final int SPIN = 12;

    /** Flags: the held precise pop's target; refracts what is behind it; a life-size bubble (sag, rim). */
    public static final int TARGET = 1;
    public static final int REFRACT = 2;
    public static final int LIFE = 4;

    private float[] data = new float[64 * FLOATS];
    private long[] keys = new long[64];
    private final float[] scratch = new float[FLOATS];
    private int count;
    private int dropped;

    public void clear() {
        count = 0;
        dropped = 0;
    }

    public int count() {
        return count;
    }

    /** Bubbles refused this frame because the queue was full of nearer ones. */
    public int dropped() {
        return dropped;
    }

    public float[] data() {
        return data;
    }

    public boolean contains(long key) {
        for (int i = 0; i < count; i++) {
            if (keys[i] == key) {
                return true;
            }
        }
        return false;
    }

    /**
     * How much of a small film of {@code radius} shows with the camera {@code distance} from its centre: 0 while the
     * camera is inside it (a thin film barely shows from inside, yet costs a full-screen pass), 1 from 1.8 radii out.
     */
    public static float nearFade(double distance, float radius) {
        double t = Math.max(0.0, Math.min(1.0, (distance - radius * 0.9) / (radius * 0.9)));
        return (float) (t * t * (3.0 - 2.0 * t));
    }

    /**
     * Adds a bubble at camera-relative {@code x, y, z}; {@code key} identifies it in this frame (0: always added). Colours
     * are 0xRRGGBB; {@code light} is packed as {@link FilmPass#light} makes it. Returns whether it is drawn.
     */
    public boolean add(long key, double x, double y, double z, float radius, int style, float alpha, float light,
            float seed, int tint, float tintAmount, int flags, int content, int contentColour, float wobble,
            float filmNm, float progress) {
        if (radius <= 0 || alpha <= 0 || key != 0 && contains(key)) {
            return false;
        }
        float distance = (float) Math.sqrt(x * x + y * y + z * z);
        int at = count;
        if (count == MAX) {
            int farthest = farthest();
            if (distanceOf(farthest) <= distance) {
                dropped++;
                return false;
            }
            at = farthest;
            dropped++;
        } else {
            grow(count + 1);
            count++;
        }
        float[] s = scratch;
        s[0] = (float) x;
        s[1] = (float) y;
        s[2] = (float) z;
        s[3] = radius;
        s[4] = style;
        s[5] = Math.min(1F, alpha);
        s[6] = light;
        s[7] = seed;
        s[8] = (tint >> 16 & 255) / 255F;
        s[9] = (tint >> 8 & 255) / 255F;
        s[10] = (tint & 255) / 255F;
        s[11] = flags;
        s[12] = content;
        s[13] = (contentColour >> 16 & 255) / 255F;
        s[14] = (contentColour >> 8 & 255) / 255F;
        s[15] = (contentColour & 255) / 255F;
        s[16] = wobble;
        s[17] = filmNm;
        s[18] = progress;
        s[19] = tintAmount;
        System.arraycopy(s, 0, data, at * FLOATS, FLOATS);
        keys[at] = key;
        return true;
    }

    private void grow(int needed) {
        if (needed > keys.length) {
            int size = Math.min(MAX, Math.max(needed, keys.length * 2));
            keys = Arrays.copyOf(keys, size);
            data = Arrays.copyOf(data, size * FLOATS);
        }
    }

    private int farthest() {
        int far = 0;
        for (int i = 1; i < count; i++) {
            if (distanceOf(i) > distanceOf(far)) {
                far = i;
            }
        }
        return far;
    }

    /** Distance of bubble {@code i}'s centre from the camera. */
    public float distanceOf(int i) {
        int b = i * FLOATS;
        return (float) Math.sqrt(data[b] * data[b] + data[b + 1] * data[b + 1] + data[b + 2] * data[b + 2]);
    }

    public boolean refracts(int i) {
        return ((int) data[i * FLOATS + 11] & REFRACT) != 0;
    }

    /** Far to near, so each film is laid over what lies behind it (insertion sort: a frame holds few). */
    public void sortFarToNear() {
        float[] row = new float[FLOATS];
        for (int i = 1; i < count; i++) {
            float d = distanceOf(i);
            long key = keys[i];
            System.arraycopy(data, i * FLOATS, row, 0, FLOATS);
            int j = i - 1;
            while (j >= 0 && distanceOf(j) < d) {
                System.arraycopy(data, j * FLOATS, data, (j + 1) * FLOATS, FLOATS);
                keys[j + 1] = keys[j];
                j--;
            }
            System.arraycopy(row, 0, data, (j + 1) * FLOATS, FLOATS);
            keys[j + 1] = key;
        }
    }

    /**
     * The pixel rectangle {x0, y0, x1, y1} (exclusive ends, clamped to the target) that bubble {@code i} can cover, for a
     * camera-relative view-projection {@code m} (column-major, as JOML stores it), or null when it lies behind the camera
     * entirely; the whole target when the camera is inside or close to it.
     */
    public int[] screenRect(int i, float[] m, int width, int height) {
        int b = i * FLOATS;
        float cx = data[b];
        float cy = data[b + 1];
        float cz = data[b + 2];
        float reach = data[b + 3] * (1F + data[b + 16] * 1.5F + 0.06F) * (data[b + 4] == RING ? 2.6F : 1F);
        float d = (float) Math.sqrt(cx * cx + cy * cy + cz * cz);
        if (d < reach * 1.15F) {
            return new int[] {0, 0, width, height};
        }
        float minX = Float.MAX_VALUE;
        float minY = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE;
        float maxY = -Float.MAX_VALUE;
        int behind = 0;
        float grow = d / (float) Math.sqrt(Math.max(d * d - reach * reach, 1.0E-4F)) * reach;
        for (int corner = 0; corner < 8; corner++) {
            float px = cx + ((corner & 1) == 0 ? -grow : grow);
            float py = cy + ((corner & 2) == 0 ? -grow : grow);
            float pz = cz + ((corner & 4) == 0 ? -grow : grow);
            float w = m[3] * px + m[7] * py + m[11] * pz + m[15];
            if (w <= 1.0E-4F) {
                behind++;
                continue;
            }
            float sx = (m[0] * px + m[4] * py + m[8] * pz + m[12]) / w;
            float sy = (m[1] * px + m[5] * py + m[9] * pz + m[13]) / w;
            minX = Math.min(minX, sx);
            maxX = Math.max(maxX, sx);
            minY = Math.min(minY, sy);
            maxY = Math.max(maxY, sy);
        }
        if (behind == 8) {
            return null;
        }
        if (behind > 0) {
            return new int[] {0, 0, width, height};
        }
        int x0 = clamp((int) Math.floor((minX * 0.5F + 0.5F) * width) - 2, width);
        int y0 = clamp((int) Math.floor((minY * 0.5F + 0.5F) * height) - 2, height);
        int x1 = clamp((int) Math.ceil((maxX * 0.5F + 0.5F) * width) + 2, width);
        int y1 = clamp((int) Math.ceil((maxY * 0.5F + 0.5F) * height) + 2, height);
        return x1 > x0 && y1 > y0 ? new int[] {x0, y0, x1, y1} : null;
    }

    private static int clamp(int v, int max) {
        return Math.max(0, Math.min(max, v));
    }
}
