package rotp.addons.twoh.client.canonfx.real;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.slf4j.Logger;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.blackhole.BlackHoleDepthCopy;
import rotp.addons.twoh.client.blackhole.BlackHoleDof;
import rotp.addons.twoh.client.canonfx.CanonFxConfig;
import rotp.addons.twoh.client.canonfx.FxDraw;
import rotp.addons.twoh.client.canonfx.bolt.real.RealBolts;
import rotp.addons.twoh.client.canonfx.fog.real.RealDarkFog;
import rotp.addons.twoh.client.canonfx.fog.real.RealErosion;
import rotp.addons.twoh.client.canonfx.haze.real.RealHaze;
import rotp.addons.twoh.client.canonfx.infuse.real.RealInfuse;
import rotp.addons.twoh.client.canonfx.hit.RealTrueHit;
import rotp.addons.twoh.client.canonfx.armament.RealArmament;
import rotp.addons.twoh.client.canonfx.refvideo.real.RealMarkCracks;
import rotp.addons.twoh.client.canonfx.refvideo.real.RealRefAura;
import rotp.addons.twoh.client.canonfx.refvideo.real.RealRefErase;
import rotp.addons.twoh.client.canonfx.rift.real.RealRift;
import rotp.addons.twoh.client.canonfx.wind.real.RealWhirlwind;
import rotp.addons.twoh.client.canonfx.wind.real.RealWindPressure;
import rotp.addons.twoh.client.env.real.RealEnv;
import rotp.addons.twoh.client.fx.RealAscension;
import rotp.addons.twoh.client.realm.RealCopy;
import rotp.core.client.cosmos.CosmosPackRoute;
import rotp.core.client.cosmos.CosmosPackRouter;
import rotp.core.client.cosmos.CosmosRenderExtent;

/**
 * The realistic version of the canon FX (CANON-FX.md 12): the client setting {@code realisticSkillEffects} (on by
 * default, read every frame, so a change shows on the next frame with no restart and effects already playing change
 * look), the eight effects' realistic parts in a fixed order, the route (the vanilla frame, or after any Iris pack's
 * final image; logged when it changes), and the frame's steps: the depth copies (after the opaque scene; before a pack's
 * composites or at the end of the vanilla frame), the effects' world geometry, and after the frame the batch, the GPU
 * pass and its budget. An effect is drawn the realistic way only while the setting is on, its realistic part is ready and
 * nothing has failed; a failure is logged once and every effect goes back to its classic picture until the next resource
 * reload. The black hole does not read the setting.
 */
@OnlyIn(Dist.CLIENT)
public final class RealFx {
    private static final Logger LOGGER = LogUtils.getLogger();

    /** The eight effects (CANON-FX.md 3, 12.4), in drawing order. */
    public enum Item { BOLTS, WHIRLWIND, WIND_PRESSURE, HAZE, DARK_FOG, EROSION, RIFT, INFUSE, TRUE_HIT, ARMAMENT, MARK_CRACKS, REF_AURA, REF_ERASE, ASCENSION, REALM_COPY, ENV }

    /** Their realistic parts, one per {@link Item}, in the same order. */
    public static final List<RealFxItem> ITEMS = List.of(RealBolts.INSTANCE, RealWhirlwind.INSTANCE,
            RealWindPressure.INSTANCE, RealHaze.INSTANCE, RealDarkFog.INSTANCE, RealErosion.INSTANCE, RealRift.INSTANCE,
            RealInfuse.INSTANCE, RealTrueHit.INSTANCE,
            RealArmament.INSTANCE, RealMarkCracks.INSTANCE, RealRefAura.INSTANCE, RealRefErase.INSTANCE,
            RealAscension.INSTANCE, RealCopy.INSTANCE, RealEnv.INSTANCE);

    public static final ResourceManagerReloadListener RELOAD = RealFx::reload;

    private static final RealFxTargets TARGETS = new RealFxTargets();
    private static final RealFxBatch BATCH = new RealFxBatch();
    private static final RealFxFrame FRAME = new RealFxFrame();
    private static final RealFxBudget BUDGET = new RealFxBudget();
    private static boolean failed;
    private static boolean failureLogged;
    @Nullable private static Boolean lastOn;
    @Nullable private static CosmosPackRoute lastRoute;
    private static boolean wanted;
    private static boolean depthA;
    private static boolean depthB;
    /**
     * Depth copy A was used in the last frame (something drawn in view, or the Haze film read it): only then is it
     * taken mid-frame; a frame that starts drawing with none takes it at its end instead.
     */
    private static boolean depthUsed;
    private static boolean depthUsedNow;
    private static long lastFrameNanos;
    private static final float[] DEPTH_SCALE = {1.0F, 1.0F};
    @Nullable private static RealFxView frameView;

