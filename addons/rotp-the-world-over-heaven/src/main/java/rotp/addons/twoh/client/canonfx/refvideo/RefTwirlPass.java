package rotp.addons.twoh.client.canonfx.refvideo;

import static org.lwjgl.opengl.GL33C.*;

import java.util.List;

import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.slf4j.Logger;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.blackhole.BlackHoleDepthCopy;
import rotp.addons.twoh.client.canonfx.overwrite.pixel.PixelFx;
import rotp.addons.twoh.client.canonfx.real.RealFx;
import rotp.addons.twoh.client.canonfx.real.RealFxGl;
import rotp.addons.twoh.client.canonfx.real.RealFxProgram;
import rotp.addons.twoh.client.canonfx.real.RealFxRenderer;
import rotp.addons.twoh.client.canonfx.real.RealFxShaders;
import rotp.addons.twoh.client.canonfx.real.RealFxView;
import rotp.core.client.cosmos.CosmosPackRoute;
import rotp.core.client.cosmos.CosmosPackRouter;
import rotp.core.client.cosmos.CosmosRenderExtent;

/**
 * The twirl over the finished frame (ADDENDUM-55 sections 10 to 11.2): at AFTER_LEVEL, after the realistic FX and a
 * pack's final image, each region in turn: the part of the frame its plane rectangle covers is copied, then
 * reftwirl.fsh redraws the pixels inside the ellipse from that copy, under a scissor on the same rectangle (nothing else
 * of the frame is touched or read). Both versions: the classic one takes the nearest pixel, the realistic one (the
 * realistic setting on) four bilinear taps. The program is built with the realistic FX's (RealRefErase lists it), so it
 * is there with the setting off too. A failure is logged and the twirl is skipped until a reload builds the program again.
 * <p>
 * Only the target's envelope twists (TW-OWFX-2): the pass keeps its own copy of this frame's scene depth, for both
 * versions and whether the realistic FX run or not (their copies exist only while they work). Under a shader pack it is
 * taken at the core's pre-composite hook, as the rifts take theirs; with no pack at AFTER_LEVEL, where the level's depth
 * is still in the main target. A frame without that copy keeps every pixel.
 */
@OnlyIn(Dist.CLIENT)
public final class RefTwirlPass {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final String PROGRAM = "reftwirl";
    /** Pixels added round a region's projected rectangle. */
    public static final int MARGIN = 2;
    /** The texture unit of the scene depth (the frame copy is on 1). */
    public static final int UNIT_SCENE_DEPTH = 2;
    private static final int UNIT_KEEP_SHEET = 3;

    private static int copyTexture;
    private static int copyFbo;
    private static int copyW;
    private static int copyH;
    private static int vao;
    /** The program that failed: skipped until a resource reload builds another. */
    @Nullable private static RealFxProgram failed;

    private static int depthTexture;
    private static int depthFbo;
    private static int depthW;
    private static int depthH;
    private static boolean depthFailed;

    /**
     * The cells of the pixel fronts over written blocks: they neither turn nor are taken, so they stay whole while the block
     * under them bends, the old one on their one side and the new one on the other. Positions camera-relative, in blocks.
     *
     * @param sheet the texture they are on; {@code count}: how many boxes, at most {@link #MOST}
     * @param from  four numbers a box: its lowest corner, and where its place on the sheet begins, in texels from the left
     * @param size  four numbers a box: its size, and where its place begins from below
     * @param cells of a block's length; {@code face}: a face's place on the sheet, in texels; {@code lift}: how far the cells
     *              stand off the box
     */
    public record Keep(int sheet, int count, float[] from, float[] size, float cells, float face, float lift) {
        /** reftwirl.fsh's KEEP_MOST; there are never more pixel fronts at once. */
        public static final int MOST = 24;
        static final Keep NOTHING = new Keep(0, 0, new float[0], new float[0], 0.0F, 0.0F, 0.0F);

