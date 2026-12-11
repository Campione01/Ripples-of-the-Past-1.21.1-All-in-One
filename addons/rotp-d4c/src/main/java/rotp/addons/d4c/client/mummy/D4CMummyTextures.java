package rotp.addons.d4c.client.mummy;

import java.util.HashMap;
import java.util.Map;

import javax.annotation.Nullable;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;

import rotp.addons.d4c.mummy.D4CMummyTextureCache;
import rotp.addons.d4c.mummy.D4CMummyTextureCache.Image;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.ResourceLocation;

/**
 * The dried copies on the GPU: a texture's texels are read back from the copy the game drew with (resource textures,
 * downloaded skins and maid pack textures alike), dried on the background executor and registered as dynamic
 * textures under rotp_d4c:mummy/STAGE/NAMESPACE/PATH. Render thread only.
 */
final class D4CMummyTextures implements D4CMummyTextureCache.Backend<DynamicTexture> {
    private static final int GL_TEXTURE_2D = 3553;
    private static final int GL_TEXTURE_WIDTH = 4096;
    private static final int GL_TEXTURE_HEIGHT = 4097;

    static final D4CMummyTextureCache<DynamicTexture> CACHE =
            new D4CMummyTextureCache<>(new D4CMummyTextures(), Util.backgroundExecutor());
    private static final Map<String, ResourceLocation> IDS = new HashMap<>();
    private static long ticks;

    private D4CMummyTextures() {}

    /** The dried copy to draw with, or null while it is not ready (draw with the tint). */
    @Nullable
    static ResourceLocation dried(ResourceLocation texture, int stage) {
        String id = CACHE.get(texture.getNamespace(), texture.getPath(), stage, ticks);
        return id == null ? null : IDS.computeIfAbsent(id, ResourceLocation::parse);
    }

    static boolean isAtlas(ResourceLocation texture) {
        return textures().getTexture(texture, null) instanceof TextureAtlas;
    }

    static void tick() {
        CACHE.tick(++ticks);
    }

    static void clear() {
        CACHE.clear();
        IDS.clear();
    }

    private static TextureManager textures() {
        return Minecraft.getInstance().getTextureManager();
    }

    @Override
    @Nullable
    public Object identity(String id) {
        return textures().getTexture(ResourceLocation.parse(id), null);
    }

    @Override
    @Nullable
    public Image read(String id) {
        AbstractTexture texture = textures().getTexture(ResourceLocation.parse(id), null);
        if (texture == null) {
            return null;
        }
        if (texture instanceof TextureAtlas) {
            throw new IllegalArgumentException("an atlas is not a body: " + id);
        }
        RenderSystem.bindTexture(texture.getId());
        int width = GlStateManager._getTexLevelParameter(GL_TEXTURE_2D, 0, GL_TEXTURE_WIDTH);
        int height = GlStateManager._getTexLevelParameter(GL_TEXTURE_2D, 0, GL_TEXTURE_HEIGHT);
        if (width <= 0 || height <= 0) {
            return null;
        }
        if (width > D4CMummyTextureCache.MAX_SIZE || height > D4CMummyTextureCache.MAX_SIZE) {
            return new Image(width, height, null);
        }
        int[] argb = new int[width * height];
        try (NativeImage image = new NativeImage(width, height, false)) {
            image.downloadTexture(0, false);
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    argb[y * width + x] = swapRedBlue(image.getPixelRGBA(x, y));
                }
            }
        }
        return new Image(width, height, argb);
    }

    @Override
    public DynamicTexture upload(String driedId, Image image) {
        NativeImage pixels = new NativeImage(image.width(), image.height(), false);
        int[] argb = image.argb();
        for (int y = 0; y < image.height(); y++) {
            for (int x = 0; x < image.width(); x++) {
                pixels.setPixelRGBA(x, y, swapRedBlue(argb[y * image.width() + x]));
            }
        }
        DynamicTexture texture = new DynamicTexture(pixels);
        textures().register(ResourceLocation.parse(driedId), texture);
        return texture;
    }

    @Override
    public void release(String driedId, DynamicTexture texture) {
        textures().release(ResourceLocation.parse(driedId));
        IDS.remove(driedId);
    }

    // NativeImage keeps ABGR; the look works on ARGB
    private static int swapRedBlue(int color) {
        return color & 0xFF00FF00 | (color & 0xFF) << 16 | color >> 16 & 0xFF;
    }
}
