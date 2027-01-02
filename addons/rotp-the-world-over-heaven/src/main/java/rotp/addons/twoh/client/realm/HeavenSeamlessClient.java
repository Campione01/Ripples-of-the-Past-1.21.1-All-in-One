package rotp.addons.twoh.client.realm;

import java.util.UUID;
import java.util.function.BooleanSupplier;

import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.slf4j.Logger;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.net.RealmSeamlessPayload;
import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.client.cosmos.CosmosPackRoute;
import rotp.core.client.util.functions.ClientUtil;

/**
 * The seamless realm transfer on the client (ADDENDUM-63, REALM-FX.md 12): the server's Before and Ready reach
 * {@link #before} and {@link #ready} straight from the payload handlers, on the render thread and ahead of the Respawn
 * that follows the Before. The old world's last picture (after the world and any pack's final pass, before the HUD) is
 * copied each frame while a transfer may come: the whole stay in the realm, and a pulled player's lead-in. A matched
 * transfer skips its transition screen, holds the look the picture was taken with, and keeps the picture over the
 * screen until the new level is ours, its near world drawn and lit, and Ready said complete; then Heaven's front reveals
 * the new world from the caster outward, or on the way back draws the realm's picture in to the caster. A transfer
 * given up falls back to the old transition screen, or lets the picture go where it is.
 */
public final class HeavenSeamlessClient {
    private static final Logger LOGGER = LogUtils.getLogger();
    static final HeavenSeamless MACHINE = new HeavenSeamless();
    /** A pulled player takes the picture this long past the lead-in (the reality copy may hold the move back). */
    private static final int ARM_GRACE_TICKS = 400;
    /** The copy is freed after this many frames with no transfer to come. */
    private static final int FREE_AFTER_FRAMES = 600;
    /**
     * Half a second after Ready, the near world counts as drawn once the vanilla test (the eye's section) passes: a
     * renderer that builds only what it sees (Sodium) never builds the sections behind or under the held view.
     */
    private static final float NEAR_GRACE_TICKS = 10.0F;
    private static final float FAR = 1.0E6F;
    /** Test stills only (-Drotp_twoh.seamlessSlow=N): every clock of the transfer runs N times slower; 1 in play. */
    private static final long SLOW = Math.max(1L, Long.getLong("rotp_twoh.seamlessSlow", 1L));

    // this frame's world camera (AFTER_LEVEL), the last copied picture's, and the held picture's
    private static final Matrix4f projection = new Matrix4f();
    private static final Matrix4f view = new Matrix4f();
    private static final Matrix4f takenProjection = new Matrix4f();
    private static final Matrix4f takenView = new Matrix4f();
    private static final Matrix4f heldProjection = new Matrix4f();
    private static final Matrix4f heldView = new Matrix4f();
    private static Vec3 camera = Vec3.ZERO;
    private static float partial;
    private static boolean worldDrawn;
    private static long frame;
    private static long takenFrame = -1;
    private static int idleFrames;
    private static boolean pictureHasHud;

    // the transfer in hand
    private static Vec3 centre = Vec3.ZERO;
    @Nullable private static Vec3 centreWorld;
    private static float edge = HeavenSeamlessTimeline.edge(HeavenRealm.ARENA_RADIUS);
    private static float holdFront;
    private static float revealFrom;
    private static boolean holdLook;
    private static float lookYaw;
    private static float lookPitch;
    private static float lookHead;
    private static float lookBody;
    @Nullable private static ResourceLocation destination;
    /** The transfer whose level change last kept the shader pipelines (logged once each). */
    @Nullable private static UUID keptFor;
    @Nullable private static ChunkPos arrival;
    @Nullable private static BooleanSupplier levelReady;
    @Nullable private static ReceivingLevelScreen.Reason reason;
    @Nullable private static ClientLevel seenLevel;
    private static long beforeAt;
    private static long serverReadyAt;
    private static long worldReadyAt;
    private static String nearTest = "-";

    private HeavenSeamlessClient() {}

    // ---- the server's two messages ----

