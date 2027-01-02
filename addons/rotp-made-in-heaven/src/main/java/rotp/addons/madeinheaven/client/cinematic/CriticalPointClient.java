package rotp.addons.madeinheaven.client.cinematic;

import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.ClientSkyPresentation;
import rotp.core.api.client.render.ClientSkyPresentationProviders;
import rotp.core.api.client.render.ClientSkyRenderers;
import rotp.core.api.client.render.LivingEntityMaterialTint;
import rotp.core.api.client.render.LivingEntityMaterialTintPolicies;
import rotp.core.api.client.render.LivingEntityMaterialTintQuery;
import rotp.core.api.client.render.ObserverWorldRenderPolicies;
import rotp.core.api.client.render.ObserverWorldRenderPolicyProvider;
import rotp.core.client.cosmos.CosmosCulling;
import rotp.core.client.cosmos.CosmosPackRoute;
import rotp.core.client.cosmos.CosmosPackRouter;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.addons.madeinheaven.MadeInHeavenClientConfig;
import rotp.addons.madeinheaven.network.CriticalPointPayload;
import rotp.addons.madeinheaven.state.UniverseClientState;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.entity.living.LivingBreatheEvent;

/**
 * The merged climb's critical crossing on this client (ADDENDUM-62 B.3), from the server's snapshots
 * (CriticalPointPayload through UniverseClientState) kept by a CriticalPointTracker on this client's own tick clock.
 * While COSMIC and WHITE run, no block, block entity, particle or weather is drawn, every creature still is and the
 * occlusion culls are off; the sky is the cosmos (CriticalCosmosSky), as the sky without shaders and painted where the
 * void shell shows under a shader pack (CinematicShell, shared with the legacy cinematic, which never runs at the same
 * time); the light and the white are a GUI layer (CriticalPointOverlay). Once the server ends the crossing the world is
 * back at once under the white, which waits for the arrival's chunks and then clears. Nothing here changes the world:
 * the server holds the players' air, keeps the time and moves everyone to their spawn.
 */
@OnlyIn(Dist.CLIENT)
public final class CriticalPointClient {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Set<ObserverWorldRenderPolicyProvider.Pass> HIDDEN = Set.copyOf(EnumSet.of(
            ObserverWorldRenderPolicyProvider.Pass.TERRAIN,
            ObserverWorldRenderPolicyProvider.Pass.BLOCK_ENTITIES,
            ObserverWorldRenderPolicyProvider.Pass.WEATHER,
            ObserverWorldRenderPolicyProvider.Pass.PARTICLES));
    /** The galaxy lies this far below the horizon ahead of where each viewer faced as the crossing began for him. */
    static final float NEBULA_DROP_DEGREES = 20.0F;
    /** The creatures in the cosmos take the galaxy's cool light, this much at most. */
    static final float TINT_RED = 0.86F;
    static final float TINT_GREEN = 0.85F;
    static final float TINT_BLUE = 1.0F;
    /** Without shaders the fog is deep space, so that far creatures fade into it rather than into a blue sky. */
    static final float FOG_RED = 0.004F;
    static final float FOG_GREEN = 0.005F;
    static final float FOG_BLUE = 0.012F;
    /** Whatever the hour the crossing comes at, the creatures in the cosmos are lit alike, by the galaxy. */
    static final float CREATURE_LIGHT = 0.8F;
    private static final ClientSkyPresentation STEADY_LIGHT = new ClientSkyPresentation() {
        @Override
        public float skyDarken(float original, float partialTick) {
            return CREATURE_LIGHT;
        }
    };
    private static final int ARRIVAL_CHUNK_RADIUS = 2;
    private static final CriticalPointTracker TRACKER = new CriticalPointTracker();
    private static final Vector3f NEBULA = new Vector3f(0.0F, -0.47F, 0.88F);
    private static final Vector3f NEBULA_UP = new Vector3f(0.0F, 1.0F, 0.0F);
    private static long clock;
    @Nullable private static CriticalPointPayload seen;
    @Nullable private static UUID placedFor;
    private static boolean culling;
    private static boolean shellUsed;
    private static boolean shadowsHeld;
    private static boolean coreSeen;
    private static float coreX = 0.5F;
    private static float coreY = 0.2F;

    /** What the cosmos draws this frame. */
    record View(Vector3f nebula, Vector3f up, float seconds, float reveal, float engulf, float travel, float dustSpeed,
            float approach) {}

    /** What the light over the view draws this frame. */
    record Light(float engulf, float gain, float white, float seconds, boolean coreSeen, float coreX, float coreY) {}

    private CriticalPointClient() {}