        /** Those a region can touch: its centre, camera-relative, and its half axes. */
        Keep within(float x, float y, float z, float rx, float ry) {
            float[] centre = {x, y, z};
            float[] reach = {rx + lift, ry + lift, rx + lift};
            float[] itsFrom = new float[from.length];
            float[] itsSize = new float[size.length];
            int touched = 0;
            for (int i = 0; i < count; i++) {
                boolean touches = true;
                for (int axis = 0; axis < 3; axis++) {
                    float low = from[4 * i + axis];
                    touches &= low - reach[axis] <= centre[axis] && centre[axis] <= low + size[4 * i + axis] + reach[axis];
                }
                if (touches) {
                    System.arraycopy(from, 4 * i, itsFrom, 4 * touched, 4);
                    System.arraycopy(size, 4 * i, itsSize, 4 * touched++, 4);
                }
            }
            return new Keep(sheet, touched, itsFrom, itsSize, cells, face, lift);
        }
    }

    private RefTwirlPass() {}

    /** Frame start: the depth copy's target, made here (never in the middle of a frame) while a twirl plays. */
    public static void beginFrame() {
        RefTwirls.nextFrame();
        RefTwirls.frame().clearDepth();
        if (depthFailed || RefTwirls.twirls().isEmpty()) {
            return;
        }
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        if (depthTexture != 0 && depthW == main.width && depthH == main.height) {
            return;
        }
        try {
            RealFxGl.saving(() -> {
                releaseDepth();
                depthTexture = RealFxGl.texture2d(GL_R32F, GL_RED, GL_FLOAT, main.width, main.height, false, 1);
                depthW = main.width;
                depthH = main.height;
                depthFbo = RealFxGl.framebuffer(depthTexture);
            });
        } catch (RuntimeException | LinkageError e) {
            depthFailed("the depth target", e);
        }
    }

    /** The core's pre-composite hook under a shader pack: the scene's depth, the hand and translucent surfaces in it. */
    public static void beforeComposites() {
        if (!RefTwirls.twirls().isEmpty()) {
            copyDepth(false);
        }
    }

    /** {@code finished}: the frame is, but for the hand, and no pack has drawn it ({@link BlackHoleDepthCopy#copyFinished}). */
    private static void copyDepth(boolean finished) {
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        RefTwirlFrame frame = RefTwirls.frame();
        if (depthFailed || depthFbo == 0 || main.width != depthW || main.height != depthH) {
            frame.clearDepth();
            return;
        }
        try {
            frame.captureDepth(main.getDepthTextureId(), depthTexture, main.frameBufferId, main.width, main.height,
                    source -> {
                        int[] scaled = CosmosRenderExtent.scaledOrNull(main.width, main.height);
                        if (finished) {
                            BlackHoleDepthCopy.copyFinished(main, depthFbo);
                        } else {
                            BlackHoleDepthCopy.copy(source, depthFbo, depthW, depthH);
                        }
                        return scaled;
                    });
        } catch (RuntimeException | LinkageError e) {
            depthFailed("the depth copy", e);
        }
    }

    private static void depthFailed(String what, Throwable e) {
        depthFailed = true;
        RefTwirls.frame().clearDepth();
        LOGGER.warn("Reference-video twirl: {} failed; the twirl is skipped until the next login.", what, e);
    }

