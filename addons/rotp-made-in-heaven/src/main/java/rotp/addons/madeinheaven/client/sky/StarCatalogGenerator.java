package rotp.addons.madeinheaven.client.sky;

import java.util.ArrayList;
import java.util.List;

/**
 * The new universe's star field (DESIGN E.2, DECISIONS round 3: never made up at random, it follows normal celestial
 * forms and laws), one per universe from its sky seed, the same on every client. A galaxy seen from inside its disk:
 * a galactic plane about a pole drawn from the seed, most stars falling off exponentially with galactic latitude and a
 * thinner uniform halo; magnitudes from a power law, many faint and few bright; colours from a stellar population
 * weighted towards orange and yellow, shown as blackbody tints; a few compact young open clusters near the plane; and
 * a faint band of very small stars, densest towards the galactic centre, for the Milky Way. Directions are unit
 * vectors; sizes are half a star's side on the core's sky sphere of radius 100 (vanilla's 0.15 to 0.25). Pure.
 */
public final class StarCatalogGenerator {
    public static final int FIELD_STARS = 1500;
    public static final int HALO_STARS = 400;
    public static final int CLUSTERS = 6;
    public static final int BAND_STARS = 1500;
    /** The disk's fall-off in galactic latitude, and the band's spread, in degrees. */
    public static final double DISK_SCALE_DEGREES = 12.0D;
    public static final double BAND_SIGMA_DEGREES = 4.0D;
    /** Star counts grow as 10^(SLOPE m) with magnitude m, between the brightest and the faintest. */
    public static final double MAGNITUDE_SLOPE = 0.45D;
    public static final double BRIGHTEST = -1.5D;
    public static final double FAINTEST = 6.0D;

    public enum Population {
        DISK,
        HALO,
        CLUSTER,
        BAND
    }

    /** One star: direction, half-size, roll, colour 0xAARRGGBB (alpha: how bright it shows), magnitude, kelvin. */
    public record Star(
            float x,
            float y,
            float z,
            float size,
            float roll,
            int argb,
            float magnitude,
            float temperature,
            Population population) {}

    /** The catalogue of one universe, with the frame it was laid out in. */
    public record Catalog(long seed, double[] pole, double[] centre, List<double[]> clusterCentres, List<Star> stars) {}

    // Spectral classes M K G F A B: kelvin range and weight (of 100).
    private static final double[][] CLASSES = {
            {2600.0D, 3700.0D, 14.0D},
            {3700.0D, 5200.0D, 34.0D},
            {5200.0D, 6000.0D, 24.0D},
            {6000.0D, 7500.0D, 14.0D},
            {7500.0D, 10000.0D, 9.0D},
            {10000.0D, 28000.0D, 5.0D}};
    // Young open clusters: blue-white, from B to F.
    private static final double[] CLUSTER_WEIGHTS = {0.0D, 0.0D, 0.0D, 30.0D, 40.0D, 30.0D};

    private StarCatalogGenerator() {}