    private RealFx() {}

    public static RealFxItem item(Item item) {
        return ITEMS.get(item.ordinal());
    }

    /** The setting is on, the programs are built and nothing has failed. */
    public static boolean enabled() {
        return CanonFxConfig.realisticSkillEffects() && RealFxShaders.built() && !failed;
    }

    /** This effect is drawn the realistic way now (its classic picture is not). */
    public static boolean draws(Item item) {
        return enabled() && item(item).ready();
    }

    /** The realistic step's targets, for the shared samplers of a pass that runs outside the step. */
    static RealFxTargets targets() {
        return TARGETS;
    }

    public static boolean underPack() {
        CosmosPackRoute route = CosmosPackRouter.general();
        if (route != lastRoute) {
            lastRoute = route;
            LOGGER.info("Canon FX realistic: route {}", route);
        }
        return route != CosmosPackRoute.NO_SHADERS;
    }

    // ---- resources ----

    private static void reload(ResourceManager resources) {
        RenderSystem.assertOnRenderThread();
        failed = false;
        failureLogged = false;
        try {
            List<RealFxShaders.Spec> specs = RealFxShaders.all(ITEMS);
            RealFxShaders.build(specs, path -> read(resources, path));
            LOGGER.info("Canon FX realistic: {} programs built", specs.size());
        } catch (RuntimeException | LinkageError e) {
            fail("building the programs", e);
        }
    }

    private static String read(ResourceManager resources, String path) {
        ResourceLocation id = TheWorldOverHeavenAddon.id(normalize(RealFxShaders.ROOT + path));
        Optional<Resource> resource = resources.getResource(id);
        if (resource.isEmpty()) {
            throw new IllegalStateException("no " + id);
        }
        try (InputStream in = resource.get().open()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("cannot read " + id, e);
        }
    }

    /** A resource path with its ".." steps taken (an include of the add-on's other shaders, e.g. heaven_static). */
    static String normalize(String path) {
        java.util.ArrayDeque<String> parts = new java.util.ArrayDeque<>();
        for (String p : path.split("/")) {
            if (p.equals("..")) {
                if (parts.isEmpty()) throw new IllegalArgumentException("bad path " + path);
                parts.removeLast();
            } else if (!p.isEmpty() && !p.equals(".")) {
                parts.addLast(p);
            }
        }
        return String.join("/", parts);
    }

    private static void fail(String what, Throwable e) {
        failed = true;
        if (!failureLogged) {
            failureLogged = true;
            LOGGER.warn("Canon FX realistic: {} failed; the classic effects are drawn from now on.", what, e);
        }
    }

    // ---- the frame ----

    /** Frame start: the setting's log line, the targets' size, idle targets dropped, the depth copies' targets made. */
    public static void beginFrame() {
        boolean on = CanonFxConfig.realisticSkillEffects();
        if (lastOn == null || on != lastOn) {
            lastOn = on;
            LOGGER.info("Canon FX realistic: {}", on ? "on" : "off");
        }
        depthA = false;
        depthB = false;
        wanted = false;
        frameView = null;
        depthUsed = depthUsedNow;
        depthUsedNow = false;
        if (!enabled()) {
            return;
        }
        wanted = anyActive();
        if (!wanted && !TARGETS.anyMade()) {
            return;
        }
        guarded("the targets", () -> {
            RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
            long now = System.nanoTime();
            RealFxGl.saving(() -> {
                TARGETS.size(main.width, main.height, BUDGET.step());
                TARGETS.releaseIdle(now);
                if (wanted && depthUsed) {
                    TARGETS.need(RealFxTargets.Group.DEPTH, now);
                }
            });
        });
    }

    private static boolean anyActive() {
        for (RealFxItem item : ITEMS) {
            if (item.ready() && item.active()) {
                return true;
            }
        }
        return false;
    }