    /**
     * AFTER_LEVEL (low priority, after RealFx.afterLevel): every region of this frame. Every twirl is marked covered when
     * the pass drew its regions or had none to draw; a frame without the program, its depth or a working draw leaves the
     * marks, so the next frame shows the fallbacks (RefTwirls.nextFrame).
     */
    public static void afterLevel(ClientLevel level, Camera camera, Matrix4f view, Matrix4f projection, float partial,
                                  float now) {
        if (RefTwirls.twirls().isEmpty()) {
            return;
        }
        RealFxProgram p = RealFxShaders.get(PROGRAM);
        if (p == null || p == failed) {
            return;
        }
        List<RefTwirls.Region> regions = RefTwirls.regions(level, camera, now, partial);
        if (regions.isEmpty()) {
            RefTwirls.covered();
            return;
        }
        RenderSystem.assertOnRenderThread();
        if (CosmosPackRouter.general() == CosmosPackRoute.NO_SHADERS) {
            copyDepth(true);
        }
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        RefTwirlFrame.Input input = RefTwirls.frame().input(regions, main.frameBufferId, main.width, main.height);
        if (input == null) {
            return;
        }
        RealFxView v = RealFx.view(level, camera, view, projection, partial, now, main);
        RefTwirlFrame.Depth depth = input.depth();
        Keep fronts = PixelFx.fronts();
        try {
            drawRegions(p, v, input.regions(), main.frameBufferId, depth.texture(), depth.scaleX(), depth.scaleY(),
                    RealFx.enabled(), fronts == null ? Keep.NOTHING : fronts);
        } catch (RuntimeException | LinkageError e) {
            failed = p;
            LOGGER.warn("Reference-video twirl failed; it is skipped until the next resource reload.", e);
            return;
        }
        RefTwirls.covered();
    }

    /**
     * Every region over the frame drawn by {@code frameFbo} (the view's size), the GL state saved and put back;
     * sceneDepth: this frame's raw window depth (R32F, the view's size; 0: none, nothing is drawn), depthScale its part
     * a pack's upscaler filled; smooth: the realistic taps. No Minecraft class is used: the offline harness calls this on
     * its own context.
     */
    public static void drawRegions(RealFxProgram p, RealFxView v, List<RefTwirls.Region> regions, int frameFbo,
                                   int sceneDepth, float depthScaleX, float depthScaleY, boolean smooth, Keep keep) {
        if (sceneDepth == 0) {
            return;
        }
        RealFxGl.saving(() -> {
            size(v.width(), v.height());
            RealFxGl.plain();
            RealFxGl.blend(RealFxGl.Blend.NONE);
            glBindVertexArray(vao);
            for (RefTwirls.Region r : regions) {
                int[] rect = rect(v, r);
                if (rect != null) {
                    draw(p, v, r, rect, frameFbo, sceneDepth, depthScaleX, depthScaleY, smooth, keep);
                }
            }
        });
    }

    private static void size(int w, int h) {
        if (vao == 0) {
            vao = glGenVertexArrays();
        }
        if (copyTexture != 0 && copyW == w && copyH == h) {
            return;
        }
        release();
        copyTexture = RealFxGl.texture2d(GL_RGBA8, GL_RGBA, GL_UNSIGNED_BYTE, w, h, true, 1);
        copyFbo = RealFxGl.framebuffer(copyTexture);
        copyW = w;
        copyH = h;
    }

