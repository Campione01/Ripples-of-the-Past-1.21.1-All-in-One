package rotp.addons.twoh.client.canonfx.infuse;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.lwjgl.opengl.GL11;
import org.slf4j.Logger;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.core.util.mod.LogOnce;

/**
 * The colours of an entity's dust (CANON-FX.md 3.8): sixteen opaque texels of its own texture, read once per texture.
 * A texture from the resources is read from them, one made in memory from its pixels, any other (a skin downloaded for an
 * online player) back from the GPU once, on the render thread. A player's colours come from the parts of the skin that
 * are seen (the fronts of head, body, arms and legs, and their outer layer), since the downloader makes the unused
 * corners of a skin opaque. Only a texture that has no image yet (a skin still downloading) gives grey-brown, and it is
 * read again the next time.
 */
@OnlyIn(Dist.CLIENT)
final class DustPalette {
    static final int[] FALLBACK = {0x6B5B4E, 0x8A7A6A, 0x4E4238, 0x9C8C78, 0x5E5046, 0x7A6A5C};
    /** x, y, w, h in a 64 x 64 skin: the fronts seen of the head, body, arms and legs (3 wide: slim arms), then the outer layer. */
    static final int[][] SKIN_REGIONS = {
            {8, 8, 8, 8}, {20, 20, 8, 12}, {44, 20, 3, 12}, {36, 52, 3, 12}, {4, 20, 4, 12}, {20, 52, 4, 12},
            {40, 8, 8, 8}, {20, 36, 8, 12}, {44, 36, 3, 12}, {52, 52, 3, 12}, {4, 36, 4, 12}, {4, 52, 4, 12}};
    static final int MAX_TEXELS = 1024 * 1024;
    private static final int SIZE = 16;
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<ResourceLocation, int[]> CACHE = new HashMap<>();

    private DustPalette() {}

    static int[] of(Entity entity) {
        Minecraft mc = Minecraft.getInstance();
        EntityRenderer<? super Entity> renderer = mc.getEntityRenderDispatcher().getRenderer(entity);
        if (renderer == null) {
            return FALLBACK;
        }
        ResourceLocation texture;
        try {
            texture = renderer.getTextureLocation(entity);
        } catch (RuntimeException e) {
            LogOnce.debug(LOGGER, renderer.getClass(), "Renderer {} gave no texture; plain dust is used",
                    renderer.getClass().getName(), e);
            return FALLBACK;
        }
        return texture == null ? FALLBACK : ofTexture(texture, entity instanceof AbstractClientPlayer);
    }

    /** A texture's palette (a player's skin when {@code skin}), cached once read. */
    static int[] ofTexture(ResourceLocation texture, boolean skin) {
        int[] cached = CACHE.get(texture);
        if (cached != null) {
            return cached;
        }
        int[] read = load(texture, skin ? SKIN_REGIONS : null);
        if (read == null) {
            return FALLBACK;
        }
        CACHE.put(texture, read);
        return read;
    }

    /** The texture's palette, or null when it has no image yet. */
    private static int[] load(ResourceLocation texture, int[][] regions) {
        Minecraft mc = Minecraft.getInstance();
        Optional<Resource> resource = mc.getResourceManager().getResource(texture);
        if (resource.isPresent()) {
            try (InputStream in = resource.get().open(); NativeImage image = NativeImage.read(in)) {
                return sample(image, regions);
            } catch (Exception e) {
                LOGGER.debug("Canon FX: no dust palette from {}", texture, e);
                return FALLBACK;
            }
        }
        AbstractTexture loaded = mc.getTextureManager().getTexture(texture, null);
        if (loaded instanceof DynamicTexture dynamic && dynamic.getPixels() != null) {
            return sample(dynamic.getPixels(), regions);
        }
        if (loaded == null || !RenderSystem.isOnRenderThread()) {
            return null;
        }
        NativeImage image = readBack(loaded.getId());
        if (image == null) {
            return null;
        }
        try (image) {
            return sample(image, regions);
        }
    }

    /**
     * The texture's level 0 read back from the GPU (render thread only), the texture binding left as it was; null when it
     * has no image yet or is larger than {@link #MAX_TEXELS}. The caller closes the image.
     */
    static NativeImage readBack(int textureId) {
        int previous = GlStateManager._getInteger(GL11.GL_TEXTURE_BINDING_2D);
        GlStateManager._bindTexture(textureId);
        try {
            int width = GlStateManager._getTexLevelParameter(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
            int height = GlStateManager._getTexLevelParameter(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
            if (width <= 0 || height <= 0 || (long) width * height > MAX_TEXELS) {
                return null;
            }
            NativeImage image = new NativeImage(NativeImage.Format.RGBA, width, height, false);
            image.downloadTexture(0, false);
            return image;
        } finally {
            GlStateManager._bindTexture(previous);
        }
    }

    /**
     * Opaque texels in reading order (inside the regions, scaled to the image's width, when given), sixteen of them evenly
     * spread; ABGR to RGB.
     */
    static int[] sample(NativeImage image, int[][] regions) {
        List<Integer> opaque = new ArrayList<>();
        if (regions == null) {
            collect(image, 0, 0, image.getWidth(), image.getHeight(), opaque);
        } else {
            int scale = Math.max(1, image.getWidth() / 64);
            for (int[] r : regions) {
                collect(image, r[0] * scale, r[1] * scale, r[2] * scale, r[3] * scale, opaque);
            }
        }
        if (opaque.isEmpty()) {
            return FALLBACK;
        }
        int[] out = new int[SIZE];
        for (int i = 0; i < SIZE; i++) {
            int abgr = opaque.get((int) ((long) i * opaque.size() / SIZE));
            out[i] = (abgr & 0xFF) << 16 | ((abgr >> 8) & 0xFF) << 8 | ((abgr >> 16) & 0xFF);
        }
        return out;
    }

    private static void collect(NativeImage image, int x0, int y0, int w, int h, List<Integer> out) {
        for (int y = y0; y < Math.min(image.getHeight(), y0 + h); y++) {
            for (int x = x0; x < Math.min(image.getWidth(), x0 + w); x++) {
                int abgr = image.getPixelRGBA(x, y);
                if ((abgr >>> 24) > 128) {
                    out.add(abgr);
                }
            }
        }
    }

    static void clear() {
        CACHE.clear();
    }
}