    /**
     * AFTER_BLOCK_ENTITIES: the items' world geometry drawn with raw GL (the GL state saved around it), then the opaque
     * scene's depth (raw GL; never a new GL object here).
     */
    public static void afterOpaque(ClientLevel level, Camera camera, Matrix4f view, Matrix4f projection, float partial,
                                   float now) {
        if (wanted && enabled()) {
            RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
            RealFxView v = view(level, camera, view, projection, partial, now, main);
            frameView = v;
            for (RealFxItem item : ITEMS) {
                if (item.ready() && item.active()) {
                    guarded("the world geometry of " + item.item(), () -> RealFxGl.saving(() -> item.opaque(v, level, now)));
                }
            }
        }
        if (wanted && depthUsed && TARGETS.has(RealFxTargets.Group.DEPTH)) {
            depthA = copyDepth("depth copy A", TARGETS.depthAFbo);
        }
    }

    /** The core's pre-composite hook under a shader pack: the depth with translucent surfaces and the hand. */
    public static void beforeComposites() {
        if (wanted && depthA && TARGETS.has(RealFxTargets.Group.DEPTH)) {
            depthB = copyDepth("depth copy B", TARGETS.depthBFbo);
        }
    }

    private static boolean copyDepth(String what, int fbo) {
        RenderSystem.assertOnRenderThread();
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        if (main.width != TARGETS.width() || main.height != TARGETS.height() || main.getDepthTextureId() <= 0) {
            return false;
        }
        try {
            int[] scaled = CosmosRenderExtent.scaledOrNull(main.width, main.height);
            DEPTH_SCALE[0] = scaled == null ? 1.0F : scaled[0] / (float) main.width;
            DEPTH_SCALE[1] = scaled == null ? 1.0F : scaled[1] / (float) main.height;
            BlackHoleDepthCopy.copy(main.getDepthTextureId(), fbo, main.width, main.height);
            return true;
        } catch (RuntimeException | LinkageError e) {
            fail(what, e);
            return false;
        }
    }

    /** AFTER_PARTICLES: the effects' world geometry, with the frame's buffers. */
    public static void world(FxDraw.Ctx ctx, ClientLevel level, float now, float partial) {
        if (!enabled()) {
            return;
        }
        for (RealFxItem item : ITEMS) {
            if (item.ready() && item.active()) {
                try {
                    item.world(ctx, level, now, partial);
                } catch (RuntimeException | LinkageError e) {
                    fail("the world geometry of " + item.item(), e);
                    return;
                }
            }
        }
    }

    /** AFTER_LEVEL (after the pack's final image): the batch, the GPU pass, its budget. */
    public static void afterLevel(ClientLevel level, Camera camera, Matrix4f view, Matrix4f projection, float partial,
                                  float now) {
        // an effect that began during this frame (a bolt handed over by its renderer) is drawn this frame too
        if (!enabled() || !wanted && !anyActive()) {
            return;
        }
        RenderSystem.assertOnRenderThread();
        boolean pack = underPack();
        guarded("the frame", () -> {
            RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
            Vec3 cam = camera.getPosition();
            RealFxView v = view(level, camera, view, projection, partial, now, main);
            BATCH.begin(v);
            FRAME.begin(level, BATCH, BUDGET, cam, now, partial, pack);
            for (RealFxItem item : ITEMS) {
                if (item.ready() && item.active()) {
                    BATCH.beginGroup();
                    item.collect(FRAME);
                    BATCH.endGroup();
                }
            }
            // nothing in view: nothing run (no target, depth copy, frame copy, bloom or composite; no GPU time)
            if (BATCH.isEmpty() || RealFxRenderer.rect(v, BATCH) == null) {
                return;
            }
            depthUsedNow = true;
            long nanos = System.nanoTime();
            RealFxGl.saving(() -> {
                if (TARGETS.size(main.width, main.height, BUDGET.step())) {
                    depthA = false;
                    depthB = false;
                }
                TARGETS.need(RealFxTargets.Group.DEPTH, nanos);
            });
            if (!depthA) {
                copyDepth("depth copy A", TARGETS.depthAFbo);
            }
            if (!depthB || !pack) {
                // with no pack the end of the frame holds the translucent surfaces (the hand comes after us)
                copyDepth("depth copy B", TARGETS.depthBFbo);
            }
            if (failed) {
                return;
            }
            RealFxRenderer.Inputs in = new RealFxRenderer.Inputs(main.getColorTextureId(), main.frameBufferId,
                    dof(pack, projection.m11(), nanos), BUDGET.lightCap());
            BUDGET.begin(BUDGET.capped(BATCH));
            RealFxRenderer.timing = BUDGET;
            try {
                RealFxRenderer.render(v, BATCH, TARGETS, in, nanos);
            } finally {
                RealFxRenderer.timing = null;
            }
            BUDGET.end();
            if (BUDGET.takeChanged()) {
                LOGGER.info("Canon FX realistic: budget step {} ({} ms)", BUDGET.step(), BUDGET.lastMs());
            }
        });
    }

