package rotp.addons.twoh.client.realm;

import static org.lwjgl.opengl.GL30C.GL_R32F;

import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.lwjgl.opengl.GL11C;
import org.slf4j.Logger;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.blackhole.BlackHoleDepthCopy;
import rotp.addons.twoh.client.canonfx.CanonFxConfig;
import rotp.addons.twoh.client.canonfx.real.RealFxGl;
import rotp.core.client.cosmos.CosmosFinalPaint;
import rotp.core.client.cosmos.CosmosShellDepth;

/**
 * The realm's ground mist (ADDENDUM-56 section 3; REALM-FX.md 11.3), one fullscreen pass of {@code heaven_mist} after the
 * level, both looks and both routes: with no shader pack it reads its own copy of the frame's depth (the copy's target is
 * made at the frame's start, never mid-frame), under a pack the void shell's mask, which is the depth before the shell
 * moved (the shell's own pixels, the sky, count as far). The pattern is the world's: its lattice offset at the paint's
 * origin is worked out here in double precision and handed over as integer and fraction.
 */
@OnlyIn(Dist.CLIENT)
public final class HeavenMist {
    private static final Logger LOGGER = LogUtils.getLogger();
    static final double DRIFT_X = 0.30;
    static final double DRIFT_Z = 0.12;
    static final double SCALE_X = 0.045;
    static final double SCALE_Z = 0.11;
    static final double FLOW_X = 0.03;
    private static final Matrix4f INVERSE = new Matrix4f();

    @Nullable private static ShaderInstance program;
    private static boolean failed;
    private static boolean failureLogged;
    private static int depthTexture;
    private static int depthFbo;
    private static int width;
    private static int height;

    private HeavenMist() {}

    static void setProgram(ShaderInstance shader) {
        program = shader;
        failed = false;
    }

    /**
     * The pattern's lattice offset at the origin (x, z of a multiple of 1024 blocks), {fraction x, fraction z, integer x,
     * integer z}: realistic, the world's x 0.045 and z 0.11 drifting (0.3, 0.12) blocks a second, x also flowing 0.03 a
     * second; classic, the same on half-block cells, whose drift goes in separately ({@link #drift}).
     */
    public static float[] lattice(boolean realistic, double originX, double originZ, double seconds) {
        double ox = originX * SCALE_X + (realistic ? FLOW_X - DRIFT_X * SCALE_X : FLOW_X) * seconds;
        double oz = originZ * SCALE_Z - (realistic ? DRIFT_Z * SCALE_Z * seconds : 0.0);
        double ix = Math.floor(ox);
        double iz = Math.floor(oz);
        return new float[] {(float) (ox - ix), (float) (oz - iz), (float) ix, (float) iz};
    }

    /** The classic pattern's drift in blocks, taken before its half-block cells. */
    public static float[] drift(double seconds) {
        return new float[] {(float) (DRIFT_X * seconds), (float) (DRIFT_Z * seconds)};
    }

    /** Frame start, in the realm with no shader pack: this frame's depth copy target, the main target's size. */
    static void beginFrame(boolean realm, boolean pack) {
        if (!realm || pack || failed) {
            return;
        }
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        if (main.width == width && main.height == height && depthTexture != 0) {
            return;
        }
        try {
            RealFxGl.saving(() -> {
                release();
                depthTexture = RealFxGl.texture2d(GL_R32F, GL11C.GL_RED, GL11C.GL_FLOAT, main.width, main.height, false, 1);
                depthFbo = RealFxGl.framebuffer(depthTexture);
                width = main.width;
                height = main.height;
            });
        } catch (RuntimeException | LinkageError e) {
            fail(e);
        }
    }

    /** The depth this frame's pass read (the glass reads it too); NONE when the pass did not run. */
    private static HeavenRealmPaint.Mask used = HeavenRealmPaint.Mask.NONE;

    static HeavenRealmPaint.Mask depthThisFrame() {
        return used;
    }

    /** AFTER_LEVEL in the realm, after the paint; mask: the shell's under a pack, else none. */
    static void draw(ClientLevel level, Matrix4fc view, Matrix4fc projection, Vec3 camera, float partial,
                     HeavenRealmPaint.Mask mask, boolean pack) {
        used = HeavenRealmPaint.Mask.NONE;
        ShaderInstance shader = program;
        if (shader == null || failed || camera.y <= HeavenRealm.FLOOR_TOP) {
            return;
        }
        int depth;
        float w;
        float h;
        if (pack) {
            if (mask.texture() == 0) {
                return;
            }
            depth = mask.texture();
            w = mask.width();
            h = mask.height();
        } else {
            RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
            if (depthFbo == 0 || main.width != width || main.height != height || main.getDepthTextureId() <= 0) {
                return;
            }
            try {
                BlackHoleDepthCopy.copy(main.getDepthTextureId(), depthFbo, width, height);
            } catch (RuntimeException | LinkageError e) {
                fail(e);
                return;
            }
            depth = depthTexture;
            w = width;
            h = height;
        }
        boolean realistic = CanonFxConfig.realisticSkillEffects();
        double seconds = ((level.getGameTime() % 72000L) + partial) / 20.0;
        Vec3 origin = HeavenRealm.origin(camera);
        float[] lattice = lattice(realistic, origin.x, origin.z, seconds);
        float[] drift = drift(seconds);
        used = new HeavenRealmPaint.Mask(depth, (int) w, (int) h);
        try {
            CosmosFinalPaint.draw(shader, depth, 1.0F, s -> {
                s.safeGetUniform("InvViewProj").set(INVERSE.set(projection).mul(view).invert());
                s.safeGetUniform("CameraRel").set((float) (camera.x - origin.x), (float) (camera.y - origin.y),
                        (float) (camera.z - origin.z));
                s.safeGetUniform("FloorY").set(HeavenRealm.FLOOR_TOP - (float) origin.y);
                s.safeGetUniform("Mist").set(realistic ? 1.0F : 0.0F, HeavenSky55.evolved() ? 1.0F : 0.0F,
                        pack ? 1.0F : 0.0F, 0.0F);
                s.safeGetUniform("MistLattice").set(lattice[0], lattice[1], lattice[2], lattice[3]);
                s.safeGetUniform("MistDrift").set(drift[0], drift[1]);
                s.safeGetUniform("MarkerA").set(CosmosShellDepth.bits(HeavenRealmShell.DEPTH));
                s.safeGetUniform("MarkerB").set(CosmosShellDepth.bits(HeavenRealmShell.READ_BACK_DEPTH));
                s.safeGetUniform("DepthSize").set(w, h);
            });
        } catch (RuntimeException | LinkageError e) {
            fail(e);
        }
    }

    private static void fail(Throwable e) {
        failed = true;
        if (!failureLogged) {
            failureLogged = true;
            LOGGER.warn("Heaven realm: the ground mist failed; the realm stays without it.", e);
        }
    }

    private static void release() {
        RealFxGl.deleteFramebuffer(depthFbo);
        RealFxGl.deleteTexture(depthTexture);
        depthFbo = 0;
        depthTexture = 0;
        width = 0;
        height = 0;
    }

    static void close() {
        RenderSystem.assertOnRenderThread();
        release();
        failed = false;
        failureLogged = false;
    }
}
