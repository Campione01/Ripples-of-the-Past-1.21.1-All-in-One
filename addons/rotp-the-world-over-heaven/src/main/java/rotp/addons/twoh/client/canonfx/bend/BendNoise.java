package rotp.addons.twoh.client.canonfx.bend;

/** The noise of the bending, the same as in shaders/include/bend_noise.glsl. Pure. */
final class BendNoise {
    private BendNoise() {}

    /** Gradient noise, about -0.7 to 0.7, one bump to a unit. */
    static float at(float x, float y, int seed) {
        int cellX = (int) Math.floor(x);
        int cellY = (int) Math.floor(y);
        float fx = x - cellX;
        float fy = y - cellY;
        float u = eased(fx);
        float low = corner(cellX, cellY, fx, fy, seed) * (1.0F - u) + corner(cellX + 1, cellY, fx - 1.0F, fy, seed) * u;
        float high = corner(cellX, cellY + 1, fx, fy - 1.0F, seed) * (1.0F - u)
                + corner(cellX + 1, cellY + 1, fx - 1.0F, fy - 1.0F, seed) * u;
        return low + (high - low) * eased(fy);
    }

    private static float eased(float f) {
        return f * f * f * (f * (f * 6.0F - 15.0F) + 10.0F);
    }

    private static float corner(int cellX, int cellY, float offX, float offY, int seed) {
        int h = cellX * 374761393 + cellY * 668265263 + seed * 1274126177;
        h = (h ^ h >>> 13) * 1274126177;
        double angle = ((h ^ h >>> 16) & 0xFFFF) / 65536.0 * 2.0 * Math.PI;
        return (float) (Math.cos(angle) * offX + Math.sin(angle) * offY);
    }
}
