package rotp.addons.anubis.client.render;

import java.io.IOException;
import java.io.InputStream;
import java.util.Optional;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.Mth;

/** The picture on the faces of a sword. Places in it are those the corners of a face have. */
interface Skin {
    int SEEN_FROM_ALPHA = 26;
    Logger LOGGER = LogUtils.getLogger();

    /** How many texels lie between two places that are so far apart, along the side that has more of them. */
    float texels(float us, float vs);

    /** As the game packs its pictures: alpha in the highest byte, then blue, green and red. */
    int abgr(float u, float v);

    static boolean isSeen(int abgr) {
        return abgr >>> 24 >= SEEN_FROM_ALPHA;
    }

    static Skin of(TextureAtlasSprite sprite) {
        int wide = sprite.contents().width();
        int high = sprite.contents().height();
        return new Skin() {
            @Override
            public float texels(float us, float vs) {
                return Math.max(Math.abs(us) / (sprite.getU1() - sprite.getU0()) * wide, Math.abs(vs) / (sprite.getV1() - sprite.getV0()) * high);
            }

            @Override
            public int abgr(float u, float v) {
                return sprite.getPixelRGBA(0, Mth.clamp(Mth.floor(sprite.getUOffset(u) * wide), 0, wide - 1),
                        Mth.clamp(Mth.floor(sprite.getVOffset(v) * high), 0, high - 1));
            }
        };
    }

    /** Null when no file has it: an atlas, or a picture that is made while the game runs. Takes a while; ask once and keep it. */
    @Nullable
    static Skin read(ResourceLocation picture) {
        Optional<Resource> file = Minecraft.getInstance().getResourceManager().getResource(picture);
        if (file.isEmpty()) {
            return null;
        }
        try (InputStream in = file.get().open(); NativeImage image = NativeImage.read(in)) {
            int wide = image.getWidth();
            int high = image.getHeight();
            int[] texels = new int[wide * high];
            for (int i = 0; i < texels.length; i++) {
                texels[i] = image.getPixelRGBA(i % wide, i / wide);
            }
            return new Skin() {
                @Override
                public float texels(float us, float vs) {
                    return Math.max(Math.abs(us) * wide, Math.abs(vs) * high);
                }

                @Override
                public int abgr(float u, float v) {
                    return texels[Math.floorMod(Mth.floor(v * high), high) * wide + Math.floorMod(Mth.floor(u * wide), wide)];
                }
            };
        } catch (IOException unreadable) {
            LOGGER.warn("The picture {} cannot be read; nobody knows where a sword with it can be seen through", picture, unreadable);
            return null;
        }
    }
}
