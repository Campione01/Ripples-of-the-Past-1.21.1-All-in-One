package rotp.addons.twoh.client.overwrite.fx.preview;

import static org.lwjgl.opengl.GL33C.*;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.function.Function;
import java.util.function.IntConsumer;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.core.client.postfx.PostFxGl;
import rotp.core.client.postfx.PostFxProgram;

/**
 * Lays a preview into the picture. It has a depth of its own, filled with the scene's before each picture: what comes back
 * writes itself into that first and is then coloured only where it is nearest, so it is one body, and the scene's own depth
 * stays as it was for all that is drawn after it. Faces that lie in one another, such as the turf on the side of a grass
 * block, count once: a stencil bit keeps the first. Its colours are sums of plain and added parts in one go, premultiplied.
 * Render thread, with the GL state saved around every call.
 */
final class PreviewPass {
    private static final int UNIT_BLOCKS = 0;
    private static final int UNIT_LIGHT = 1;
    private static final int UNIT_SCENE = 0;
    /** A pack moves its picture by parts of a pixel, and its depth with it: faces laid over others need room for that. */
    private static final float PACK_OFFSET_SLOPE = -2;
    private static final float PACK_OFFSET_UNITS = -16;
    private static final int THERE_BIT = 1;
    private static final int COMING_BIT = 2;

    private final PostFxProgram blocks;
    private final PostFxProgram scene;
    private final int emptyVertexArray;
    private final int atlasSampler;
    private final int plainSampler;
    private final int lightSampler;
    private int framebuffer;
    private int depth;
    private int colour;
    private int width;
    private int height;

    /**
     * What a frame looks like.
     *
     * @param sceneDepth the texture with the scene's depth, of the size of the main target
     * @param filledX    the part of it that is in use, to the side and
     * @param filledY    upwards; 1 without an upscaler
     * @param isPack     whether it is a shader pack's
     * @param lightmap   the texture that turns block light and sky light into colours
     * @param pulse      from -1 to 1
     */
    record Frame(Matrix4f modelView, Matrix4f projection, Vec3 camera, int sceneDepth, float filledX, float filledY, boolean isPack,
            int lightmap, float pulse) {}

    PreviewPass(ResourceManager resources) {
        Function<String, String> files = PostFxProgram.resources(resources, TheWorldOverHeavenAddon.MOD_ID, "program");
        blocks = PostFxProgram.build("area_preview", "area_preview.vsh", "area_preview.fsh",
                List.of("Position", "UV", "Colour", "Facts"), files);
        scene = PostFxProgram.build("area_preview_scene", "area_preview_scene.vsh", "area_preview_scene.fsh", List.of(), files);
        emptyVertexArray = glGenVertexArrays();
        atlasSampler = sampler(GL_NEAREST_MIPMAP_LINEAR, GL_NEAREST);
        plainSampler = sampler(GL_NEAREST, GL_NEAREST);
        lightSampler = sampler(GL_LINEAR, GL_LINEAR);
    }

