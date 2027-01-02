package rotp.addons.twoh.client.canonfx.real;

import static org.lwjgl.opengl.GL33C.*;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * The realistic FX's targets (CANON-FX.md 12.3), made in groups only when a frame needs them and dropped after ten
 * seconds unused: the two depth copies (R32F), the frame's copy (RGBA8), the free light, the lines and their medium, the
 * surface light (R11G11B10F, RGBA8; frame size), the volume and distortion layers (RGBA16F at the volume size: a third
 * of the frame each way from 1800 pixels high, half below, a quarter larger step when the budget steps down), the bloom
 * (1/4, 1/8, 1/16), and the depth of field's effect map (1/8) and focus (1 x 1, twice).
 */
@OnlyIn(Dist.CLIENT)
public final class RealFxTargets {
    public enum Group { DEPTH, COPY, EMIT, LINES, SURFACE, VOLUME, BLOOM, DOF }

    private static final long IDLE_NANOS = 10_000_000_000L;
    private static final int[] BLOOM_DIV = {4, 8, 16};

    private int width;
    private int height;
    private int volumeWidth;
    private int volumeHeight;
    private float volumeScale;
    private final long[] lastUsed = new long[Group.values().length];
    private final boolean[] made = new boolean[Group.values().length];

    public int depthA;
    public int depthB;
    public int depthAFbo;
    public int depthBFbo;
    public int copy;
    public int copyFbo;
    public int emit;
    public int emitFbo;
    public int lines;
    public int tint;
    public int linesFbo;
    public int surface;
    public int surfaceFbo;
    public int volume;
    public int distort;
    public int volumeFbo;
    public int distortFbo;
    public int distortVolumeFbo;
    public final int[] bloomTex = new int[9];
    public final int[] bloomFbo = new int[9];
    public final int[] bloomW = new int[9];
    public final int[] bloomH = new int[9];
    public int dofMap;
    public int dofMapFbo;
    public final int[] focus = new int[2];
    public final int[] focusFbo = new int[2];
    public int focusIndex;
    public boolean focusValid;
    public int dofW;
    public int dofH;
    private int black;

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    public int volumeWidth() {
        return volumeWidth;
    }

    public int volumeHeight() {
        return volumeHeight;
    }

    /** Frame pixels per volume texel each way: 3 from 1800 pixels high, else 2; a third more a step down. */
    public static float volumeScale(int frameHeight, int budgetStep) {
        float s = frameHeight >= 1800 ? 3.0F : 2.0F;
        return budgetStep > 0 ? s * 4.0F / 3.0F : s;
    }

    /** Sets the frame's size and the volume scale; everything made goes when either changes (then true). */
    public boolean size(int w, int h, int budgetStep) {
        float scale = volumeScale(h, budgetStep);
        if (w == width && h == height && scale == volumeScale) {
            return false;
        }
        releaseAll();
        width = w;
        height = h;
        volumeScale = scale;
        volumeWidth = Math.max(1, (int) Math.ceil(w / scale));
        volumeHeight = Math.max(1, (int) Math.ceil(h / scale));
        return true;
    }

    public boolean has(Group g) {
        return made[g.ordinal()];
    }

    /**
     * Whether {@link #size}, {@link #releaseIdle} and {@link #need} of these groups would find everything as it has to be, and
     * so do nothing in GL.
     */
    boolean settled(int w, int h, int budgetStep, long nowNanos, Group... needed) {
        if (w != width || h != height || volumeScale(h, budgetStep) != volumeScale) {
            return false;
        }
        for (Group g : needed) {
            if (!has(g)) return false;
        }
        for (Group g : Group.values()) {
            if (idle(g, nowNanos)) return false;
        }
        return true;
    }

    private boolean idle(Group g, long nowNanos) {
        return made[g.ordinal()] && nowNanos - lastUsed[g.ordinal()] > IDLE_NANOS;
    }

