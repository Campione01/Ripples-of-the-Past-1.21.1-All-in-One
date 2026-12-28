package rotp.addons.softandwet.client.film;

import static org.lwjgl.opengl.GL33C.*;

import java.util.stream.Stream;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.slf4j.Logger;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;

import net.minecraft.client.Camera;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import rotp.addons.softandwet.SoftAndWetAddon;
import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.client.cosmos.CosmosRenderExtent;

/**
 * The realistic soap films (the owner's 2026-12-02 request; the TWOH RealFx pattern, our own code). The renderers queue
 * their bubbles while the entities are drawn (never in a shader pack's shadow pass); the frame's depth is copied after
 * the opaque scene and again before a pack's composites (at the end of a vanilla frame); after the frame - a pack's final
 * image included, so its sky is already there - each bubble is traced over the picture, far to near. Any GL failure is
 * logged once and every bubble goes back to its classic pixel picture until the client restarts.
 */
@EventBusSubscriber(modid = SoftAndWetAddon.MOD_ID, value = Dist.CLIENT)
public final class FilmPass {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final FilmQueue QUEUE = new FilmQueue();
    private static final FilmPops POPS = new FilmPops();
    private static final FilmGl.Instances INSTANCES = new FilmGl.Instances();
    private static final FilmGl.Timer TIMER = new FilmGl.Timer();
    private static final long LOG_NANOS = 10_000_000_000L;

    private static int filmProgram;
    private static int refractProgram;
    private static int copyProgram;
    private static int copyVao;
    private static int width;
    private static int height;
    private static int depthA;
    private static int depthB;
    private static int scene;
    private static int depthAFbo;
    private static int depthBFbo;
    private static int sceneFbo;
    private static boolean failed;
    private static boolean haveA;
    private static boolean haveB;
    private static float skyBrightness = 1F;

    private static double msSum;
    private static double msMax;
    private static int msFrames;
    private static long bubbleSum;
    private static int drawnFrames;
    private static long lastLog;

    private FilmPass() {}

    /** The realistic films are drawn; false after a GL failure, when the classic pixel bubbles come back. */
    public static boolean active() {
        return !failed;
    }

    /**
     * A bubble's light for the film program, from a packed light value: this frame's light (block light, or sky light
     * by the sky's brightness) as the fraction, plus twice the sky light (0-15), so a bubble in a cave does not mirror
     * a blue sky and a sun it cannot see.
     */
    public static float light(int packed) {
        float block = LightTexture.block(packed) / 15F;
        int sky = LightTexture.sky(packed);
        return Mth.clamp(Math.max(block * 0.85F, sky / 15F * skyBrightness), 0.06F, 1F) + 2F * sky;
    }

    /** Queues a bubble at world {@code centre} (ignored in a shader pack's shadow pass). */
    public static void bubble(long key, Vec3 centre, float radius, int style, float alpha, int packedLight, float seed,
            int tint, float tintAmount, int flags, int content, int contentColour, float wobble, float filmNm) {
        if (failed || ClientRenderCompatibility.isIrisShadowPass()) {
            return;
        }
        Vec3 cam = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        double x = centre.x - cam.x;
        double y = centre.y - cam.y;
        double z = centre.z - cam.z;
        if ((flags & FilmQueue.LIFE) == 0) {
            // a small bubble round the camera (one just blown from the user's own head) is seen from inside, where a thin
            // film barely shows, yet costs a full-screen pass: it fades in as it leaves
            alpha *= FilmQueue.nearFade(Math.sqrt(x * x + y * y + z * z), radius);
        }
        QUEUE.add(key, x, y, z, radius, style, alpha, light(packedLight), seed, tint, tintAmount, flags, content,
                contentColour, wobble, filmNm, 0F);
    }

    /** A film of {@code radius} popped at world {@code centre}. */
    public static void pop(ClientLevel level, Vec3 centre, float radius, int style, int tint, int packedLight, long seed) {
        if (!failed) {
            POPS.burst(centre.x, centre.y, centre.z, radius, level.getGameTime(), style, tint, light(packedLight), seed);
        }
    }

    // ---- the frame ----

    @SubscribeEvent
    public static void frameStart(RenderFrameEvent.Pre event) {
        QUEUE.clear();
        haveA = false;
        haveB = false;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        skyBrightness = level.getSkyDarken(partial);
        POPS.prune(level.getGameTime() + partial);
    }