    /** One region: copy its rectangle of the frame, then redraw the ellipse's pixels from the copy. */
    static void draw(RealFxProgram p, RealFxView v, RefTwirls.Region r, int[] rect, int frameFbo, int sceneDepth,
                     float depthScaleX, float depthScaleY, boolean smooth, Keep fronts) {
        glBindFramebuffer(GL_READ_FRAMEBUFFER, frameFbo);
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, copyFbo);
        glBlitFramebuffer(rect[0], rect[1], rect[0] + rect[2], rect[1] + rect[3], rect[0], rect[1], rect[0] + rect[2],
                rect[1] + rect[3], GL_COLOR_BUFFER_BIT, GL_NEAREST);
        glBindFramebuffer(GL_FRAMEBUFFER, frameFbo);
        glViewport(0, 0, v.width(), v.height());
        p.use();
        RealFxRenderer.common(p, v, v.width(), v.height());
        p.sampler("Copy", 1, GL_TEXTURE_2D, copyTexture);
        p.sampler("SceneDepth", UNIT_SCENE_DEPTH, GL_TEXTURE_2D, sceneDepth);
        p.set("DepthScale", depthScaleX, depthScaleY);
        float x = (float) (r.centre().x - v.camX());
        float y = (float) (r.centre().y - v.camY());
        float z = (float) (r.centre().z - v.camZ());
        Keep keep = fronts.within(x, y, z, (float) r.rx(), (float) r.ry());
        p.set("Centre", x, y, z);
        p.set("Radii", (float) r.rx(), (float) r.ry());
        p.set("Strength", (float) r.strength());
        p.set("MaxTwist", (float) r.max());
        p.set("Power", r.power());
        p.set("Pinch", (float) r.pinch());
        p.setInt("Smooth", smooth ? 1 : 0);
        p.setInt("KeepCount", keep.count());
        p.sampler("KeepSheet", UNIT_KEEP_SHEET, GL_TEXTURE_2D, keep.sheet());
        p.setVec4Array("KeepFrom", keep.from(), keep.count());
        p.setVec4Array("KeepSize", keep.size(), keep.count());
        p.set("KeepCells", keep.cells(), keep.face(), keep.lift());
        RealFxGl.scissor(rect);
        RealFxRenderer.fullscreen();
        RealFxGl.scissor(null);
    }

    /**
     * The frame rectangle (x, y, w, h; GL's lower-left origin) covering the region's plane rectangle, with MARGIN; null
     * when any corner is behind the camera or nothing is on screen.
     */
    @Nullable
    public static int[] rect(RealFxView v, RefTwirls.Region r) {
        double x0 = Double.MAX_VALUE, y0 = Double.MAX_VALUE, x1 = -Double.MAX_VALUE, y1 = -Double.MAX_VALUE;
        Vec3 c = r.centre();
        for (int a = -1; a <= 1; a += 2) {
            for (int b = -1; b <= 1; b += 2) {
                double wx = c.x + v.right().x * a * r.rx() + v.up().x * b * r.ry() - v.camX();
                double wy = c.y + v.right().y * a * r.rx() + v.up().y * b * r.ry() - v.camY();
                double wz = c.z + v.right().z * a * r.rx() + v.up().z * b * r.ry() - v.camZ();
                Vector4f clip = new Vector4f((float) wx, (float) wy, (float) wz, 1.0F);
                v.viewProj().transform(clip);
                if (clip.w <= 1.0e-4F) {
                    return null;
                }
                double px = (clip.x / clip.w * 0.5 + 0.5) * v.width();
                double py = (clip.y / clip.w * 0.5 + 0.5) * v.height();
                x0 = Math.min(x0, px);
                y0 = Math.min(y0, py);
                x1 = Math.max(x1, px);
                y1 = Math.max(y1, py);
            }
        }
        int ix0 = Math.max(0, (int) Math.floor(x0) - MARGIN);
        int iy0 = Math.max(0, (int) Math.floor(y0) - MARGIN);
        int ix1 = Math.min(v.width(), (int) Math.ceil(x1) + MARGIN);
        int iy1 = Math.min(v.height(), (int) Math.ceil(y1) + MARGIN);
        return ix1 <= ix0 || iy1 <= iy0 ? null : new int[] {ix0, iy0, ix1 - ix0, iy1 - iy0};
    }

    private static void release() {
        RealFxGl.deleteFramebuffer(copyFbo);
        RealFxGl.deleteTexture(copyTexture);
        copyFbo = 0;
        copyTexture = 0;
        copyW = 0;
        copyH = 0;
    }

    private static void releaseDepth() {
        RealFxGl.deleteFramebuffer(depthFbo);
        RealFxGl.deleteTexture(depthTexture);
        depthFbo = 0;
        depthTexture = 0;
        depthW = 0;
        depthH = 0;
        RefTwirls.frame().clearDepth();
    }

    /** Logout: the copies and the vertex array go. */
    public static void close() {
        RenderSystem.assertOnRenderThread();
        RealFxGl.saving(() -> {
            release();
            releaseDepth();
            if (vao != 0) {
                glDeleteVertexArrays(vao);
                vao = 0;
            }
        });
        depthFailed = false;
    }
}