    private static int sampler(int smaller, int larger) {
        int sampler = glGenSamplers();
        glSamplerParameteri(sampler, GL_TEXTURE_MIN_FILTER, smaller);
        glSamplerParameteri(sampler, GL_TEXTURE_MAG_FILTER, larger);
        glSamplerParameteri(sampler, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glSamplerParameteri(sampler, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        return sampler;
    }

    /** Whether the target of this pass fits the main one; after a change of its size it does not for one frame. */
    boolean fits(RenderTarget main) {
        return framebuffer != 0 && colour == main.getColorTextureId() && width == main.width && height == main.height;
    }

    void fit(RenderTarget main) {
        releaseTarget();
        width = main.width;
        height = main.height;
        colour = main.getColorTextureId();
        glActiveTexture(GL_TEXTURE0);
        glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
        depth = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, depth);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_DEPTH32F_STENCIL8, width, height, 0, GL_DEPTH_STENCIL,
                GL_FLOAT_32_UNSIGNED_INT_24_8_REV, (ByteBuffer) null);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        framebuffer = PostFxGl.framebuffer(colour);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_STENCIL_ATTACHMENT, GL_TEXTURE_2D, depth, 0);
        int status = glCheckFramebufferStatus(GL_FRAMEBUFFER);
        if (status != GL_FRAMEBUFFER_COMPLETE) {
            throw new IllegalStateException("framebuffer with a depth incomplete: 0x" + Integer.toHexString(status));
        }
    }

    void releaseTarget() {
        PostFxGl.deleteFramebuffer(framebuffer);
        PostFxGl.deleteTexture(depth);
        framebuffer = 0;
        depth = 0;
        colour = 0;
    }

    void draw(PreviewBuffers mesh, Frame frame) {
        keepingTheRest(() -> drawAll(mesh, frame));
    }

    private void drawAll(PreviewBuffers mesh, Frame frame) {
        PostFxGl.plain();
        glBindFramebuffer(GL_FRAMEBUFFER, framebuffer);
        glViewport(0, 0, width, height);
        glEnable(GL_DEPTH_TEST);
        seed(frame);

        glEnable(GL_CULL_FACE);
        PostFxGl.blend(PostFxGl.Blend.OVER);
        blocks.use();
        var centre = mesh.centre();
        blocks.set("ModelView", frame.modelView()).set("Projection", frame.projection())
                .set("Origin", (float) (centre.getX() - frame.camera().x), (float) (centre.getY() - frame.camera().y),
                        (float) (centre.getZ() - frame.camera().z))
                .set("Pulse", frame.pulse())
                .set("Fog", RenderSystem.getShaderFogStart(), RenderSystem.getShaderFogEnd())
                .setInt("FogShape", RenderSystem.getShaderFogShape().getIndex());
        blocks.sampler("Light", UNIT_LIGHT, GL_TEXTURE_2D, frame.lightmap());
        glBindSampler(UNIT_LIGHT, lightSampler);

        glDepthFunc(GL_LEQUAL);
        glDepthMask(false);
        glColorMask(true, true, true, false);
        IntConsumer bind = texture -> bindBlocks(texture, mesh.atlas());
        once(THERE_BIT);
        PostFxGl.toggle(GL_POLYGON_OFFSET_FILL, frame.isPack());
        glPolygonOffset(PACK_OFFSET_SLOPE, PACK_OFFSET_UNITS);
        mesh.draw(false, bind);
        glDisable(GL_POLYGON_OFFSET_FILL);
        if (!mesh.hasComing()) return;
        glDisable(GL_STENCIL_TEST);
        glColorMask(false, false, false, false);
        glDepthMask(true);
        mesh.draw(true, bind);
        glColorMask(true, true, true, false);
        glDepthMask(false);
        glDepthFunc(GL_EQUAL);
        once(COMING_BIT);
        mesh.draw(true, bind);
    }

    /** From here on each pixel is coloured by one face only. */
    private static void once(int bit) {
        glEnable(GL_STENCIL_TEST);
        glStencilMask(bit);
        glStencilFunc(GL_NOTEQUAL, bit, bit);
        glStencilOp(GL_KEEP, GL_KEEP, GL_REPLACE);
    }

    private void seed(Frame frame) {
        glDepthFunc(GL_ALWAYS);
        glDepthMask(true);
        glColorMask(false, false, false, false);
        glDisable(GL_BLEND);
        glStencilMask(THERE_BIT | COMING_BIT);
        glClearBufferiv(GL_STENCIL, 0, new int[] {0});
        glBindVertexArray(emptyVertexArray);
        scene.use();
        scene.sampler("Scene", UNIT_SCENE, GL_TEXTURE_2D, frame.sceneDepth());
        scene.set("Filled", frame.filledX(), frame.filledY());
        glDrawArrays(GL_TRIANGLES, 0, 3);
    }

    private void bindBlocks(int texture, int atlas) {
        blocks.sampler("Blocks", UNIT_BLOCKS, GL_TEXTURE_2D, texture);
        glBindSampler(UNIT_BLOCKS, texture == atlas ? atlasSampler : plainSampler);
    }

    /** Puts back what this pass changes and {@link PostFxGl.Saved} does not keep. */
    private static void keepingTheRest(Runnable step) {
        boolean hadOffset = glIsEnabled(GL_POLYGON_OFFSET_FILL);
        float slope = glGetFloat(GL_POLYGON_OFFSET_FACTOR);
        float units = glGetFloat(GL_POLYGON_OFFSET_UNITS);
        int stencilMask = glGetInteger(GL_STENCIL_WRITEMASK);
        int function = glGetInteger(GL_STENCIL_FUNC);
        int reference = glGetInteger(GL_STENCIL_REF);
        int compared = glGetInteger(GL_STENCIL_VALUE_MASK);
        int onFail = glGetInteger(GL_STENCIL_FAIL);
        int onDepthFail = glGetInteger(GL_STENCIL_PASS_DEPTH_FAIL);
        int onPass = glGetInteger(GL_STENCIL_PASS_DEPTH_PASS);
        try {
            step.run();
        } finally {
            // The mask is put back for each buffer, and NVIDIA's plain query still tells the last one set for all: a pass that
            // keeps what that query says would leave the Stands' layer without its alpha cleared, black where they have been
            glColorMask(true, true, true, true);
            glPolygonOffset(slope, units);
            PostFxGl.toggle(GL_POLYGON_OFFSET_FILL, hadOffset);
            glStencilMask(stencilMask);
            glStencilFunc(function, reference, compared);
            glStencilOp(onFail, onDepthFail, onPass);
        }
    }

    void delete() {
        releaseTarget();
        blocks.delete();
        scene.delete();
        glDeleteVertexArrays(emptyVertexArray);
        glDeleteSamplers(atlasSampler);
        glDeleteSamplers(plainSampler);
        glDeleteSamplers(lightSampler);
    }
}
