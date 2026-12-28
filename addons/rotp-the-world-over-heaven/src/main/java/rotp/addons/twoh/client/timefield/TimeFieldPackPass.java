package rotp.addons.twoh.client.timefield;

import static org.lwjgl.opengl.GL33C.*;

import java.util.List;
import java.util.function.Function;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.core.client.cosmos.CosmosRenderExtent;
import rotp.core.client.postfx.PostFxGl;
import rotp.core.client.postfx.PostFxProgram;
import rotp.core.client.postfx.SceneDepth;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.resources.ResourceManager;
import net.neoforged.fml.ModList;

/**
 * The time fields over an Iris shader pack's finished picture: the program of TimeFieldLook's chain with PACK defined,
 * its numbers, and the scene's depth from the core's copies (SceneDepth), as the pack's composites leave none. Drawn into
 * the main target after the realm's paint and before the realistic effects (CanonFxClient). While no field can show from
 * the camera nothing is asked for or drawn and no target is held; otherwise it is one pass over the screen, however long
 * the borders are. Without a depth that belongs to the picture nothing is drawn. A failure is logged once and keeps the
 * pass off until the next resource reload. Render thread only.
 */
public final class TimeFieldPackPass {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long IDLE_NANOS = 10_000_000_000L;
    private static final int UNIT_SCENE = 0;
    private static final int UNIT_DEPTH = 1;
    private static final int UNIT_OPAQUE = 2;
    private static final int UNIT_CHUNKS = 3;

    @Nullable
    private static PostFxProgram program;
    private static int vao;
    /** The pack's picture as it was, which the pass reads while it draws into the main target. */
    private static int copy;
    private static int copyFbo;
    private static int width;
    private static int height;
    private static int chunks;
    private static long chunksHeld = -1;
    private static long lastUsed;
    private static boolean ready;
    private static boolean failed;

    private TimeFieldPackPass() {}

    /**
     * Resource reload: the program is made in the loading screen. A driver that meets it for the first time takes about
     * 0.3 s over it, and in a field's first frame that would be half of its start ring. Without Iris there is none.
     */
    static void reload(ResourceManager resources) {
        release();
        failed = false;
        try {
            PostFxGl.saving(() -> build(resources));
        }
        catch (RuntimeException | LinkageError failure) {
            fail("building the program", failure);
        }
    }

    private static void build(ResourceManager resources) {
        if (program != null) {
            program.delete();
            glDeleteVertexArrays(vao);
            program = null;
            vao = 0;
        }
        if (!ModList.get().isLoaded("iris")) {
            return;
        }
        Function<String, String> files = PostFxProgram.resources(resources, TheWorldOverHeavenAddon.MOD_ID, "program");
        program = PostFxProgram.build("time_field", "time_field_pack.vsh", "time_field.fsh", List.of(),
                file -> file.equals("time_field.fsh") ? withPack(files.apply(file)) : files.apply(file));
        vao = glGenVertexArrays();
    }

    /** The chain's own shader with its parts for a shader pack's picture, switched on right after the version line. */
    private static String withPack(String shader) {
        int next = shader.indexOf('\n') + 1;
        return shader.substring(0, next) + "#define PACK\n" + shader.substring(next);
    }

    /** The frame's start, outside the world's drawing: with a field in sight the depth is asked for and the targets made. */
    static void frameStart(Minecraft mc, boolean inSight) {
        ready = false;
        long now = System.nanoTime();
        if (!inSight) {
            if (copy != 0 && now - lastUsed > IDLE_NANOS) {
                releaseTargets();
            }
            return;
        }
        if (failed) {
            return;
        }
        lastUsed = now;
        SceneDepth.request();
        RenderTarget main = mc.getMainRenderTarget();
        try {
            if (copy == 0 || width != main.width || height != main.height) {
                PostFxGl.saving(() -> make(main.width, main.height));
            }
            ready = true;
        }
        catch (RuntimeException | LinkageError failure) {
            fail("making the targets", failure);
        }
    }

    private static void make(int mainWidth, int mainHeight) {
        releaseTargets();
        chunks = PostFxGl.texture2d(GL_RGBA8, GL_RGBA, GL_UNSIGNED_BYTE, FieldLookMath.GRID, FieldLookMath.GRID, false, 1);
        copy = PostFxGl.texture2d(GL_RGBA8, GL_RGBA, GL_UNSIGNED_BYTE, mainWidth, mainHeight, false, 1);
        copyFbo = PostFxGl.framebuffer(copy);
        width = mainWidth;
        height = mainHeight;
    }

    /** At the end of the level, over the pack's finished picture (CanonFxClient). */
    public static void afterLevel() {
        if (!ready || !TimeFieldLook.drawsOverPack()) {
            return;
        }
        RenderSystem.assertOnRenderThread();
        ready = false;
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        int depth = SceneDepth.depthB();
        // the core has logged why a copy or an upscaler's extent is missing; a size that differs is one frame of a resize
        if (depth == 0 || CosmosRenderExtent.unavailable() || width != main.width || height != main.height
                || SceneDepth.width() != width || SceneDepth.height() != height) {
            return;
        }
        int opaque = SceneDepth.depthA() == 0 ? depth : SceneDepth.depthA();
        try {
            PostFxGl.saving(() -> draw(main.frameBufferId, depth, opaque));
        }
        catch (RuntimeException | LinkageError failure) {
            fail("drawing", failure);
        }
    }

    private static void draw(int mainFbo, int depth, int opaque) {
        PostFxGl.plain();
        PostFxGl.blend(PostFxGl.Blend.NONE);
        PostFxGl.bind(UNIT_CHUNKS, GL_TEXTURE_2D, chunks);
        chunksHeld = TimeFieldLook.uploadGrid(chunksHeld);
        glBindFramebuffer(GL_READ_FRAMEBUFFER, mainFbo);
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, copyFbo);
        glBlitFramebuffer(0, 0, width, height, 0, 0, width, height, GL_COLOR_BUFFER_BIT, GL_NEAREST);
        glBindFramebuffer(GL_FRAMEBUFFER, mainFbo);
        glViewport(0, 0, width, height);
        glColorMask(true, true, true, false);
        glBindVertexArray(vao);
        program.use();
        TimeFieldLook.packUniforms(program);
        program.set("Filled", Math.round(SceneDepth.extentX() * width), Math.round(SceneDepth.extentY() * height));
        program.sampler("DiffuseSampler", UNIT_SCENE, GL_TEXTURE_2D, copy);
        program.sampler("DepthSampler", UNIT_DEPTH, GL_TEXTURE_2D, depth);
        program.sampler("OpaqueSampler", UNIT_OPAQUE, GL_TEXTURE_2D, opaque);
        program.sampler("ChunkSampler", UNIT_CHUNKS, GL_TEXTURE_2D, chunks);
        glDrawArrays(GL_TRIANGLES, 0, 3);
    }

    private static void fail(String what, Throwable failure) {
        failed = true;
        LOGGER.warn("Time fields under a shader pack: {} failed; they are not drawn there until the next resource reload.", what,
                failure);
        releaseTargets();
    }

    private static void releaseTargets() {
        PostFxGl.deleteFramebuffer(copyFbo);
        PostFxGl.deleteTexture(copy);
        PostFxGl.deleteTexture(chunks);
        copyFbo = 0;
        copy = 0;
        chunks = 0;
        chunksHeld = -1;
        width = 0;
        height = 0;
    }

    /** Logout: the targets go, the program stays with the client. */
    static void release() {
        releaseTargets();
        ready = false;
    }
}
