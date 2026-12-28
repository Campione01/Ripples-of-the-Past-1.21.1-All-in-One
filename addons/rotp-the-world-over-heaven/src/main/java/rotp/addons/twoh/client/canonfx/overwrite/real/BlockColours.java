package rotp.addons.twoh.client.canonfx.overwrite.real;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.bolt.real.ElectricColours;

/** The colour of a block's dust, linear: the mean of the texture its broken pieces have, tinted as they are. */
@OnlyIn(Dist.CLIENT)
final class BlockColours {
    private static final int LEAST_ALPHA = 128;
    /** The textures' own means, the same wherever the block is: its tint may be another one in every biome. */
    private static final Map<BlockState, float[]> MEANS = new HashMap<>();

    private BlockColours() {}

    /** The means are kept until {@link #clear}, so that a running effect reads each texture once. */
    static float[] of(ClientLevel level, BlockPos pos, BlockState state) {
        Minecraft mc = Minecraft.getInstance();
        float[] c = MEANS.computeIfAbsent(state, block -> mean(mc.getBlockRenderer().getBlockModelShaper().getParticleIcon(block)))
                .clone();
        // the pieces of grass are earth, which the game does not tint either
        int tint = state.is(Blocks.GRASS_BLOCK) ? -1 : mc.getBlockColors().getColor(state, level, pos, 0);
        if (tint != -1) {
            float[] by = ElectricColours.hexLinear(tint & 0xFFFFFF);
            for (int i = 0; i < 3; i++) {
                c[i] *= by[i];
            }
        }
        return c;
    }

    private static float[] mean(TextureAtlasSprite sprite) {
        SpriteContents contents = sprite.contents();
        double[] sum = new double[3];
        int seen = 0;
        for (int y = 0; y < contents.height(); y++) {
            for (int x = 0; x < contents.width(); x++) {
                int abgr = sprite.getPixelRGBA(0, x, y);
                if (abgr >>> 24 < LEAST_ALPHA) {
                    continue;
                }
                float[] c = ElectricColours.hexLinear((abgr & 0xFF) << 16 | abgr & 0xFF00 | abgr >> 16 & 0xFF);
                for (int i = 0; i < 3; i++) {
                    sum[i] += c[i];
                }
                seen++;
            }
        }
        return seen == 0 ? WriteHues.INK.clone()
                : new float[] {(float) (sum[0] / seen), (float) (sum[1] / seen), (float) (sum[2] / seen)};
    }

    static void clear() {
        MEANS.clear();
    }
}
