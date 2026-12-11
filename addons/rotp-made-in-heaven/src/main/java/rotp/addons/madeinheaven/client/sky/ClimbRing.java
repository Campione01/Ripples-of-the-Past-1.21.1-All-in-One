package rotp.addons.madeinheaven.client.sky;

import static org.lwjgl.opengl.GL45C.GL_TEXTURE_HEIGHT;
import static org.lwjgl.opengl.GL45C.GL_TEXTURE_WIDTH;
import static org.lwjgl.opengl.GL45C.GL_VIEWPORT;
import static org.lwjgl.opengl.GL45C.glGetIntegerv;
import static org.lwjgl.opengl.GL45C.glGetTextureLevelParameteri;

import java.io.IOException;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.IntBuffer;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.lwjgl.system.MemoryStack;
import org.slf4j.Logger;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.logging.LogUtils;

import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.ClientSkyPresentationProviders;
import rotp.core.api.client.render.ClientSkyRenderers;
import rotp.core.client.cosmos.CosmosCompositeHooks;
import rotp.core.client.cosmos.CosmosDepthMask;
import rotp.core.client.cosmos.CosmosFinalPaint;
import rotp.core.client.cosmos.CosmosPackRoute;
import rotp.core.client.cosmos.CosmosPackRouter;
import rotp.core.client.cosmos.CosmosRenderExtent;
import rotp.core.client.cosmos.CosmosShellDepth;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.addons.madeinheaven.client.cinematic.CriticalPointClient;
import rotp.addons.madeinheaven.client.cinematic.GpuPassTimer;
import rotp.addons.madeinheaven.client.cinematic.ScreenPass;
import rotp.addons.madeinheaven.state.TimeAccelerationState;
import rotp.addons.madeinheaven.state.TimeAccelerationState.ClimbSnapshot;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.ShaderInstance;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * The merged climb's ring of light (ADDENDUM-62 B.3, before the crossing), in place of the legacy band: as the climb
 * nears its end the sun and the moon run so fast that the eye keeps their path as arcs, which close into one ring
 * (AccelerationSkyRules, from the climb snapshot's sky rate and progress; program rotp_mih:climb_ring). Without shaders
 * it is light added over the sky before the world is drawn; under a shader pack the sky's depth is copied before the
 * pack's composites and the ring is added over the final image where the sky shows, along the pack's own sun path.
 */
@OnlyIn(Dist.CLIENT)
public final class ClimbRing {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** The sky's depth: what nothing was drawn over. */
    private static final int SKY_BITS = CosmosShellDepth.bits(1.0F);
    private static final CosmosDepthMask SKY = new CosmosDepthMask(SKY_BITS);
    private static final SkyBackdrop BACKDROP = new SkyBackdrop();
    private static final MethodHandle PATH_ROTATION = pathRotationHandle();
    private static final GpuPassTimer TIMER = new GpuPassTimer("climb_ring");
    private static ShaderInstance program;
    private static boolean wanted;
    private static boolean captured;
    private static boolean faulted;
    private static boolean loggedFault;

    /** One frame's ring. */
    record Ring(float strength, float degrees, float whole, float sunAngle, float seconds) {}

    private ClimbRing() {}

    /** At client construction. */
    public static void register() {
        CosmosCompositeHooks.register(MadeInHeavenAddon.id("climb_ring_sky"), ClimbRing::beforeComposites);
    }

    public static void onRegisterShaders(RegisterShadersEvent event) {
        program = null;
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), MadeInHeavenAddon.id("climb_ring"),
                    DefaultVertexFormat.POSITION), loaded -> program = loaded);
        }
        catch (IOException | RuntimeException failure) {
            LOGGER.error("Unable to load the climb's ring of light; the sky goes without it.", failure);
        }
    }

    /** Whether the merged climb runs here: its ring stands in for the legacy band, drawn or not. */
    static boolean replacesBand(ClientLevel level) {
        return MadeInHeavenAddon.accelerationState(level).climbSnapshot() != null;
    }

    @Nullable
    static Ring ring(ClientLevel level, float partial, boolean shaders) {
        TimeAccelerationState state = MadeInHeavenAddon.accelerationState(level);
        ClimbSnapshot climb = state.climbSnapshot();
        if (climb == null || !state.active() || !state.covers(level) || CriticalPointClient.hidesWorld()
                || level.effects().skyType() != DimensionSpecialEffects.SkyType.NORMAL
                || ClientSkyRenderers.suppressesClouds(level)) {
            return null;
        }
        float strength = AccelerationSkyRules.ringStrength(climb.progress()) * (1.0F - 0.8F * level.getRainLevel(partial));
        float degrees = AccelerationSkyRules.ringDegrees(climb.skyRate(), climb.progress());
        if (strength <= 0.0F || degrees < 1.0F) {
            return null;
        }
        float original = level.getTimeOfDay(partial);
        float shown = shaders ? ClientSkyPresentationProviders.shaderTimeOfDay(level, partial, original)
                : ClientSkyPresentationProviders.timeOfDay(level, partial, original);
        return new Ring(strength, degrees, AccelerationSkyRules.ringWhole(climb.progress()),
                (float) (shown * Math.PI * 2.0D), (level.getGameTime() % 72_000L + partial) / 20.0F);
    }

    /** At AFTER_SKY, in place of the legacy band: without shaders the ring now, under a pack only marked for later. */
    static void renderSky(RenderLevelStageEvent event, ClientLevel level) {
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        boolean shaders = CosmosPackRouter.general() != CosmosPackRoute.NO_SHADERS;
        Ring ring = ring(level, partial, shaders);
        if (shaders) {
            wanted = ring != null && !faulted && CosmosDepthMask.supported();
            return;
        }
        if (ring != null) {
            draw(ring, event.getModelViewMatrix(), event.getProjectionMatrix(), 0, 0, 0, 0.0F, false);
        }
    }

    /** At AFTER_LEVEL: under a shader pack, the ring over the final image where the sky shows. */
    static void renderOverPack(RenderLevelStageEvent event) {
        boolean paint = wanted && captured && !faulted;
        wanted = false;
        captured = false;
        ClientLevel level = Minecraft.getInstance().level;
        if (!paint || level == null || SKY.copy() == 0) {
            return;
        }
        Ring ring = ring(level, event.getPartialTick().getGameTimeDeltaPartialTick(false), true);
        if (ring != null) {
            draw(ring, event.getModelViewMatrix(), event.getProjectionMatrix(), SKY.copy(), SKY.width(), SKY.height(),
                    pathRotation(), true);
        }
    }

    // The core's pre-composite hook: a copy of the depth, which says where only sky is.
    private static void beforeComposites() {
        if (!wanted || faulted) {
            return;
        }
        RenderSystem.assertOnRenderThread();
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer viewport = stack.mallocInt(4);
            glGetIntegerv(GL_VIEWPORT, viewport);
            int x = viewport.get(0);
            int y = viewport.get(1);
            int width = viewport.get(2);
            int height = viewport.get(3);
            int[] scaled = CosmosRenderExtent.scaledOrNull(width, height);
            if (scaled != null) {
                width = scaled[0];
                height = scaled[1];
            }
            else if (CosmosRenderExtent.unavailable()) {
                throw new IllegalStateException("the render extent is unavailable");
            }
            int depth = Minecraft.getInstance().getMainRenderTarget().getDepthTextureId();
            if (depth <= 0 || width <= 0 || height <= 0 || x < 0 || y < 0
                    || x + width > glGetTextureLevelParameteri(depth, 0, GL_TEXTURE_WIDTH)
                    || y + height > glGetTextureLevelParameteri(depth, 0, GL_TEXTURE_HEIGHT)) {
                throw new IllegalStateException("the world's viewport is outside its depth texture");
            }
            SKY.capture(depth, x, y, width, height, 1.0F, false, viewport, stack);
            captured = true;
        }
        catch (RuntimeException | LinkageError failure) {
            faulted = true;
            if (!loggedFault) {
                loggedFault = true;
                LOGGER.warn("The climb's ring cannot find the sky under this shader pack; it goes without the ring.", failure);
            }
        }
    }

    private static void draw(Ring ring, Matrix4fc view, Matrix4fc projection, int mask, int maskWidth, int maskHeight,
            float pathDegrees, boolean overPack) {
        ShaderInstance shader = program;
        if (shader == null) {
            return;
        }
        double tilt = Math.toRadians(pathDegrees);
        TIMER.begin();
        try {
            // over a pack's picture its clouds are sky pixels too: the program fades the ring where the picture is cloud
            int backdrop = overPack ? BACKDROP.capture() : 0;
            ScreenPass.draw(shader, mask, backdrop, ScreenPass.Blend.ADD, uniforms -> {
                uniforms.safeGetUniform("InvViewProj").set(new Matrix4f(projection).mul(view).invert());
                uniforms.safeGetUniform("PixelAngle").set(2.0F / (projection.m11() * CosmosFinalPaint.viewportHeight()));
                uniforms.safeGetUniform("MaskSize").set((float) maskWidth, (float) maskHeight);
                uniforms.safeGetUniform("UseMask").set(mask != 0 ? 1 : 0);
                uniforms.safeGetUniform("UseBackdrop").set(backdrop != 0 ? 1 : 0);
                uniforms.safeGetUniform("MarkerA").set(SKY_BITS);
                uniforms.safeGetUniform("MarkerB").set(SKY_BITS);
                uniforms.safeGetUniform("PathE1").set(-1.0F, 0.0F, 0.0F);
                uniforms.safeGetUniform("PathE2").set(0.0F, (float) Math.cos(tilt), (float) -Math.sin(tilt));
                uniforms.safeGetUniform("SunAngle").set(ring.sunAngle());
                uniforms.safeGetUniform("RingDegrees").set(ring.degrees());
                uniforms.safeGetUniform("Whole").set(ring.whole());
                uniforms.safeGetUniform("Strength").set(ring.strength());
                uniforms.safeGetUniform("Seconds").set(ring.seconds());
            });
        }
        catch (RuntimeException | LinkageError failure) {
            if (!loggedFault) {
                loggedFault = true;
                LOGGER.warn("The climb's ring could not draw; the sky goes without it.", failure);
            }
        }
        finally {
            TIMER.end();
        }
    }

    /** The running shader pack's sun path rotation in degrees, through the core; 0 without a pack. */
    static float pathRotation() {
        if (PATH_ROTATION == null) {
            return 0.0F;
        }
        try {
            float degrees = (float) PATH_ROTATION.invokeExact();
            return Float.isFinite(degrees) ? degrees : 0.0F;
        }
        catch (Throwable failure) {
            if (failure instanceof Error error && !(error instanceof LinkageError)) {
                throw error;
            }
            return 0.0F;
        }
    }

    // Looked up when the class loads, so that a core from before the sun path API still runs the ring on vanilla's path.
    @Nullable
    private static MethodHandle pathRotationHandle() {
        try {
            return MethodHandles.publicLookup().findStatic(ClientRenderCompatibility.class, "shaderSunPathRotation",
                    MethodType.methodType(float.class));
        }
        catch (ReflectiveOperationException | LinkageError absent) {
            LOGGER.info("The core has no shader sun path yet: the climb's ring follows vanilla's sun path under shader packs.");
            return null;
        }
    }

    /** On leaving a world: nothing of a frame is kept, and the depth copy goes. */
    public static void release() {
        RenderSystem.assertOnRenderThread();
        wanted = false;
        captured = false;
        faulted = false;
        SKY.close();
        BACKDROP.close();
    }
}