    public static Catalog generate(long seed) {
        SkyRandom random = new SkyRandom(seed);
        double[] pole = random.unitVector();
        double[][] frame = frame(pole, random.nextDouble() * 2.0D * Math.PI);
        double[] centre = frame[0];
        List<Star> stars = new ArrayList<>(FIELD_STARS + HALO_STARS + CLUSTERS * 60 + BAND_STARS);
        for (int i = 0; i < FIELD_STARS; i++) {
            double latitude = diskLatitude(random);
            double longitude = random.nextDouble() * 2.0D * Math.PI;
            stars.add(star(frame, longitude, latitude, magnitude(random, BRIGHTEST, FAINTEST), random,
                    temperature(random, null), Population.DISK));
        }
        for (int i = 0; i < HALO_STARS; i++) {
            double[] direction = random.unitVector();
            stars.add(star(direction, magnitude(random, BRIGHTEST, FAINTEST), random, temperature(random, null),
                    Population.HALO));
        }
        List<double[]> clusterCentres = new ArrayList<>();
        for (int c = 0; c < CLUSTERS; c++) {
            double longitude = random.nextDouble() * 2.0D * Math.PI;
            double latitude = Math.toRadians(4.0D) * -Math.log(1.0D - random.nextDouble())
                    * (random.nextBoolean() ? 1.0D : -1.0D);
            double[] clusterCentre = direction(frame, longitude, Math.max(-1.4D, Math.min(1.4D, latitude)));
            clusterCentres.add(clusterCentre);
            double radius = Math.toRadians(1.0D + random.nextDouble() * 1.5D);
            double[][] tangent = frame(clusterCentre, random.nextDouble() * 2.0D * Math.PI);
            int members = 25 + random.nextInt(31);
            for (int m = 0; m < members; m++) {
                double a = random.gaussian() * radius * 0.5D;
                double b = random.gaussian() * radius * 0.5D;
                double[] direction = normalize(new double[] {
                        clusterCentre[0] + a * tangent[0][0] + b * tangent[1][0],
                        clusterCentre[1] + a * tangent[0][1] + b * tangent[1][1],
                        clusterCentre[2] + a * tangent[0][2] + b * tangent[1][2]});
                stars.add(star(direction, magnitude(random, 3.0D, 6.5D), random,
                        temperature(random, CLUSTER_WEIGHTS), Population.CLUSTER));
            }
        }
        for (int i = 0; i < BAND_STARS; i++) {
            double latitude = Math.toRadians(BAND_SIGMA_DEGREES) * random.gaussian();
            double longitude = random.nextDouble() < 0.6D
                    ? Math.toRadians(60.0D) * random.gaussian()
                    : random.nextDouble() * 2.0D * Math.PI;
            double[] direction = direction(frame, longitude, Math.max(-1.5D, Math.min(1.5D, latitude)));
            float size = (float) (0.06D + random.nextDouble() * 0.025D);
            float alpha = (float) (0.10D + random.nextDouble() * 0.18D);
            double kelvin = temperature(random, null);
            stars.add(new Star((float) direction[0], (float) direction[1], (float) direction[2], size,
                    (float) (random.nextDouble() * 2.0D * Math.PI), argb(kelvin, alpha),
                    (float) (6.0D + random.nextDouble() * 1.5D), (float) kelvin, Population.BAND));
        }
        return new Catalog(seed, pole, centre, List.copyOf(clusterCentres), List.copyOf(stars));
    }

    /** Galactic latitude of a disk star: exponential in |b|, either side of the plane. */
    static double diskLatitude(SkyRandom random) {
        double scale = Math.toRadians(DISK_SCALE_DEGREES);
        double latitude;
        do {
            latitude = scale * -Math.log(1.0D - random.nextDouble());
        }
        while (latitude >= Math.PI / 2.0D);
        return random.nextBoolean() ? latitude : -latitude;
    }

    /** A magnitude between bright and faint, with counts growing as 10^(SLOPE m). */
    static double magnitude(SkyRandom random, double bright, double faint) {
        double low = Math.pow(10.0D, MAGNITUDE_SLOPE * bright);
        double high = Math.pow(10.0D, MAGNITUDE_SLOPE * faint);
        return Math.log10(low + random.nextDouble() * (high - low)) / MAGNITUDE_SLOPE;
    }

    static double temperature(SkyRandom random, double[] weights) {
        double total = 0.0D;
        for (int i = 0; i < CLASSES.length; i++) {
            total += weights != null ? weights[i] : CLASSES[i][2];
        }
        double roll = random.nextDouble() * total;
        int chosen = CLASSES.length - 1;
        for (int i = 0; i < CLASSES.length; i++) {
            roll -= weights != null ? weights[i] : CLASSES[i][2];
            if (roll < 0.0D) {
                chosen = i;
                break;
            }
        }
        double low = Math.log(CLASSES[chosen][0]);
        double high = Math.log(CLASSES[chosen][1]);
        return Math.exp(low + random.nextDouble() * (high - low));
    }

    /** The visible tint of a blackbody, mostly white as the eye sees stars, at full value; brightness is alpha. */
    public static int argb(double kelvin, double alpha) {
        double t = kelvin / 100.0D;
        double red = t <= 66.0D ? 255.0D : 329.698727446D * Math.pow(t - 60.0D, -0.1332047592D);
        double green = t <= 66.0D
                ? 99.4708025861D * Math.log(t) - 161.1195681661D
                : 288.1221695283D * Math.pow(t - 60.0D, -0.0755148492D);
        double blue = t >= 66.0D ? 255.0D : t <= 19.0D ? 0.0D : 138.5177312231D * Math.log(t - 10.0D) - 305.0447927307D;
        double[] rgb = {clamp(red), clamp(green), clamp(blue)};
        double saturation = 0.6D;
        double max = 0.0D;
        for (int i = 0; i < 3; i++) {
            rgb[i] = 255.0D * (1.0D - saturation) + rgb[i] * saturation;
            max = Math.max(max, rgb[i]);
        }
        int a = (int) Math.round(Math.max(0.0D, Math.min(1.0D, alpha)) * 255.0D);
        int r = (int) Math.round(rgb[0] * 255.0D / max);
        int g = (int) Math.round(rgb[1] * 255.0D / max);
        int b = (int) Math.round(rgb[2] * 255.0D / max);
        return a << 24 | r << 16 | g << 8 | b;
    }