    /** Makes a group if it is not made at this size (outside a frame's middle: never inside the world's drawing). */
    public void need(Group g, long nowNanos) {
        lastUsed[g.ordinal()] = nowNanos;
        if (made[g.ordinal()]) {
            return;
        }
        if (black == 0) {
            black = RealFxGl.texture2d(GL_RGBA8, GL_RGBA, GL_UNSIGNED_BYTE, 1, 1, false, 1);
            glClearTexImageCompat(black);
        }
        // from here on, so that one that fails half made is released with the others
        made[g.ordinal()] = true;
        int w = width;
        int h = height;
        switch (g) {
            case DEPTH -> {
                depthA = RealFxGl.texture2d(GL_R32F, GL_RED, GL_FLOAT, w, h, false, 1);
                depthB = RealFxGl.texture2d(GL_R32F, GL_RED, GL_FLOAT, w, h, false, 1);
                depthAFbo = RealFxGl.framebuffer(depthA);
                depthBFbo = RealFxGl.framebuffer(depthB);
            }
            case COPY -> {
                copy = RealFxGl.texture2d(GL_RGBA8, GL_RGBA, GL_UNSIGNED_BYTE, w, h, true, 1);
                copyFbo = RealFxGl.framebuffer(copy);
            }
            case EMIT -> {
                emit = RealFxGl.texture2d(GL_R11F_G11F_B10F, GL_RGB, GL_FLOAT, w, h, true, 1);
                emitFbo = RealFxGl.framebuffer(emit);
            }
            case LINES -> {
                lines = RealFxGl.texture2d(GL_R11F_G11F_B10F, GL_RGB, GL_FLOAT, w, h, true, 1);
                tint = RealFxGl.texture2d(GL_RGBA8, GL_RGBA, GL_UNSIGNED_BYTE, w, h, true, 1);
                linesFbo = RealFxGl.framebuffer(lines, tint);
            }
            case SURFACE -> {
                surface = RealFxGl.texture2d(GL_R11F_G11F_B10F, GL_RGB, GL_FLOAT, w, h, true, 1);
                surfaceFbo = RealFxGl.framebuffer(surface);
            }
            case VOLUME -> {
                volume = RealFxGl.texture2d(GL_RGBA16F, GL_RGBA, GL_FLOAT, volumeWidth, volumeHeight, true, 1);
                distort = RealFxGl.texture2d(GL_RGBA16F, GL_RGBA, GL_FLOAT, volumeWidth, volumeHeight, true, 1);
                volumeFbo = RealFxGl.framebuffer(volume);
                distortFbo = RealFxGl.framebuffer(distort);
                distortVolumeFbo = RealFxGl.framebuffer(distort, volume);
            }
            case BLOOM -> {
                for (int level = 0; level < 3; level++) {
                    int bw = Math.max(1, w / BLOOM_DIV[level]);
                    int bh = Math.max(1, h / BLOOM_DIV[level]);
                    for (int k = 0; k < 3; k++) {
                        int i = level * 3 + k;
                        bloomTex[i] = RealFxGl.texture2d(GL_RGBA16F, GL_RGBA, GL_FLOAT, bw, bh, true, 1);
                        bloomFbo[i] = RealFxGl.framebuffer(bloomTex[i]);
                        bloomW[i] = bw;
                        bloomH[i] = bh;
                    }
                }
            }
            case DOF -> {
                dofW = Math.max(1, (w + 7) / 8);
                dofH = Math.max(1, (h + 7) / 8);
                dofMap = RealFxGl.texture2d(GL_R16F, GL_RED, GL_FLOAT, dofW, dofH, false, 1);
                dofMapFbo = RealFxGl.framebuffer(dofMap);
                for (int i = 0; i < 2; i++) {
                    focus[i] = RealFxGl.texture2d(GL_R32F, GL_RED, GL_FLOAT, 1, 1, false, 1);
                    focusFbo[i] = RealFxGl.framebuffer(focus[i]);
                    glClearBufferfv(GL_COLOR, 0, new float[] {0, 0, 0, 0});
                }
                focusValid = false;
            }
        }
    }