    /** The camera of the frame being drawn (an item drawing outside the realistic step, e.g. the Haze film). */
    public static RealFxView view(ClientLevel level, Camera camera, Matrix4f view, Matrix4f projection, float partial,
                                  float now, RenderTarget main) {
        Matrix4f viewProj = new Matrix4f(projection).mul(view);
        Matrix4f inv = new Matrix4f(viewProj).invert();
        Vec3 cam = camera.getPosition();
        Vector3f fwd = new Vector3f(camera.getLookVector());
        Vector3f up = new Vector3f(camera.getUpVector());
        Vector3f right = new Vector3f(camera.getLeftVector()).negate();
        RealFxLight.Sky sky = RealFxLight.at(level, cam, partial);
        return new RealFxView(main.width, main.height, viewProj, inv, cam.x, cam.y, cam.z, fwd, right, up, projection.m11(),
                DEPTH_SCALE[0], DEPTH_SCALE[1], now, sky.sunDir(), sky.sun(), sky.ambient());
    }

    /** The pack's depth of field, followed only while the pack's own is on (BLACKHOLE-FX.md 6.4). */
    private static RealFxRenderer.Dof dof(boolean pack, float p11, long nanos) {
        float seconds = lastFrameNanos == 0L ? 1.0F : Math.min((nanos - lastFrameNanos) / 1.0E9F, 1.0F);
        lastFrameNanos = nanos;
        BlackHoleDof.Settings s = BlackHoleDof.current(pack);
        float blend = BlackHoleDof.blend(s, seconds);
        return switch (s.kind()) {
            case OFF -> RealFxRenderer.Dof.OFF;
            case ITRP -> new RealFxRenderer.Dof(1, s.a(), s.b(), s.reference() ? p11 * p11 : p11, blend, s.fixedFocus());
            case MAKEUP -> new RealFxRenderer.Dof(2, s.a(), 0.05F, BlackHoleDof.fovYInverse(p11), blend, s.fixedFocus());
        };
    }

    private static void guarded(String what, Runnable step) {
        RenderSystem.assertOnRenderThread();
        try {
            step.run();
        } catch (RuntimeException | LinkageError e) {
            fail(what, e);
        }
    }

    // ---- ticks and leaving ----

    public static void tick(ClientLevel level) {
        for (RealFxItem item : ITEMS) {
            item.tick(level);
        }
    }

    /**
     * The world was left (logout, another dimension): the effects, and the frame and camera that still name the old
     * level and its player, so nothing drawn after the change can reach them.
     */
    public static void clear() {
        for (RealFxItem item : ITEMS) {
            item.clear();
        }
        FRAME.release();
        frameView = null;
        wanted = false;
    }

    /** Logout: the targets, the effects' GL objects and the budget go; the programs and tables stay with the client. */
    public static void close() {
        RenderSystem.assertOnRenderThread();
        clear();
        RealFxGl.saving(() -> {
            TARGETS.releaseAll();
            for (RealFxItem item : ITEMS) {
                item.close();
            }
            RealFxRenderer.close();
            BUDGET.close();
        });
        BUDGET.reset();
        lastFrameNanos = 0L;
        wanted = false;
        depthUsed = false;
        depthUsedNow = false;
    }

    /** This frame's camera, taken at the opaque scene's depth copy; null when the realistic step took none. */
    @Nullable
    public static RealFxView frameView() {
        return frameView;
    }

    /** Depth copy A of this frame (the opaque scene), or 0 when none was taken; asking keeps it taken next frame. */
    public static int frameDepthA() {
        if (wanted) {
            depthUsedNow = true;
        }
        return depthA && TARGETS.has(RealFxTargets.Group.DEPTH) ? TARGETS.depthA : 0;
    }

    /** A failure in an item's own drawing outside the realistic step: every effect goes back to its classic picture. */
    public static void report(String what, Throwable e) {
        fail(what, e);
    }

    /** The isolate's fixture and the logs: the budget's step and the last measured GPU time. */
    public static String status() {
        return "realistic " + (enabled() ? "on" : "off") + ", step " + BUDGET.step() + ", last " + BUDGET.lastMs() + " ms";
    }
}
