package rotp.addons.anubis.client.render;

import net.minecraft.client.renderer.LightTexture;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;

/** Colours as 0xRRGGBB, and light as the game packs it. */
final class Tones {
    static final int WHITE = 0xFFFFFF;

    private Tones() {}

    static int mix(int from, int to, float share) {
        float by = Mth.clamp(share, 0, 1);
        return Math.round(Mth.lerp(by, FastColor.ARGB32.red(from), FastColor.ARGB32.red(to))) << 16
                | Math.round(Mth.lerp(by, FastColor.ARGB32.green(from), FastColor.ARGB32.green(to))) << 8
                | Math.round(Mth.lerp(by, FastColor.ARGB32.blue(from), FastColor.ARGB32.blue(to)));
    }

    static int argb(int rgb, float alpha) {
        return Mth.clamp(Math.round(alpha * 255), 0, 255) << 24 | rgb & 0xFFFFFF;
    }

    /** The light of the world, or its own where that is brighter. */
    static int atLeast(int packedLight, int blockLight) {
        return LightTexture.pack(Math.max(LightTexture.block(packedLight), Mth.clamp(blockLight, 0, 15)), LightTexture.sky(packedLight));
    }
}