    private static void glClearTexImageCompat(int texture) {
        int fbo = RealFxGl.framebuffer(texture);
        glClearBufferfv(GL_COLOR, 0, new float[] {0, 0, 0, 0});
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
        glDeleteFramebuffers(fbo);
    }

    /** A 1 x 1 transparent black texture for a sampler whose layer is not made. */
    public int black() {
        return black;
    }

    /** Depth copy B with nothing in it, as far as one sees. It must be made. */
    void emptyDepthB() {
        glBindFramebuffer(GL_FRAMEBUFFER, depthBFbo);
        glClearBufferfv(GL_COLOR, 0, new float[] {1, 1, 1, 1});
    }

    /** Drops the groups unused for ten seconds. */
    public void releaseIdle(long nowNanos) {
        for (Group g : Group.values()) {
            if (idle(g, nowNanos)) {
                release(g);
            }
        }
    }

    public boolean anyMade() {
        for (boolean m : made) {
            if (m) return true;
        }
        return false;
    }

    private void release(Group g) {
        switch (g) {
            case DEPTH -> {
                RealFxGl.deleteFramebuffer(depthAFbo);
                RealFxGl.deleteFramebuffer(depthBFbo);
                RealFxGl.deleteTexture(depthA);
                RealFxGl.deleteTexture(depthB);
                depthA = depthB = depthAFbo = depthBFbo = 0;
            }
            case COPY -> {
                RealFxGl.deleteFramebuffer(copyFbo);
                RealFxGl.deleteTexture(copy);
                copy = copyFbo = 0;
            }
            case EMIT -> {
                RealFxGl.deleteFramebuffer(emitFbo);
                RealFxGl.deleteTexture(emit);
                emit = emitFbo = 0;
            }
            case LINES -> {
                RealFxGl.deleteFramebuffer(linesFbo);
                RealFxGl.deleteTexture(lines);
                RealFxGl.deleteTexture(tint);
                lines = tint = linesFbo = 0;
            }
            case SURFACE -> {
                RealFxGl.deleteFramebuffer(surfaceFbo);
                RealFxGl.deleteTexture(surface);
                surface = surfaceFbo = 0;
            }
            case VOLUME -> {
                RealFxGl.deleteFramebuffer(volumeFbo);
                RealFxGl.deleteFramebuffer(distortFbo);
                RealFxGl.deleteFramebuffer(distortVolumeFbo);
                RealFxGl.deleteTexture(volume);
                RealFxGl.deleteTexture(distort);
                volume = distort = volumeFbo = distortFbo = distortVolumeFbo = 0;
            }
            case BLOOM -> {
                for (int i = 0; i < 9; i++) {
                    RealFxGl.deleteFramebuffer(bloomFbo[i]);
                    RealFxGl.deleteTexture(bloomTex[i]);
                    bloomFbo[i] = 0;
                    bloomTex[i] = 0;
                }
            }
            case DOF -> {
                RealFxGl.deleteFramebuffer(dofMapFbo);
                RealFxGl.deleteTexture(dofMap);
                dofMap = dofMapFbo = 0;
                for (int i = 0; i < 2; i++) {
                    RealFxGl.deleteFramebuffer(focusFbo[i]);
                    RealFxGl.deleteTexture(focus[i]);
                    focus[i] = 0;
                    focusFbo[i] = 0;
                }
                focusValid = false;
            }
        }
        made[g.ordinal()] = false;
    }

    public void releaseAll() {
        for (Group g : Group.values()) {
            if (made[g.ordinal()]) {
                release(g);
            }
        }
        RealFxGl.deleteTexture(black);
        black = 0;
        width = 0;
        height = 0;
        volumeScale = 0;
    }
}
