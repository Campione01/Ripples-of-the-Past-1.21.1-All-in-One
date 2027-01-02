package rotp.addons.twoh.client.canonfx.real;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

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
import rotp.addons.twoh.client.canonfx.bend.BendField;
import rotp.addons.twoh.client.canonfx.bolt.real.RealBolts;
import rotp.addons.twoh.client.canonfx.fog.real.RealDarkFog;
import rotp.addons.twoh.client.canonfx.fog.real.RealErosion;
import rotp.addons.twoh.client.canonfx.haze.real.RealHaze;
import rotp.addons.twoh.client.canonfx.infuse.real.RealInfuse;
import rotp.addons.twoh.client.canonfx.hit.RealTrueHit;
import rotp.addons.twoh.client.canonfx.armament.RealArmament;
import rotp.addons.twoh.client.canonfx.overwrite.lasting.RealArmor;
import rotp.addons.twoh.client.canonfx.overwrite.lasting.RealBodyTime;
import rotp.addons.twoh.client.canonfx.overwrite.lasting.RealCharge;
import rotp.addons.twoh.client.canonfx.overwrite.lasting.RealEcho;
import rotp.addons.twoh.client.canonfx.overwrite.lasting.RealHeldShots;
import rotp.addons.twoh.client.canonfx.overwrite.lasting.RealPlace;
import rotp.addons.twoh.client.canonfx.overwrite.real.RealOverwrite;
import rotp.addons.twoh.client.canonfx.refvideo.real.RealEraseMotes;
import rotp.addons.twoh.client.canonfx.refvideo.real.RealRefAura;
import rotp.addons.twoh.client.canonfx.rift.real.RealRift;
import rotp.addons.twoh.client.canonfx.wind.real.RealWhirlwind;
import rotp.addons.twoh.client.canonfx.wind.real.RealWindPressure;
import rotp.addons.twoh.client.env.real.RealEnv;
import rotp.addons.twoh.client.fx.RealAscension;
import rotp.addons.twoh.client.realm.RealCopy;
import rotp.addons.twoh.client.selfoverwrite.SelfOverwriteLightItem;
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

    /**
     * The effects (CANON-FX.md 3, 12.4), in drawing order. OVERWRITE stays the last: it draws the flames that REF_AURA and
     * those from CHARGE on have asked for in the same frame.
     */
    public enum Item { BOLTS, WHIRLWIND, WIND_PRESSURE, HAZE, DARK_FOG, EROSION, RIFT, INFUSE, TRUE_HIT, ARMAMENT, REF_AURA, ERASE_MOTES, ASCENSION, REALM_COPY, SELF_OVERWRITE, ENV, CHARGE, AURA_ARMOR, HELD_SHOTS, BODY_TIME, POSITION_ECHO, PLACE, OVERWRITE }

    /** Their realistic parts, one per {@link Item}, in the same order. */
    public static final List<RealFxItem> ITEMS = List.of(RealBolts.INSTANCE, RealWhirlwind.INSTANCE,
            RealWindPressure.INSTANCE, RealHaze.INSTANCE, RealDarkFog.INSTANCE, RealErosion.INSTANCE, RealRift.INSTANCE,
            RealInfuse.INSTANCE, RealTrueHit.INSTANCE,
            RealArmament.INSTANCE, RealRefAura.INSTANCE, RealEraseMotes.INSTANCE,
            RealAscension.INSTANCE, RealCopy.INSTANCE, new SelfOverwriteLightItem(Item.SELF_OVERWRITE), RealEnv.INSTANCE,
            RealCharge.INSTANCE, RealArmor.INSTANCE, RealHeldShots.INSTANCE, RealBodyTime.INSTANCE, RealEcho.INSTANCE,
            RealPlace.INSTANCE, RealOverwrite.INSTANCE);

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
    /** The camera this frame's effects were collected for, until the hands are drawn. */
    @Nullable private static RealFxView drawnView;
    /** The GPU pass has run in this frame: something was in view, and both depth copies are there. */
    private static boolean stepRan;
    /** Depth copy B holds the hands of this frame (no pack). */
    private static boolean handsDepth;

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
        // made anew when they are needed next: should the programs fail, the classic pictures have no use for them
        guarded("releasing the targets", RealFx::releaseObjects);
        try {
            List<RealFxShaders.Spec> specs = RealFxShaders.all(ITEMS);
            // no item: the bending is one for both looks and draws itself (BendFx)
            specs.addAll(BendField.PROGRAMS);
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
        // the classic effects have no use for them, and the next reload makes them anew
        try {
            releaseObjects();
        } catch (RuntimeException | LinkageError ignored) {
            // the context itself may be what failed, and that has been logged: the objects go with it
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
        drawnView = null;
        stepRan = false;
        handsDepth = false;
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
            RealFxTargets.Group[] needed = wanted && depthUsed ? new RealFxTargets.Group[] {RealFxTargets.Group.DEPTH}
                    : new RealFxTargets.Group[0];
            Runnable targets = () -> {
                TARGETS.size(main.width, main.height, BUDGET.step());
                TARGETS.releaseIdle(now);
                for (RealFxTargets.Group g : needed) {
                    TARGETS.need(g, now);
                }
            };
            // in nearly every frame there is nothing to make or drop, and asking for the GL state may wait for the driver
            if (TARGETS.settled(main.width, main.height, BUDGET.step(), now, needed)) {
                targets.run();
            } else {
                RealFxGl.saving(targets);
            }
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
                if (!failed && item.ready() && item.active() && item.drawsOpaque()) {
                    guarded("the world geometry of " + item.item(), () -> RealFxGl.saving(() -> item.opaque(v, level, now)));
                }
            }
        }
        if (wanted && depthUsed && TARGETS.has(RealFxTargets.Group.DEPTH)) {
            depthA = copyDepth("depth copy A", midFrame(TARGETS.depthAFbo));
        }
    }

    /** The core's pre-composite hook under a shader pack: the depth with translucent surfaces and the hand. */
    public static void beforeComposites() {
        if (wanted && depthA && TARGETS.has(RealFxTargets.Group.DEPTH)) {
            depthB = copyDepth("depth copy B", midFrame(TARGETS.depthBFbo));
        }
    }

    /** The main target's depth as it is now, by itself in the middle of the frame. */
    private static Consumer<RenderTarget> midFrame(int fbo) {
        return main -> BlackHoleDepthCopy.copy(main.getDepthTextureId(), fbo, main.width, main.height);
    }

    /** The same inside {@link RealFxGl#saving}. */
    private static Consumer<RenderTarget> inStep(int fbo) {
        return main -> BlackHoleDepthCopy.copyUnsaved(main.getDepthTextureId(), fbo, main.width, main.height);
    }

    /**
     * Inside {@link RealFxGl#saving}, for a frame that is finished but for the hand and that no pack has drawn
     * ({@link BlackHoleDepthCopy#copyFinished}); {@code part}: only this rectangle of the frame, or null for the whole.
     */
    private static Consumer<RenderTarget> finished(int fbo, @Nullable int[] part) {
        return main -> {
            // where an upscaler fills only a corner of the depth, the frame's rectangle is another place in it
            boolean samePlace = DEPTH_SCALE[0] == 1.0F && DEPTH_SCALE[1] == 1.0F;
            BlackHoleDepthCopy.copyFinishedUnsaved(main, fbo, samePlace ? part : null);
        };
    }

    private static boolean copyDepth(String what, Consumer<RenderTarget> copy) {
        RenderSystem.assertOnRenderThread();
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        if (main.width != TARGETS.width() || main.height != TARGETS.height() || main.getDepthTextureId() <= 0) {
            return false;
        }
        try {
            int[] scaled = CosmosRenderExtent.scaledOrNull(main.width, main.height);
            DEPTH_SCALE[0] = scaled == null ? 1.0F : scaled[0] / (float) main.width;
            DEPTH_SCALE[1] = scaled == null ? 1.0F : scaled[1] / (float) main.height;
            copy.accept(main);
            return true;
        } catch (RuntimeException | LinkageError e) {
            fail(what, e);
            return false;
        }
    }

    /** AFTER_BLOCK_ENTITIES, before {@link #afterOpaque}: the effects' solid things, with the frame's buffers. */
    public static void solids(FxDraw.Ctx ctx, ClientLevel level, float partial) {
        if (!enabled()) {
            return;
        }
        for (RealFxItem item : ITEMS) {
            if (!failed && item.ready() && item.active()) {
                guarded("the solid things of " + item.item(), () -> item.solids(ctx, level, partial));
            }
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
                if (!failed && item.ready() && item.active()) {
                    BATCH.beginGroup();
                    item.collect(FRAME);
                    BATCH.endGroup();
                }
            }
            if (failed) {
                // an item has reported it while it was collected: no target is made for this frame any more
                return;
            }
            drawnView = v;
            // nothing in view: nothing run (no target, depth copy, frame copy, bloom or composite; no GPU time)
            int[] rect = BATCH.isEmpty() ? null : RealFxRenderer.rect(v, BATCH);
            if (rect == null) {
                return;
            }
            depthUsedNow = true;
            // the GL state is asked for once, for the targets, the copies and the pass together
            RealFxGl.saving(() -> step(v, projection, pack, rect));
        });
    }

    /** The GPU's part of {@link #afterLevel}, inside {@link RealFxGl#saving}; {@code rect}: {@link RealFxRenderer#rect}. */
    private static void step(RealFxView v, Matrix4f projection, boolean pack, int[] rect) {
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        long nanos = System.nanoTime();
        if (TARGETS.size(main.width, main.height, BUDGET.step())) {
            depthA = false;
            depthB = false;
        }
        TARGETS.need(RealFxTargets.Group.DEPTH, nanos);
        if (!depthA) {
            copyDepth("depth copy A", pack ? inStep(TARGETS.depthAFbo) : finished(TARGETS.depthAFbo, null));
        }
        if (!depthB || !pack) {
            // with no pack the end of the frame holds the translucent surfaces (the hand comes after us). Then the pass alone
            // reads this copy, inside its rectangle: overHands takes it anew, inFrontOfHands empties it, and the focus is a pack's
            copyDepth("depth copy B", pack ? inStep(TARGETS.depthBFbo) : finished(TARGETS.depthBFbo, rect));
        }
        if (failed) {
            return;
        }
        RealFxRenderer.Inputs in = new RealFxRenderer.Inputs(main.getColorTextureId(), main.frameBufferId,
                dof(pack, projection.m11(), nanos), BUDGET.lightCap());
        BUDGET.begin(BUDGET.capped(BATCH));
        RealFxRenderer.timing = BUDGET;
        try {
            RealFxRenderer.renderUnsaved(v, BATCH, TARGETS, in, nanos);
        } finally {
            RealFxRenderer.timing = null;
        }
        stepRan = true;
        BUDGET.end();
        if (BUDGET.takeChanged()) {
            LOGGER.info("Canon FX realistic: budget step {} ({} ms)", BUDGET.step(), BUDGET.lastMs());
        }
    }

    /** After the player's hands (under a pack they are in its final image already): the items' light on them. */
    public static void afterHands() {
        if (drawnView == null || !enabled()) {
            return;
        }
        for (RealFxItem item : ITEMS) {
            if (!failed && item.ready() && item.active()) {
                guarded("the hands of " + item.item(), item::hands);
            }
        }
        drawnView = null;
    }

    /**
     * From {@link RealFxItem#hands}: a pass of the item's own over the finished frame, which multiplies it by twice its
     * colour. {@code DepthB} tells the program where the hands are: with no pack they are all that is in it (Minecraft
     * clears the depth before them), under one ({@code Pack}) they are what is nearer than 0.6, as in the composite.
     */
    public static void overHands(String program, Consumer<RealFxProgram> uniforms) {
        RenderSystem.assertOnRenderThread();
        RealFxView v = drawnView;
        if (v == null || !stepRan) {
            return;
        }
        boolean pack = underPack();
        RealFxGl.saving(() -> {
            if (!pack && !handsDepth) {
                handsDepth = copyDepth("the hands' depth", inStep(TARGETS.depthBFbo));
                if (!handsDepth) {
                    return;
                }
            }
            RealFxRenderer.overUnsaved(v, program, p -> uniforms.accept(p.setInt("Pack", pack ? 1 : 0)),
                    Minecraft.getInstance().getMainRenderTarget().frameBufferId, RealFxGl.Blend.LIT);
        });
    }

    /**
     * From {@link RealFxItem#hands}: the whole finished frame, hands and all, drawn anew by a program of the item's own that
     * reads its copy ({@code FrameCopy}).
     */
    public static void overFrame(String program, Consumer<RealFxProgram> uniforms) {
        RenderSystem.assertOnRenderThread();
        RealFxView v = drawnView;
        if (v == null || TARGETS.width() != v.width() || TARGETS.height() != v.height()) {
            return;
        }
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        RealFxRenderer.redraw(v, TARGETS, program, uniforms, main.getColorTextureId(), main.frameBufferId, System.nanoTime());
    }

    /**
     * From {@link RealFxItem#hands}: what is added to this frame is drawn over the finished picture, the hands in it, as the
     * frame's step draws everything else before them. It is as near as the hands are: nothing of the scene hides it, and none of
     * its light falls on the scene. Depth copy B is empty afterwards, so this comes after every {@link #overHands}.
     */
    public static void inFrontOfHands(Consumer<RealFxFrame> add) {
        RenderSystem.assertOnRenderThread();
        RealFxView v = drawnView;
        if (v == null) {
            return;
        }
        BATCH.begin(v);
        add.accept(FRAME);
        if (BATCH.isEmpty() || RealFxRenderer.rect(v, BATCH) == null) {
            return;
        }
        RealFxGl.saving(() -> {
            long nanos = System.nanoTime();
            RealFxGl.plain();
            if (TARGETS.size(v.width(), v.height(), BUDGET.step())) {
                depthA = false;
                depthB = false;
            }
            TARGETS.need(RealFxTargets.Group.DEPTH, nanos);
            TARGETS.emptyDepthB();
            handsDepth = false;
            // the opaque scene's copy stays for who reads it later in the frame: the pass takes the empty one for both
            int scene = TARGETS.depthA;
            TARGETS.depthA = TARGETS.depthB;
            try {
                RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
                RealFxRenderer.renderUnsaved(v, BATCH, TARGETS, new RealFxRenderer.Inputs(main.getColorTextureId(),
                        main.frameBufferId, RealFxRenderer.Dof.OFF, BUDGET.lightCap()), nanos);
            } finally {
                TARGETS.depthA = scene;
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
     * The world was left (logout, another dimension): the effects, and the frame, its batch and camera that still name the
     * old level and its player, so nothing drawn after the change can reach them.
     */
    public static void clear() {
        for (RealFxItem item : ITEMS) {
            item.clear();
        }
        FRAME.release();
        BATCH.clear();
        frameView = null;
        drawnView = null;
        wanted = false;
    }

    /** Logout: the targets, the effects' GL objects and the budget go; the programs and tables stay with the client. */
    public static void close() {
        RenderSystem.assertOnRenderThread();
        clear();
        releaseObjects();
        BUDGET.reset();
        lastFrameNanos = 0L;
        wanted = false;
        depthUsed = false;
        depthUsedNow = false;
    }

    private static void releaseObjects() {
        RealFxGl.saving(() -> {
            TARGETS.releaseAll();
            for (RealFxItem item : ITEMS) {
                item.close();
            }
            BATCH.close();
            RealFxRenderer.close();
            BUDGET.close();
        });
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