    /** Half-size and alpha from magnitude: a magnitude-6 star 0.10 and dim, a magnitude -1.5 one about 0.29 and full. */
    static float size(double magnitude) {
        double decades = Math.max(0.0D, 0.4D * (FAINTEST - magnitude));
        return (float) (0.10D + 0.065D * decades);
    }

    static double alpha(double magnitude) {
        double decades = Math.max(0.0D, Math.min(3.0D, 0.4D * (FAINTEST - magnitude)));
        return 0.30D + 0.70D * Math.pow(decades / 3.0D, 0.8D);
    }

    /** Galactic latitude in degrees of a direction, for a catalogue's pole. */
    public static double latitudeDegrees(Star star, double[] pole) {
        double sine = star.x() * pole[0] + star.y() * pole[1] + star.z() * pole[2];
        return Math.toDegrees(Math.asin(Math.max(-1.0D, Math.min(1.0D, sine))));
    }

    public static double angleDegrees(double[] a, Star star) {
        double cosine = a[0] * star.x() + a[1] * star.y() + a[2] * star.z();
        return Math.toDegrees(Math.acos(Math.max(-1.0D, Math.min(1.0D, cosine))));
    }

    private static Star star(double[][] frame, double longitude, double latitude, double magnitude, SkyRandom random,
            double kelvin, Population population) {
        return star(direction(frame, longitude, latitude), magnitude, random, kelvin, population);
    }

    private static Star star(double[] direction, double magnitude, SkyRandom random, double kelvin,
            Population population) {
        return new Star((float) direction[0], (float) direction[1], (float) direction[2], size(magnitude),
                (float) (random.nextDouble() * 2.0D * Math.PI), argb(kelvin, alpha(magnitude)), (float) magnitude,
                (float) kelvin, population);
    }

    // frame[0] the galactic centre's direction, frame[1] the plane's other axis, frame[2] the pole
    private static double[][] frame(double[] pole, double turn) {
        double[] helper = Math.abs(pole[1]) < 0.9D ? new double[] {0.0D, 1.0D, 0.0D} : new double[] {1.0D, 0.0D, 0.0D};
        double[] u = normalize(cross(helper, pole));
        double[] v = cross(pole, u);
        double cos = Math.cos(turn);
        double sin = Math.sin(turn);
        double[] centre = {u[0] * cos + v[0] * sin, u[1] * cos + v[1] * sin, u[2] * cos + v[2] * sin};
        double[] other = cross(pole, centre);
        return new double[][] {centre, other, pole};
    }

    private static double[] direction(double[][] frame, double longitude, double latitude) {
        double cb = Math.cos(latitude);
        double a = cb * Math.cos(longitude);
        double b = cb * Math.sin(longitude);
        double c = Math.sin(latitude);
        return normalize(new double[] {
                a * frame[0][0] + b * frame[1][0] + c * frame[2][0],
                a * frame[0][1] + b * frame[1][1] + c * frame[2][1],
                a * frame[0][2] + b * frame[1][2] + c * frame[2][2]});
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    private static double[] normalize(double[] v) {
        double length = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        return new double[] {v[0] / length, v[1] / length, v[2] / length};
    }

    private static double clamp(double channel) {
        return Math.max(0.0D, Math.min(255.0D, channel));
    }

    /** splitmix64: the same stream from the same seed on every client and every Java. */
    static final class SkyRandom {
        private long state;

        SkyRandom(long seed) {
            state = seed;
        }

        long nextLong() {
            state += 0x9E3779B97F4A7C15L;
            long z = state;
            z = (z ^ z >>> 30) * 0xBF58476D1CE4E5B9L;
            z = (z ^ z >>> 27) * 0x94D049BB133111EBL;
            return z ^ z >>> 31;
        }

        double nextDouble() {
            return (nextLong() >>> 11) * 0x1.0p-53;
        }

        boolean nextBoolean() {
            return nextLong() < 0L;
        }

        int nextInt(int bound) {
            return (int) Math.floorMod(nextLong(), (long) bound);
        }

        double gaussian() {
            double u = Math.max(1.0E-12D, nextDouble());
            double v = nextDouble();
            return Math.sqrt(-2.0D * Math.log(u)) * Math.cos(2.0D * Math.PI * v);
        }

        double[] unitVector() {
            double z = nextDouble() * 2.0D - 1.0D;
            double angle = nextDouble() * 2.0D * Math.PI;
            double r = Math.sqrt(1.0D - z * z);
            return new double[] {r * Math.cos(angle), r * Math.sin(angle), z};
        }
    }
}