    /** At client construction. */
    public static void register() {
        ObserverWorldRenderPolicies.register(MadeInHeavenAddon.id("critical_world"),
                context -> hidesWorld() ? HIDDEN : Set.of());
        ClientSkyRenderers.register(MadeInHeavenAddon.id("critical_sky"), ClientSkyRenderers.HIGHEST_PRIORITY - 2,
                query -> paintsSky() ? CriticalCosmosSky.INSTANCE : null);
        LivingEntityMaterialTintPolicies.register(MadeInHeavenAddon.id("critical_tint"), CriticalPointClient::tint);
        ClientSkyPresentationProviders.register(MadeInHeavenAddon.id("critical_light_level"),
                ClientSkyPresentationProviders.HIGHEST_PRIORITY - 2, query -> hidesWorld() ? STEADY_LIGHT : null);
    }

    /** Whether the world is hidden for the cosmos this tick. */
    public static boolean hidesWorld() {
        return TRACKER.hidesWorld() && !skipped();
    }

    static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        boolean loading = isArrivalScreen(minecraft.screen);
        if (level == null) {
            TRACKER.tick(clock, false, loading);
            return;
        }
        if (!minecraft.isPaused()) {
            clock++;
        }
        CriticalPointPayload current = UniverseClientState.criticalPoint();
        if (current != seen) {
            seen = current;
            TRACKER.receive(current.session(), current.phase().ordinal(), current.elapsedTicks(), current.durationTicks(),
                    clock);
            LOGGER.info("Critical point on this client: {} at tick {} of {} (server phase {}, session {})",
                    TRACKER.stage(), current.elapsedTicks(), current.durationTicks(), current.phase(), current.session());
        }
        boolean wasActive = TRACKER.active();
        TRACKER.tick(clock, !loading && arrivalLoaded(level, minecraft.player), loading);
        if (wasActive && !TRACKER.active()) {
            LOGGER.info("Critical point on this client: the world is back");
        }
        UUID session = TRACKER.session();
        if (session != null && !session.equals(placedFor)) {
            placedFor = session;
            place(minecraft.gameRenderer.getMainCamera());
        }
        boolean hiding = hidesWorld();
        if (hiding != culling) {
            culling = hiding;
            CosmosCulling.sync(hiding);
        }
        if (!TRACKER.active()) {
            placedFor = null;
            releaseShell();
        }
    }

    private static boolean isArrivalScreen(@Nullable Screen screen) {
        return screen instanceof LevelLoadingScreen || screen instanceof ReceivingLevelScreen;
    }

    static boolean coversLoadingScreen(Screen screen) {
        return isArrivalScreen(screen) && TRACKER.coversLoadingScreen();
    }

    static void onRenderLevelStage(RenderLevelStageEvent event) {
        RenderLevelStageEvent.Stage stage = event.getStage();
        if (stage == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            finishFrame(event);
            return;
        }
        if (!hidesWorld()) {
            return;
        }
        if (stage == RenderLevelStageEvent.Stage.AFTER_SKY) {
            CosmosCulling.refreshTerrainVisibility();
            if (!shadowsHeld) {
                // a creature's round shadow is drawn on the blocks under it, which are not there
                Minecraft.getInstance().getEntityRenderDispatcher().setRenderShadow(false);
                shadowsHeld = true;
            }
        }
        else if (stage == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
            if (shaders() && cosmosShown(partial) && !ClientRenderCompatibility.isIrisShadowPass()) {
                shellUsed = true;
                CinematicShell.draw(CriticalCosmosSky.ready());
            }
        }
    }

    private static void finishFrame(RenderLevelStageEvent event) {
        if (shadowsHeld) {
            shadowsHeld = false;
            Minecraft.getInstance().getEntityRenderDispatcher().setRenderShadow(true);
        }
        if (!TRACKER.active()) {
            return;
        }
        Matrix4f view = event.getModelViewMatrix();
        Matrix4f projection = event.getProjectionMatrix();
        locateCore(view, projection);
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        if (shaders() && cosmosShown(partial) && CinematicShell.drawn()) {
            UniverseSkyPass.Mask mask = CinematicShell.mask();
            View sky = view(partial);
            if (mask.texture() != 0 && sky != null) {
                CriticalCosmosSky.draw(view, projection, mask, sky);
            }
        }
    }

    public static void onLogout() {
        TRACKER.disconnect();
        seen = null;
        placedFor = null;
        if (culling) {
            culling = false;
            CosmosCulling.sync(false);
        }
        if (shadowsHeld) {
            shadowsHeld = false;
            Minecraft.getInstance().getEntityRenderDispatcher().setRenderShadow(true);
        }
        releaseShell();
    }

    /** Keep local air prediction frozen until the server finishes the crossing. */
    static void onBreathe(LivingBreatheEvent event) {
        if (!holdsLocalAir(event.getEntity())) {
            return;
        }
        event.setCanBreathe(false);
        event.setConsumeAirAmount(0);
        event.setRefillAirAmount(0);
    }

    static boolean holdsLocalAir(LivingEntity entity) {
        return entity == Minecraft.getInstance().player && TRACKER.hidesWorld();
    }

    /** The fog's colour without shaders while the cosmos shows; null to keep vanilla's. */
    @Nullable
    static float[] fogColor() {
        return hidesWorld() && !shaders() ? new float[] {FOG_RED, FOG_GREEN, FOG_BLUE} : null;
    }

    @Nullable
    static View view(float partial) {
        if (!TRACKER.hidesWorld()) {
            return null;
        }
        float ticks = TRACKER.cosmicTicks(clock, partial);
        return new View(new Vector3f(NEBULA), new Vector3f(NEBULA_UP), ticks / 20.0F, TRACKER.reveal(clock, partial),
                TRACKER.engulf(clock, partial), CriticalPointTimeline.travel(ticks), CriticalPointTimeline.dustSpeed(ticks),
                CriticalPointTimeline.approach(ticks, CriticalPointTimeline.COSMIC_TICKS));
    }

    @Nullable
    static Light light(float partial) {
        if (!TRACKER.active()) {
            return null;
        }
        float white = TRACKER.white(clock, partial);
        float engulf = skipped() ? 0.0F : TRACKER.engulf(clock, partial);
        if (white <= 0.0F && engulf <= 0.0F) {
            return null;
        }
        return new Light(engulf, CriticalPointTimeline.gain(engulf), white, TRACKER.cosmicTicks(clock, partial) / 20.0F,
                coreSeen, coreX, coreY);
    }

    /** Whether the cosmos is drawn: the world is hidden and the white has not yet covered everything. */
    static boolean cosmosShown(float partial) {
        return hidesWorld() && TRACKER.white(clock, partial) < 0.999F;
    }

    /** Under a shader pack, when the void shell could not stand for the cosmos: the GUI fallback's dark sky. */
    static boolean needsFallback() {
        return shaders() && cosmosShown(0.0F) && CinematicShell.faulted();
    }

    private static boolean paintsSky() {
        return cosmosShown(0.0F) && !shaders();
    }

    private static boolean shaders() {
        return CosmosPackRouter.general() != CosmosPackRoute.NO_SHADERS;
    }

    // The player who turned the universe's cinematic off sees the world through the crossing; the white still comes.
    private static boolean skipped() {
        return MadeInHeavenClientConfig.SPEC.isLoaded() && MadeInHeavenClientConfig.SKIP_UNIVERSE_CINEMATIC.get();
    }

    @Nullable
    private static LivingEntityMaterialTint tint(LivingEntityMaterialTintQuery query) {
        if (!hidesWorld()) {
            return null;
        }
        float share = TRACKER.reveal(clock, query.partialTick());
        if (share <= 0.0F) {
            return null;
        }
        float red = 1.0F + (TINT_RED - 1.0F) * share;
        float green = 1.0F + (TINT_GREEN - 1.0F) * share;
        float blue = 1.0F + (TINT_BLUE - 1.0F) * share;
        return argb -> (argb & 0xFF000000) | scaled(argb >> 16, red) << 16 | scaled(argb >> 8, green) << 8
                | scaled(argb, blue);
    }

    private static int scaled(int channel, float factor) {
        return Math.min(255, Math.round((channel & 0xFF) * factor));
    }

    // Where the galaxy lies for this viewer: ahead of where he faces as the crossing begins for him, and below.
    private static void place(Camera camera) {
        double yaw = Math.toRadians(camera.getYRot());
        double drop = Math.toRadians(NEBULA_DROP_DEGREES);
        NEBULA.set((float) (-Math.sin(yaw) * Math.cos(drop)), (float) -Math.sin(drop),
                (float) (Math.cos(yaw) * Math.cos(drop))).normalize();
        NEBULA_UP.set(0.0F, 1.0F, 0.0F);
    }

    // The galaxy's core on the screen, for the light's rays; unseen when it is behind the viewer.
    private static void locateCore(Matrix4f view, Matrix4f projection) {
        Vector4f clip = new Vector4f(NEBULA.x, NEBULA.y, NEBULA.z, 0.0F).mul(view).mul(projection);
        coreSeen = clip.w > 1.0E-4F;
        if (coreSeen) {
            coreX = clip.x / clip.w * 0.5F + 0.5F;
            coreY = clip.y / clip.w * 0.5F + 0.5F;
        }
    }

    private static boolean arrivalLoaded(ClientLevel level, @Nullable LocalPlayer player) {
        if (player == null) {
            return false;
        }
        int cx = player.getBlockX() >> 4;
        int cz = player.getBlockZ() >> 4;
        for (int dx = -ARRIVAL_CHUNK_RADIUS; dx <= ARRIVAL_CHUNK_RADIUS; dx++) {
            for (int dz = -ARRIVAL_CHUNK_RADIUS; dz <= ARRIVAL_CHUNK_RADIUS; dz++) {
                if (!level.getChunkSource().hasChunk(cx + dx, cz + dz)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static void releaseShell() {
        if (!shellUsed) {
            return;
        }
        shellUsed = false;
        try {
            CinematicShell.close();
        }
        catch (RuntimeException | LinkageError failure) {
            LOGGER.warn("The critical point's void shell could not be released.", failure);
        }
    }
}
