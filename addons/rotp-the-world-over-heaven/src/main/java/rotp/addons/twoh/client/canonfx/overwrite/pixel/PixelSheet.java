package rotp.addons.twoh.client.canonfx.overwrite.pixel;

import static org.lwjgl.opengl.GL11C.GL_RGBA;
import static org.lwjgl.opengl.GL11C.GL_TEXTURE_2D;
import static org.lwjgl.opengl.GL11C.GL_TEXTURE_BINDING_2D;
import static org.lwjgl.opengl.GL11C.GL_UNSIGNED_BYTE;
import static org.lwjgl.opengl.GL11C.glGetInteger;

import java.nio.IntBuffer;

import org.jetbrains.annotations.Nullable;
import org.lwjgl.BufferUtils;

import com.mojang.blaze3d.platform.TextureUtil;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.gl.GlUnpack;

/**
 * The one texture all pictures lie on, each in a place of its own, so that all of them are one batch. It is drawn with the
 * beacon beam's solid type, the pixel aura's: a shader pack shows both alike; only the veils before the bodies are seen
 * through ({@link PixelBodies}). Render thread only.
 */
@OnlyIn(Dist.CLIENT)
final class PixelSheet {
    static final int WIDTH = 1024;
    static final int HEIGHT = 1536;
    static final ResourceLocation ID = TheWorldOverHeavenAddon.id("dynamic/pixel_flames");
    static final RenderType TYPE = RenderType.beaconBeam(ID, false);
    /** Whole rows of cells: no padding. */
    private static final int ALIGNMENT = 4;

    /** Where a picture lies: its lower left cell, in texels. */
    record Place(int u, int v) {}

    private static final class Sheet extends AbstractTexture {
        @Override
        public void load(ResourceManager resources) {
            // nothing of it is in a file, and a reload leaves what is on it
        }
    }

    @Nullable private Sheet sheet;
    private IntBuffer staging = BufferUtils.createIntBuffer(128 * 160);

    /** The texture of its type is made before the first picture is laid. */
    void upload(Place place, PixelPicture picture) {
        RenderSystem.assertOnRenderThread();
        int before = glGetInteger(GL_TEXTURE_BINDING_2D);
        try {
            if (sheet == null) {
                sheet = new Sheet();
                Minecraft.getInstance().getTextureManager().register(ID, sheet);
                TextureUtil.prepareImage(sheet.getId(), WIDTH, HEIGHT);
            }
            if (staging.capacity() < picture.colours.length) {
                staging = BufferUtils.createIntBuffer(picture.colours.length);
            }
            staging.clear();
            staging.put(picture.colours).flip();
            sheet.bind();
            GlUnpack.texSubImage2D(GL_TEXTURE_2D, 0, place.u(), place.v(), picture.width, picture.height, GL_RGBA, GL_UNSIGNED_BYTE,
                    staging, ALIGNMENT);
        } finally {
            RenderSystem.bindTexture(before);
        }
    }

    /** Its GL name, 0 before the first picture. */
    int texture() {
        return sheet == null ? 0 : sheet.getId();
    }

    static VertexConsumer buffer(MultiBufferSource buffers) {
        return buffers.getBuffer(TYPE);
    }

    static void lay(VertexConsumer out, PixelPlane plane, Place place, PixelPicture picture) {
        plane.lay(out, picture, place.u(), place.v(), 1.0F / WIDTH, 1.0F / HEIGHT);
    }

    /** One corner of a face that is no part of a picture's plane; {@code u} and {@code v} in texels, full bright. */
    static void corner(VertexConsumer out, PoseStack.Pose pose, float x, float y, float z, float u, float v, int argb) {
        out.addVertex(pose, x, y, z).setColor(argb).setUv(u / WIDTH, v / HEIGHT).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightTexture.FULL_BRIGHT).setNormal(pose, 0.0F, 1.0F, 0.0F);
    }

    void close() {
        if (sheet != null) {
            Minecraft.getInstance().getTextureManager().release(ID);
            sheet = null;
        }
    }
}
