package rotp.addons.kingcrimson.client.shatter;

import static org.lwjgl.opengl.GL45C.*;

import java.nio.IntBuffer;

import org.joml.Matrix4f;
import org.lwjgl.system.MemoryStack;
import org.slf4j.Logger;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;

import net.minecraft.client.Minecraft;
import rotp.addons.kingcrimson.shatter.KingCrimsonShatterProjection;
import rotp.core.client.cosmos.CosmosDepthMask;
import rotp.core.client.cosmos.CosmosRenderExtent;
import rotp.core.client.cosmos.CosmosShellDepth;

/** Rewrites only the shell marker after world and hand rendering, before Iris composites: the core's depth mask for King Crimson's shell. */
public final class KingCrimsonShatterVoidDepth {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final boolean SWEEP = Boolean.getBoolean("rotp.kingcrimson.shatter.depthSweep");
    private static final boolean DIAGNOSTICS = Boolean.getBoolean("rotp.kingcrimson.shatter.diagnostics");
    private static final float[] SWEEP_DISTANCES = {0.0F, 8.0F, 16.0F, 32.0F};
    private static final CosmosDepthMask MASK = new CosmosDepthMask(CosmosShellDepth.bits(KingCrimsonShatterProjection.VOID_DEPTH));
    private static boolean active;
    private static boolean faulted;
    private static boolean logged;
    private static int erase;
    private static int draws;
    private static float distance;
    private static float moved;
    private static Matrix4f worldProjection;

    private KingCrimsonShatterVoidDepth() {}

    public static void rememberWorldProjection() {
        worldProjection = new Matrix4f(RenderSystem.getProjectionMatrix());
    }

    /** The depth of this frame before the shell was moved: its marker says where the void is. 0 when there is none to trust. */
    static int mask() {
        return active && !faulted ? MASK.copy() : 0;
    }

    /**
     * Gives the last frame's mask to the return fade, which owns and deletes it from then on; 0 when there is none to trust. The next
     * erase allocates a copy of its own.
     */
    static int handOverMask() {
        return mask() != 0 ? MASK.handOver() : 0;
    }

    static int maskWidth() {
        return MASK.width();
    }

    static int maskHeight() {
        return MASK.height();
    }

    /** The depth the shell was moved to this frame: what stands there is the void. 0 when there is none. */
    public static float movedDepth() {
        return active && !faulted ? moved : 0.0F;
    }

    /** The part of the world's depth texture the pack has filled: Super Resolution renders into a corner of it. */
    public static int[] renderExtent(int width, int height) {
        return CosmosRenderExtent.of(width, height);
    }

    static void warmUp() {
        RenderSystem.assertOnRenderThread();
        if (!CosmosDepthMask.supported()) return;
        long start = System.nanoTime();
        try {
            int format = MASK.warmUp(Minecraft.getInstance().getMainRenderTarget().getDepthTextureId());
            LOGGER.info("King Crimson void GPU warm-up: {} ms, format=0x{}, scratch only",
                    (System.nanoTime() - start) / 1_000_000.0, Integer.toHexString(format));
        } catch (RuntimeException | LinkageError failure) {
            LOGGER.warn("King Crimson could not warm the void depth program; normal rendering will retry.", failure);
        }
    }

    public static void beforeComposites() {
        RenderSystem.assertOnRenderThread();
        if (!KingCrimsonShatterClient.drewIrisVoid()) {
            if (active) close();
            active = false;
            faulted = false;
            logged = false;
            draws = 0;
            return;
        }
        if (!active) {
            active = true;
            distance = SWEEP ? SWEEP_DISTANCES[erase++ % SWEEP_DISTANCES.length]
                    : KingCrimsonShatterIrisConstants.VOID_COMPOSITE_DISTANCE;
            logged = false;
        }
        if (faulted || worldProjection == null) return;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            if (!CosmosDepthMask.supported()) throw new IllegalStateException("OpenGL 4.5 depth copy unavailable");
            IntBuffer viewport = stack.mallocInt(4);
            glGetIntegerv(GL_VIEWPORT, viewport);
            int x = viewport.get(0), y = viewport.get(1), width = viewport.get(2), height = viewport.get(3);
            int[] scaled = CosmosRenderExtent.scaledOrNull(width, height);
            if (scaled != null) {
                width = scaled[0];
                height = scaled[1];
            } else if (CosmosRenderExtent.unavailable()) {
                throw new IllegalStateException("Super Resolution render extent is unavailable");
            }
            int depth = Minecraft.getInstance().getMainRenderTarget().getDepthTextureId();
            if (depth <= 0 || width <= 0 || height <= 0 || x < 0 || y < 0
                    || x + width > glGetTextureLevelParameteri(depth, 0, GL_TEXTURE_WIDTH)
                    || y + height > glGetTextureLevelParameteri(depth, 0, GL_TEXTURE_HEIGHT)) {
                throw new IllegalStateException("World viewport is outside the current depth texture");
            }
            float replacement = distance == 0.0F ? KingCrimsonShatterProjection.VOID_DEPTH
                    : KingCrimsonShatterProjection.depthAtDistance(worldProjection, distance);
            if (!logged) {
                logged = true;
                LOGGER.info("King Crimson void depth: erase={} distance={} depth={} viewport={},{},{}x{} source={} sweep={}",
                        erase, distance, replacement, x, y, width, height, depth, SWEEP);
            }
            boolean rewriting = distance != 0.0F;
            boolean sample = DIAGNOSTICS && (++draws == 1 || draws == 60);
            if (!rewriting && !sample) return;
            if (rewriting && (!Float.isFinite(replacement) || replacement <= 0.0F
                    || replacement >= KingCrimsonShatterProjection.VOID_DEPTH)) {
                throw new IllegalStateException("Invalid projected void depth " + replacement);
            }
            MASK.capture(depth, x, y, width, height, replacement, rewriting, viewport, stack);
            if (rewriting) moved = replacement;
            if (sample) {
                try {
                    int[] counts = MASK.measure(depth, x, y, width, height, replacement, rewriting, stack);
                    LOGGER.info("King Crimson void depth GPU readback: erase={} draw={} distance={} rewrite={} format=0x{} region={}x{} sampled={} markers={} markerChanged={} rewritten={} otherChanged={}",
                            erase, draws, distance, rewriting, Integer.toHexString(MASK.format()), width, height,
                            counts[0], counts[1], counts[2], counts[3], counts[4]);
                } catch (RuntimeException | LinkageError failure) {
                    LOGGER.warn("King Crimson void depth GPU readback failed.", failure);
                }
            }
        } catch (RuntimeException | LinkageError failure) {
            faulted = true;
            LOGGER.warn("King Crimson void depth rewrite failed for this erase.", failure);
        }
    }

    public static void close() {
        RenderSystem.assertOnRenderThread();
        MASK.close();
        worldProjection = null;
        active = false;
        faulted = false;
        logged = false;
        draws = 0;
    }
}