    @SubscribeEvent
    public static void stage(RenderLevelStageEvent event) {
        if (failed || ClientRenderCompatibility.isIrisShadowPass()) {
            return;
        }
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        RenderLevelStageEvent.Stage stage = event.getStage();
        if (stage == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) {
            if (QUEUE.count() > 0 || POPS.any() || FilmLadders.any()) {
                guarded("the depth after the opaque scene", () -> haveA = copyDepth(true, false));
            }
        } else if (stage == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            guarded("the frame", () -> draw(level, event));
        }
    }

    /** The core's hook before a shader pack's composites: the whole frame's depth, the hand included. */
    public static void beforeComposites() {
        if (!failed && haveA) {
            guarded("the depth before the composites", () -> haveB = copyDepth(false, false));
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        POPS.clear();
        FilmLadders.clear();
        QUEUE.clear();
        RenderSystem.recordRenderCall(FilmPass::release);
    }

    private static void draw(ClientLevel level, RenderLevelStageEvent event) {
        Camera camera = event.getCamera();
        Vec3 cam = camera.getPosition();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float now = level.getGameTime() + partial;
        POPS.emit(QUEUE, cam.x, cam.y, cam.z, now);
        FilmLadders.emit(QUEUE, cam);
        int count = QUEUE.count();
        if (count == 0) {
            return;
        }
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        build();
        targets(main.width, main.height);
        boolean finished = !ClientRenderCompatibility.snapshot().irisShaderPackInUse();
        if (!haveA) {
            haveA = copyDepth(true, finished);
        }
        if (!haveB) {
            // a vanilla frame: the end of the level holds everything but the hand, which comes after us
            haveB = copyDepth(false, finished);
        }
        QUEUE.sortFarToNear();
        Matrix4f viewProj = new Matrix4f(event.getProjectionMatrix()).mul(event.getModelViewMatrix());
        Matrix4f inverse = new Matrix4f(viewProj).invert();
        float[] vp = viewProj.get(new float[16]);
        float[] inv = inverse.get(new float[16]);
        Vector3f fwd = new Vector3f(camera.getLookVector());
        Vector3f up = new Vector3f(camera.getUpVector());
        Vector3f right = new Vector3f(camera.getLeftVector()).negate();
        float[] sun = sun(level, partial);
        Vec3 skyColour = level.getSkyColor(cam, partial);
        int[] filled = CosmosRenderExtent.scaledOrNull(main.width, main.height);
        float scaleX = filled == null ? 1F : filled[0] / (float) main.width;
        float scaleY = filled == null ? 1F : filled[1] / (float) main.height;
        float pixelAngle = 2F / (event.getProjectionMatrix().m11() * main.height);
        float fogEnd = Minecraft.getInstance().gameRenderer.getRenderDistance();
        float seconds = now / 20F;
        try (FilmGl.Saved saved = new FilmGl.Saved()) {
            FilmGl.plain();
            INSTANCES.upload(QUEUE.data(), count);
            for (int program : new int[] {filmProgram, refractProgram}) {
                glUseProgram(program);
                FilmGl.matrix(program, "ViewProj", vp);
                FilmGl.matrix(program, "InvViewProj", inv);
                FilmGl.uniform(program, "Screen", main.width, main.height);
                FilmGl.uniform(program, "DepthScale", scaleX, scaleY);
                FilmGl.uniform(program, "CamRight", right.x, right.y, right.z);
                FilmGl.uniform(program, "CamUp", up.x, up.y, up.z);
                FilmGl.uniform(program, "CamFwd", fwd.x, fwd.y, fwd.z);
                FilmGl.uniform(program, "SunDir", sun[0], sun[1], sun[2]);
                FilmGl.uniform(program, "SunColor", sun[3], sun[4], sun[5]);
                FilmGl.uniform(program, "SkyColor", (float) skyColour.x, (float) skyColour.y, (float) skyColour.z);
                FilmGl.uniform(program, "GroundColor", (float) (skyColour.x * 0.22 + 0.16),
                        (float) (skyColour.y * 0.22 + 0.15), (float) (skyColour.z * 0.22 + 0.12));
                FilmGl.uniform(program, "Time", seconds);
                FilmGl.uniform(program, "PixelAngle", pixelAngle);
                FilmGl.uniform(program, "FogEnd", fogEnd);
                FilmGl.sampler(program, "DepthA", 0);
                FilmGl.sampler(program, "DepthB", 1);
                FilmGl.sampler(program, "Scene", 2);
            }
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, depthA);
            glActiveTexture(GL_TEXTURE1);
            glBindTexture(GL_TEXTURE_2D, depthB);
            glActiveTexture(GL_TEXTURE2);
            glBindTexture(GL_TEXTURE_2D, scene);
            glActiveTexture(GL_TEXTURE0);
            glBindFramebuffer(GL_FRAMEBUFFER, main.frameBufferId);
            glViewport(0, 0, main.width, main.height);
            glEnable(GL_BLEND);
            glBlendEquationSeparate(GL_FUNC_ADD, GL_FUNC_ADD);
            TIMER.start();
            int i = 0;
            while (i < count) {
                if (QUEUE.refracts(i)) {
                    int[] rect = QUEUE.screenRect(i, vp, main.width, main.height);
                    if (rect != null) {
                        // what lies behind it, the farther films included, for it to bend
                        glBindFramebuffer(GL_READ_FRAMEBUFFER, main.frameBufferId);
                        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, sceneFbo);
                        glBlitFramebuffer(rect[0], rect[1], rect[2], rect[3], rect[0], rect[1], rect[2], rect[3],
                                GL_COLOR_BUFFER_BIT, GL_NEAREST);
                        glBindFramebuffer(GL_FRAMEBUFFER, main.frameBufferId);
                        glUseProgram(refractProgram);
                        FilmGl.uniform(refractProgram, "SceneRect", rect[0], rect[1], rect[2], rect[3]);
                        glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ZERO, GL_ONE);
                        INSTANCES.draw(i, 1);
                    }
                    i++;
                    continue;
                }
                int j = i;
                while (j < count && !QUEUE.refracts(j)) {
                    j++;
                }
                glUseProgram(filmProgram);
                glBlendFuncSeparate(GL_ONE, GL_SRC1_COLOR, GL_ZERO, GL_ONE);
                INSTANCES.draw(i, j - i);
                i = j;
            }
            TIMER.stop();
        }
        account(count, main.width, main.height);
    }

    /**
     * The sun's direction and colour (the moon's, dim, while the sun is down), from the time of day, on the path the
     * running shader pack turns it to (ITRP tilts it), so the glint and the highlights sit on the sun the pack draws.
     */
    private static float[] sun(ClientLevel level, float partial) {
        float[] dir = FilmSky.sunDirection(level.getTimeOfDay(partial), ClientRenderCompatibility.shaderSunPathRotation());
        float x = dir[0];
        float y = dir[1];
        float z = dir[2];
        float rain = 1F - level.getRainLevel(partial) * 0.8F;
        if (y < -0.05F) {
            return new float[] {-x, -y, -z, 0.12F * rain, 0.14F * rain, 0.18F * rain};
        }
        float low = 1F - Mth.clamp(y * 3F, 0F, 1F);
        return new float[] {x, y, z, rain, (0.95F - 0.3F * low) * rain, (0.86F - 0.5F * low) * rain};
    }

    private static void account(int count, int w, int h) {
        double ms = TIMER.take();
        if (ms >= 0) {
            msSum += ms;
            msMax = Math.max(msMax, ms);
            msFrames++;
        }
        bubbleSum += count;
        drawnFrames++;
        long nanos = System.nanoTime();
        if (lastLog == 0) {
            lastLog = nanos;
        } else if (nanos - lastLog > LOG_NANOS) {
            LOGGER.info("Soft & Wet film: {} frames, {} bubbles a frame, GPU {} ms average, {} ms max, {}x{}, {} dropped",
                    drawnFrames, String.format("%.1f", bubbleSum / (double) drawnFrames),
                    msFrames > 0 ? String.format("%.3f", msSum / msFrames) : "n/a",
                    msFrames > 0 ? String.format("%.3f", msMax) : "n/a", w, h, QUEUE.dropped());
            msSum = 0;
            msMax = 0;
            msFrames = 0;
            bubbleSum = 0;
            drawnFrames = 0;
            lastLog = nanos;
        }
    }

    // ---- GL objects ----

    private static void build() {
        if (filmProgram != 0) {
            return;
        }
        String missing = FilmGl.missing();
        if (missing != null) {
            throw new IllegalStateException("the GL context has no " + missing);
        }
        try (FilmGl.Saved saved = new FilmGl.Saved()) {
            filmProgram = FilmGl.program(FilmShaders.VERTEX, FilmShaders.FRAGMENT);
            refractProgram = FilmGl.program(FilmShaders.VERTEX, FilmShaders.FRAGMENT_REFRACT);
            copyProgram = FilmGl.program(FilmShaders.COPY_VERTEX, FilmShaders.COPY_FRAGMENT);
            glUseProgram(copyProgram);
            FilmGl.sampler(copyProgram, "Src", 0);
            copyVao = glGenVertexArrays();
            LOGGER.info("Soft & Wet film: programs built");
        }
    }

    private static void targets(int w, int h) {
        if (w == width && h == height && depthA != 0) {
            return;
        }
        releaseTargets();
        try (FilmGl.Saved saved = new FilmGl.Saved()) {
            depthA = FilmGl.texture(GL_R32F, GL_RED, GL_FLOAT, w, h, false);
            depthB = FilmGl.texture(GL_R32F, GL_RED, GL_FLOAT, w, h, false);
            scene = FilmGl.texture(GL_RGBA8, GL_RGBA, GL_UNSIGNED_BYTE, w, h, true);
            depthAFbo = FilmGl.framebuffer(depthA);
            depthBFbo = FilmGl.framebuffer(depthB);
            sceneFbo = FilmGl.framebuffer(scene);
        }
        width = w;
        height = h;
    }

    /**
     * Copies the frame's raw depth into copy A or B (R32F); false when it cannot be read now. {@code finished}: the level
     * is drawn to its end, and no shader pack is in use.
     */
    private static boolean copyDepth(boolean first, boolean finished) {
        RenderSystem.assertOnRenderThread();
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        if (main.getDepthTextureId() <= 0) {
            return false;
        }
        int[] depths = finished ? finished(main) : new int[] {main.getDepthTextureId()};
        build();
        targets(main.width, main.height);
        try (FilmGl.Saved saved = new FilmGl.Saved()) {
            FilmGl.plain();
            glDisable(GL_BLEND);
            glBindFramebuffer(GL_FRAMEBUFFER, first ? depthAFbo : depthBFbo);
            glViewport(0, 0, width, height);
            glUseProgram(copyProgram);
            glBindVertexArray(copyVao);
            glActiveTexture(GL_TEXTURE0);
            for (int i = 0; i < depths.length; i++) {
                if (i == 1) {
                    glEnable(GL_BLEND);
                    glBlendEquation(GL_MIN);
                }
                glBindTexture(GL_TEXTURE_2D, depths[i]);
                glDrawArrays(GL_TRIANGLES, 0, 3);
            }
        }
        return true;
    }

    /**
     * The depth textures whose nearest is a finished level's depth: the main target's, but with "Fabulous!" graphics those of
     * the game's layers. There the game has put the layers together by a picture over the whole screen, and the main target
     * holds that picture's own depth, nearer than every film. The layers keep theirs, the translucent one on top of the
     * opaque scene's.
     */
    private static int[] finished(RenderTarget main) {
        Minecraft mc = Minecraft.getInstance();
        LevelRenderer level = mc.levelRenderer;
        RenderTarget translucent = level.getTranslucentTarget();
        if (!Minecraft.useShaderTransparency() || !fits(translucent, main)) {
            return new int[] {main.getDepthTextureId()};
        }
        // without clouds the game leaves an old picture of them in their layer
        RenderTarget clouds = mc.options.getCloudsType() == CloudStatus.OFF ? null : level.getCloudsTarget();
        return Stream.of(translucent, level.getItemEntityTarget(), level.getParticlesTarget(), clouds)
                .filter(layer -> fits(layer, main)).mapToInt(RenderTarget::getDepthTextureId).toArray();
    }

    private static boolean fits(@Nullable RenderTarget layer, RenderTarget main) {
        return layer != null && layer.width == main.width && layer.height == main.height && layer.getDepthTextureId() > 0;
    }

    private static void releaseTargets() {
        for (int fbo : new int[] {depthAFbo, depthBFbo, sceneFbo}) {
            if (fbo != 0) {
                glDeleteFramebuffers(fbo);
            }
        }
        for (int texture : new int[] {depthA, depthB, scene}) {
            if (texture != 0) {
                glDeleteTextures(texture);
            }
        }
        depthA = depthB = scene = depthAFbo = depthBFbo = sceneFbo = 0;
        width = 0;
        height = 0;
    }

    private static void release() {
        releaseTargets();
        INSTANCES.close();
        TIMER.close();
    }

    private static void guarded(String what, Runnable step) {
        try {
            step.run();
        } catch (RuntimeException | LinkageError e) {
            failed = true;
            LOGGER.warn("Soft & Wet film: {} failed; the classic bubbles are drawn from now on.", what, e);
            try {
                release();
            } catch (RuntimeException | LinkageError ignored) {
                // the context may be what failed; the objects go with it
            }
        }
    }
}