    /**
     * The server's Before, called straight from the payload handler (never re-queued: a re-queued task would run after
     * the Respawn already waiting behind it).
     */
    public static void before(RealmSeamlessPayload.Before payload) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (mc.level == null || player == null) {
            return;
        }
        long now = clock();
        notice(mc, now);
        boolean fresh = MACHINE.before(payload.transferId(), payload.entering(), payload.dimension().toString(), now);
        if (fresh) {
            if (takenFrame == frame && HeavenSeamlessPicture.held()) {
                heldProjection.set(takenProjection);
                heldView.set(takenView);
                pictureHasHud = false;
            } else if (HeavenSeamlessPicture.take(mc.getMainRenderTarget())) {
                // unannounced: the whole last frame, HUD and all, drawn back over the HUD
                heldProjection.set(projection);
                heldView.set(view);
                pictureHasHud = true;
            } else {
                MACHINE.drop();
                return;
            }
        }
        destination = payload.dimension();
        arrival = payload.center();
        levelReady = null;
        reason = null;
        beforeAt = now;
        serverReadyAt = 0L;
        worldReadyAt = 0L;
        nearTest = "-";
        lookYaw = player.getViewYRot(partial);
        lookPitch = player.getViewXRot(partial);
        lookHead = player.yHeadRot;
        lookBody = player.yBodyRot;
        holdLook = true;
        edge = HeavenSeamlessTimeline.edge(arenaRadius(payload.entering()));
        Vec3 foot = casterFoot(mc, payload.entering());
        centre = clampFlat((foot != null ? foot : player.getPosition(ClientUtil.ownPartialTick(player, partial))).subtract(camera), edge);
        centreWorld = null;
        holdFront = HeavenSeamlessTimeline.holdFront(0.0F, payload.entering(), edge);
    }

    /** The server's Ready, straight from the payload handler; a stale one changes nothing. */
    public static void ready(RealmSeamlessPayload.Ready payload) {
        Minecraft mc = Minecraft.getInstance();
        long now = clock();
        notice(mc, now);
        boolean was = MACHINE.serverReady();
        MACHINE.ready(payload.transferId(), payload.complete(), now);
        if (!was && MACHINE.serverReady()) {
            serverReadyAt = now;
        }
        settle(mc, now);
    }

    /** The server sends the two messages only when both channels were agreed: the whiteouts stay for other servers. */
    public static boolean available() {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        return connection != null && connection.hasChannel(RealmSeamlessPayload.Before.TYPE)
                && connection.hasChannel(RealmSeamlessPayload.Ready.TYPE);
    }

    /** The seamless way works here: the server will announce realm moves and this client can hold and paint the picture. */
    public static boolean active() {
        return available() && !HeavenSeamlessPicture.failed() && !HeavenSeamlessPaint.failed();
    }

    /** The new world is still behind the held picture: the realm's first-frame cues wait for the reveal. */
    public static boolean holdsPicture() {
        return MACHINE.holds();
    }

    /**
     * Iris may keep its shader pipelines through this level change (HeavenIrisKeepMixin): it is the announced realm move,
     * still held, into the announced dimension. Iris otherwise destroys every pipeline on a dimension change and builds
     * the new one from scratch, which with a large pack and DLSS stops the render thread for tens of seconds each way.
     */
    public static boolean keepsShaderPipelines() {
        ClientLevel level = Minecraft.getInstance().level;
        ResourceLocation dim = destination;
        boolean keep = level != null && dim != null && MACHINE.phase() == HeavenSeamless.Phase.HOLD
                && level.dimension().location().equals(dim);
        if (keep && !java.util.Objects.equals(keptFor, MACHINE.id())) {
            keptFor = MACHINE.id();
            LOGGER.info("Heaven seamless: transfer {} keeps the shader pipelines (into {})", shortId(MACHINE.id()), dim);
        }
        return keep;
    }

    // ---- the transition screens (RegisterDimensionTransitionScreenEvent) ----

    /** Into the realm: none for the matched transfer (the picture holds), Heaven's own screen for any other. */
    @Nullable
    static ReceivingLevelScreen incoming(BooleanSupplier ready, ReceivingLevelScreen.Reason why) {
        if (MACHINE.skipsScreen(true)) {
            levelReady = ready;
            reason = why;
            return null;
        }
        return HeavenTransitionScreen.incoming(ready, why);
    }

    @Nullable
    static ReceivingLevelScreen outgoing(BooleanSupplier ready, ReceivingLevelScreen.Reason why) {
        if (MACHINE.skipsScreen(false)) {
            levelReady = ready;
            reason = why;
            return null;
        }
        return HeavenTransitionScreen.outgoing(ready, why);
    }

    // ---- per frame ----

    private static void notice(Minecraft mc, long now) {
        ClientLevel level = mc.level;
        if (level == seenLevel) {
            return;
        }
        ClientLevel was = seenLevel;
        seenLevel = level;
        if (was != null && level != null) {
            MACHINE.levelChanged(level.dimension().location().toString(), now);
        }
    }

    private static void frameStart(Minecraft mc, long now) {
        frame++;
        worldDrawn = false;
        notice(mc, now);
        HeavenSeamless.Phase was = MACHINE.phase();
        boolean ready = was == HeavenSeamless.Phase.HOLD && worldReady(mc, now);
        if (ready && worldReadyAt == 0L) {
            worldReadyAt = now;
        }
        if (was == HeavenSeamless.Phase.HOLD) {
            holdFront = HeavenSeamlessTimeline.holdFront(MACHINE.holdTicks(now), MACHINE.entering(), edge);
        }
        MACHINE.frame(ready, pack(), now);
        if (was == HeavenSeamless.Phase.REVEAL && MACHINE.phase() == HeavenSeamless.Phase.IDLE) {
            LOGGER.info("Heaven seamless: transfer {} reveal done, longest frame {} ms", shortId(MACHINE.id()),
                    MACHINE.longestRevealFrameMillis());
        }
        if (was == HeavenSeamless.Phase.HOLD && MACHINE.phase() == HeavenSeamless.Phase.REVEAL) {
            startReveal(mc, now);
        }
        settle(mc, now);
        keepLook(mc);
        if (MACHINE.phase() == HeavenSeamless.Phase.IDLE && !armed(mc)) {
            if (++idleFrames > FREE_AFTER_FRAMES && HeavenSeamlessPicture.held()) {
                HeavenSeamlessPicture.release();
            }
        } else {
            idleFrames = 0;
        }
    }

    private static void startReveal(Minecraft mc, long now) {
        holdLook = false;
        revealFrom = holdFront;
        centreWorld = camera.add(centre);
        HeavenRealmState.Session session = HeavenRealmState.session();
        if (MACHINE.entering() && session != null) {
            // the arena's centre is the caster's arrival; the height stays the caster's foot as the picture had it
            centreWorld = new Vec3(session.arenaX(), centreWorld.y, session.arenaZ());
        }
        LOGGER.info("Heaven seamless: transfer {} {} revealed after {} ms (Ready {} ms, near world {} ms by {}, picture {})",
                shortId(MACHINE.id()), MACHINE.entering() ? "in" : "back", ms(now - beforeAt), since(serverReadyAt),
                since(worldReadyAt), nearTest, pictureHasHud ? "with HUD" : "world");
        if (MACHINE.roughReveal()) {
            LOGGER.info("Heaven seamless: transfer {} revealed after {} ticks ready without a smooth start"
                    + " (frames over {} ms kept breaking the settle)", shortId(MACHINE.id()),
                    HeavenSeamless.SMOOTH_WAIT_TICKS, HeavenSeamless.SMOOTH_FRAME_NANOS / 1_000_000L);
        }
    }

    /** A transfer given up: the old transition screen while the new level still loads, else the picture lets go. */
    private static void settle(Minecraft mc, long now) {
        HeavenSeamless.Fallback fallback = MACHINE.takeFallback();
        if (fallback == HeavenSeamless.Fallback.NONE) {
            return;
        }
        holdLook = false;
        BooleanSupplier ready = levelReady;
        boolean screen = fallback == HeavenSeamless.Fallback.SCREEN && mc.screen == null && ready != null
                && !ready.getAsBoolean();
        LOGGER.info("Heaven seamless: transfer {} given up after {} ms ({}); {}", shortId(MACHINE.id()),
                ms(now - beforeAt), MACHINE.cause(), screen ? "transition screen" : "picture fades");
        if (screen) {
            ReceivingLevelScreen.Reason why = reason != null ? reason : ReceivingLevelScreen.Reason.OTHER;
            mc.setScreen(MACHINE.entering() ? HeavenTransitionScreen.incoming(ready, why)
                    : HeavenTransitionScreen.outgoing(ready, why));
            MACHINE.screenShown();
        }
    }

    /** The look the picture was taken with, while it holds: no turn, no reset to the respawn's default. */
    private static void keepLook(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (!holdLook || player == null) {
            return;
        }
        if (MACHINE.phase() != HeavenSeamless.Phase.HOLD) {
            holdLook = false;
            return;
        }
        player.setYRot(lookYaw);
        player.yRotO = lookYaw;
        player.setXRot(lookPitch);
        player.xRotO = lookPitch;
        player.yHeadRot = lookHead;
        player.yHeadRotO = lookHead;
        player.yBodyRot = lookBody;
        player.yBodyRotO = lookBody;
    }

    /**
     * The client's own test of the destination: the level is the destination, the player stands in the arrival's 3x3,
     * whose chunks are all here; around the eye (3x3 columns, its section and the one below) light is on and the
     * sections are drawn; and vanilla's own test passes. Half a second after Ready, the eye's section alone will do.
     */
    private static boolean worldReady(Minecraft mc, long now) {
        ClientLevel level = mc.level;
        LocalPlayer player = mc.player;
        ResourceLocation dim = destination;
        ChunkPos at = arrival;
        if (level == null || player == null || player.level() != level || dim == null || at == null
                || !MACHINE.arrived() || !level.dimension().location().equals(dim)) {
            return false;
        }
        ChunkPos standing = player.chunkPosition();
        if (Math.abs(standing.x - at.x) > 1 || Math.abs(standing.z - at.z) > 1) {
            return false;
        }
        ClientChunkCache chunks = level.getChunkSource();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (chunks.getChunk(at.x + dx, at.z + dz, ChunkStatus.FULL, false) == null) {
                    return false;
                }
            }
        }
        BooleanSupplier vanilla = levelReady;
        if (vanilla != null && !vanilla.getAsBoolean()) {
            return false;
        }
        BlockPos eye = BlockPos.containing(player.getEyePosition());
        LevelLightEngine light = level.getLightEngine();
        boolean near = true;
        for (int dx = -1; dx <= 1 && near; dx++) {
            for (int dz = -1; dz <= 1 && near; dz++) {
                for (int dy = -1; dy <= 0; dy++) {
                    BlockPos p = eye.offset(dx * 16, dy * 16, dz * 16);
                    if (level.isOutsideBuildHeight(p)) continue;
                    if (!light.lightOnInSection(SectionPos.of(p)) || !mc.levelRenderer.isSectionCompiled(p)) {
                        near = false;
                        break;
                    }
                }
            }
        }
        if (near) {
            nearTest = "near sections";
            return true;
        }
        boolean late = serverReadyAt != 0L && HeavenSeamless.ticks(now - serverReadyAt) >= NEAR_GRACE_TICKS;
        if (late && (level.isOutsideBuildHeight(eye) || mc.levelRenderer.isSectionCompiled(eye))) {
            nearTest = "eye section";
            return true;
        }
        return false;
    }

    /** A transfer may come: the whole stay in the realm, and a pulled player's lead-in. */
    private static boolean armed(Minecraft mc) {
        ClientLevel level = mc.level;
        LocalPlayer player = mc.player;
        if (level == null || player == null || !active()) {
            return false;
        }
        if (HeavenRealm.isRealm(level)) {
            return true;
        }
        HeavenRealmState.Cast cast = HeavenRealmState.cast();
        return cast != null && HeavenRealmState.pulled(player.getId())
                && HeavenRealmState.castTicks(level, 0.0F) < cast.leadInTicks() + ARM_GRACE_TICKS
                && HeavenRealmState.castFade(level, 0.0F) > 0.0F;
    }

    private static boolean pack() {
        return HeavenRealmRoute.current() != CosmosPackRoute.NO_SHADERS;
    }

    /** The realm's arena radius for this transfer: the cast's pull radius plus three (ADDENDUM-60), or the session's. */
    private static float arenaRadius(boolean entering) {
        HeavenRealmState.Cast cast = HeavenRealmState.cast();
        if (entering && cast != null && cast.pullRadius() > 0.0F) {
            return cast.pullRadius() + 3.0F;
        }
        return HeavenRealmState.arenaRadius(HeavenRealmState.session());
    }

    /** Where Heaven grows from or draws in to: the caster's foot, as this client sees it now. */
    @Nullable
    private static Vec3 casterFoot(Minecraft mc, boolean entering) {
        ClientLevel level = mc.level;
        if (level == null) return null;
        if (entering) {
            HeavenRealmState.Cast cast = HeavenRealmState.cast();
            Entity caster = cast == null ? null : level.getEntity(cast.casterId());
            return caster == null ? null : caster.getPosition(ClientUtil.partialTick(caster));
        }
        return HeavenRealmState.casterFoot(level);
    }

    private static Vec3 clampFlat(Vec3 v, float limit) {
        double flat = Math.sqrt(v.x * v.x + v.z * v.z);
        if (flat <= limit) return v;
        double k = limit / flat;
        return new Vec3(v.x * k, v.y, v.z * k);
    }

    // ---- drawing ----

    private static void paint(Minecraft mc, long now) {
        HeavenSeamless.Phase phase = MACHINE.phase();
        boolean entering = MACHINE.entering();
        float reveal;
        float wash;
        float fade = 1.0F;
        Vec3 c = centre;
        if (phase == HeavenSeamless.Phase.REVEAL) {
            reveal = HeavenSeamlessTimeline.revealFront(MACHINE.revealTicks(now), entering, edge, revealFrom);
            wash = reveal;
            if (centreWorld != null) c = centreWorld.subtract(camera);
        } else {
            reveal = entering ? -FAR : FAR;
            wash = holdFront;
            if (phase == HeavenSeamless.Phase.RELEASE) {
                fade = HeavenSeamlessTimeline.releaseFade(MACHINE.releaseTicks(now));
            }
        }
        Vector3f rel = new Vector3f((float) c.x, (float) c.y, (float) c.z);
        HeavenSeamlessPaint.Pass pass = new HeavenSeamlessPaint.Pass(projection, view, heldProjection, heldView, rel,
                HeavenSeamlessTimeline.groundY(rel.y), edge, reveal, wash, entering, (now - beforeAt) / 1.0E9F, fade);
        HeavenSeamlessTiming.PAINT.begin();
        boolean drawn = HeavenSeamlessPaint.draw(mc.getMainRenderTarget(), pass);
        HeavenSeamlessTiming.PAINT.end();
        if (!drawn) {
            MACHINE.fail(now);
            settle(mc, now);
        }
    }

    private static void take(Minecraft mc) {
        HeavenSeamlessTiming.TAKE.begin();
        boolean taken = HeavenSeamlessPicture.take(mc.getMainRenderTarget());
        HeavenSeamlessTiming.TAKE.end();
        if (taken) {
            takenProjection.set(projection);
            takenView.set(view);
            takenFrame = frame;
        }
    }

    private static void reset() {
        MACHINE.disconnect();
        seenLevel = null;
        holdLook = false;
        takenFrame = -1;
        destination = null;
        arrival = null;
        levelReady = null;
        reason = null;
        centreWorld = null;
        HeavenSeamlessPicture.close();
        HeavenSeamlessPaint.close();
        HeavenSeamlessTiming.closeAll();
    }

    private static String shortId(@Nullable UUID id) {
        return id == null ? "-" : id.toString().substring(0, 8);
    }

    /** The transfer's clock: the monotonic time, slowed only for test stills. */
    static long clock() {
        return SLOW == 1L ? System.nanoTime() : System.nanoTime() / SLOW;
    }

    /** Milliseconds of real time from a span of the transfer's clock. */
    private static long ms(long nanos) {
        return nanos * SLOW / 1_000_000L;
    }

    private static String since(long at) {
        return at == 0L ? "-" : Long.toString(ms(at - beforeAt));
    }

    // FML hands each method to the game bus by its event type: none of these is a mod-bus event.
    @EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
    public static final class GameEvents {
        private GameEvents() {}

        @SubscribeEvent
        public static void frame(RenderFrameEvent.Pre event) {
            frameStart(Minecraft.getInstance(), clock());
            HeavenSeamlessTiming.pollAll();
        }

        @SubscribeEvent
        public static void tick(ClientTickEvent.Pre event) {
            keepLook(Minecraft.getInstance());
        }

        /** This frame's world camera, after the pack's final pass. */
        @SubscribeEvent
        public static void stage(RenderLevelStageEvent event) {
            if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || ClientRenderCompatibility.isIrisShadowPass()) {
                return;
            }
            projection.set(event.getProjectionMatrix());
            view.set(event.getModelViewMatrix());
            camera = event.getCamera().getPosition();
            partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
            worldDrawn = true;
        }

        /** Before any HUD: the held picture over the new world, or else this frame's copy while a transfer may come. */
        @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
        public static void hudBefore(RenderGuiEvent.Pre event) {
            if (!worldDrawn) {
                return;
            }
            Minecraft mc = Minecraft.getInstance();
            if (MACHINE.showsPicture()) {
                if (!pictureHasHud) paint(mc, clock());
            } else if (armed(mc)) {
                take(mc);
            }
        }

        /** After the HUD: a picture that has its own HUD goes over everything but screens. */
        @SubscribeEvent(priority = EventPriority.LOWEST)
        public static void hudAfter(RenderGuiEvent.Post event) {
            if (worldDrawn && MACHINE.showsPicture() && pictureHasHud) {
                event.getGuiGraphics().flush();
                paint(Minecraft.getInstance(), clock());
            }
        }

        @SubscribeEvent
        public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
            reset();
        }
    }
}
