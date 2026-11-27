package rotp.core.client.entityrender.stand.aura;

import rotp.core.core.JojoMod;
import com.mojang.blaze3d.platform.NativeImage;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.ResourceLocation;

/**
 * The mist puff's soft shape, made on the client: four 64 x 64 tiles, each a Gaussian disc broken by its own
 * low-frequency value noise (the aura shaders' hash), white, its alpha the shape over {@link #PEAK}.
 */
final class StandAuraMistTexture {
    static final int TILE = 64;
    static final float NOISE_BASE = 0.55F;
    static final float NOISE_SPAN = 0.7F;
    static final float PEAK = NOISE_BASE + NOISE_SPAN;

    private StandAuraMistTexture() {}

    static ResourceLocation id() {
        ResourceLocation location = JojoMod.resLoc("stand_aura_fx/mist_puff");
        TextureManager textures = Minecraft.getInstance().getTextureManager();
        AbstractTexture existing = textures.getTexture(location, null);
        if (existing == null) {
            NativeImage image = new NativeImage(TILE * 2, TILE * 2, false);
            for (int y = 0; y < TILE * 2; y++) {
                for (int x = 0; x < TILE * 2; x++) {
                    int tile = (y / TILE) * 2 + x / TILE;
                    float du = ((x % TILE) + 0.5F) / TILE * 2.0F - 1.0F;
                    float dv = ((y % TILE) + 0.5F) / TILE * 2.0F - 1.0F;
                    int alpha = Math.round(alpha(tile, du, dv) * 255.0F);
                    image.setPixelRGBA(x, y, alpha << 24 | 0xFFFFFF);
                }
            }
            textures.register(location, new DynamicTexture(image));
        }
        return location;
    }

    /** Tile {@code tile}'s alpha at (du, dv), -1 to 1 across the puff. */
    static float alpha(int tile, float du, float dv) {
        double radius = Math.sqrt(du * du + dv * dv);
        if (radius >= 1.0D) {
            return 0.0F;
        }
        int seed = tile * 31 + 7;
        double noise = noise(du * 1.1D + (seed % 97) * 0.37D, dv * 1.1D + (seed % 89) * 0.53D);
        double shape = Math.exp(-(radius * 1.9D) * (radius * 1.9D)) * (NOISE_BASE + NOISE_SPAN * noise);
        return (float) Math.min(1.0D, Math.max(0.0D, shape / PEAK));
    }

    /**
     * The texture corners (u, v pairs) of a puff, counter-clockwise from (-1, -1): its tile by its seed, and one of
     * eight turns and flips, so that neighbouring puffs do not repeat.
     */
    static float[] tileCorners(int seed) {
        int tile = seed & 3;
        float u0 = (tile & 1) * 0.5F;
        float v0 = (tile >> 1) * 0.5F;
        float[][] corners = {{u0, v0}, {u0 + 0.5F, v0}, {u0 + 0.5F, v0 + 0.5F}, {u0, v0 + 0.5F}};
        int turn = (seed >>> 2) & 3;
        boolean flip = ((seed >>> 4) & 1) != 0;
        float[] result = new float[8];
        for (int corner = 0; corner < 4; corner++) {
            int source = flip ? (3 - corner + turn) & 3 : (corner + turn) & 3;
            result[corner * 2] = corners[source][0];
            result[corner * 2 + 1] = corners[source][1];
        }
        return result;
    }

    /** Two octaves of the aura shaders' value noise (hashValue / noiseValue), 0 to 1. */
    static double noise(double x, double y) {
        return 0.65D * valueNoise(x, y) + 0.35D * valueNoise(x * 2.03D + 11.3D, y * 2.03D + 11.3D);
    }

    private static double valueNoise(double x, double y) {
        double ix = Math.floor(x);
        double iy = Math.floor(y);
        double fx = x - ix;
        double fy = y - iy;
        double a = hash(ix, iy);
        double b = hash(ix + 1.0D, iy);
        double c = hash(ix, iy + 1.0D);
        double d = hash(ix + 1.0D, iy + 1.0D);
        double ux = fx * fx * (3.0D - 2.0D * fx);
        double uy = fy * fy * (3.0D - 2.0D * fy);
        return a + (b - a) * ux + (c - a) * uy * (1.0D - ux) + (d - b) * ux * uy;
    }

    private static double hash(double x, double y) {
        double px = fract(x * 123.34D);
        double py = fract(y * 456.21D);
        double d = px * (px + 45.32D) + py * (py + 45.32D);
        px += d;
        py += d;
        return fract(px * py);
    }

    private static double fract(double value) {
        return value - Math.floor(value);
    }
}
