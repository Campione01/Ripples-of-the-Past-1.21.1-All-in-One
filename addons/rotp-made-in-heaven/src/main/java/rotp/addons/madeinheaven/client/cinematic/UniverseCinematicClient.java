package rotp.addons.madeinheaven.client.cinematic;

import java.util.EnumSet;
import java.util.Set;

import javax.annotation.Nullable;

import org.joml.Vector3f;
import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.ClientSkyPresentation;
import rotp.core.api.client.render.ClientSkyPresentationProviders;
import rotp.core.api.client.render.ClientSkyRenderers;
import rotp.core.api.client.render.ObserverWorldRenderPolicies;
import rotp.core.api.client.render.ObserverWorldRenderPolicyProvider;
import rotp.core.client.cosmos.CosmosCompositeHooks;
import rotp.core.client.cosmos.CosmosCulling;
import rotp.core.client.cosmos.CosmosEntityIds;
import rotp.core.client.cosmos.CosmosFarTerrain;
import rotp.core.client.cosmos.CosmosNearFootprint;
import rotp.core.client.cosmos.CosmosPackRoute;
import rotp.core.client.cosmos.CosmosPackRouter;
import rotp.core.client.cosmos.CosmosPlateBuilder;
import rotp.core.client.cosmos.CosmosPlatePlan;
import rotp.core.client.util.functions.ClientUtil;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.addons.madeinheaven.MadeInHeavenClientConfig;
import rotp.addons.madeinheaven.state.CinematicKind;
import rotp.addons.madeinheaven.state.UniverseClientState;
import rotp.addons.madeinheaven.state.UniverseTimeline;
import rotp.addons.madeinheaven.state.UniverseView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * The universe's end and birth on this client (DESIGN B, lane L6), following the server's cinematic from its start
 * tick (UniverseClientState): the light; the ground falling into the black hole (InfallPlan plates, BlackHoleSky); the
 * void; the Big Bang (BigBangSky, the white-out over the cut); the world forming around the arrival point
 * (FormationPlan plates, ground then builds); the new dawn. Without shaders the sky programs are the sky; under a
 * shader pack they are painted over its final image where the void shell shows (CinematicShell). The real terrain is
 * hidden only while plates stand for it or the void must show; far terrain goes with it and comes back last. Nothing
 * here changes the world: the server holds it and makes the cut.
 */
@OnlyIn(Dist.CLIENT)
public final class UniverseCinematicClient {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** The plates read the terrain this far, at most the render distance. */
    static final int MOST_RANGE = 192;
    /** A client that joins this late into a stage skips its plates. */
    private static final float LATEST_INFALL_START = CinematicTimeline.LIGHT_END + 40.0F;
    private static final float LATEST_FORMATION_START = CinematicTimeline.BIG_BANG_END + 60.0F;
    /** After the cut the arrival point's chunks come in under the white-out; the formation waits for them this long. */
    private static final float FORMATION_FROM = UniverseTimeline.CUT_TICK + 4.0F;
    private static final float FORMATION_WAIT_UNTIL = UniverseTimeline.CUT_TICK + 18.0F;
    private static final int ARRIVAL_CHUNK_RADIUS = 2;
    private static final Set<ObserverWorldRenderPolicyProvider.Pass> HIDDEN = Set.copyOf(EnumSet.of(
            ObserverWorldRenderPolicyProvider.Pass.TERRAIN,
            ObserverWorldRenderPolicyProvider.Pass.BLOCK_ENTITIES,
            ObserverWorldRenderPolicyProvider.Pass.WEATHER,
            ObserverWorldRenderPolicyProvider.Pass.PARTICLES));

    private static Session session;
    private static long previousFrameStart;

    private UniverseCinematicClient() {}

    /** What the sky and the overlay draw this frame. */
    record Frame(float elapsed, float seconds, CinematicTimeline.Sky sky, Vector3f holeDirection) {}

    /** At client setup. */
    public static void register() {
        ObserverWorldRenderPolicies.register(MadeInHeavenAddon.id("universe_world"),
                context -> hidesTerrain(context.partialTick()) ? HIDDEN : Set.of());
        ClientSkyRenderers.register(MadeInHeavenAddon.id("universe_sky"), ClientSkyRenderers.HIGHEST_PRIORITY - 2,
                query -> paintsSky() ? UniverseSkyRenderer.INSTANCE : null);
        ClientSkyPresentationProviders.register(MadeInHeavenAddon.id("universe_days"),
                ClientSkyPresentationProviders.HIGHEST_PRIORITY - 2, query -> daysPresentation());
        CosmosCompositeHooks.register(MadeInHeavenAddon.id("universe_void_depth"), CinematicShell::beforeComposites);
        CosmosFarTerrain.register(MadeInHeavenAddon.id("universe"), UniverseCinematicClient::farSource);
    }

    /** At client setup, on the main thread. */
    public static void registerCulling() {
        CosmosCulling.registerEntityCullingWhitelist();
    }

    public static void tick() {
        Session current = sync();
        if (current != null) {
            current.tick(current.elapsed(0.0F));
        }
        UniverseLightPostEffect.sync(current != null && CinematicTimeline.lightShows(current.elapsed(0.0F)));
    }

    /** The light's veil this frame, 0 outside a cinematic: what the post effect drains and lights by. */
    static float veil(float partial) {
        Session current = session;
        return current == null ? 0.0F : CinematicTimeline.veil(current.elapsed(partial));
    }

    public static void onRenderFrameStart() {
        long start = System.nanoTime();
        long previous = previousFrameStart;
        previousFrameStart = start;
        CinematicShell.beginFrame();
        Session current = session;
        if (current != null && current.shaders) {
            current.frameStartedAt = start;
            current.bake(previous != 0L ? start - previous : 0L);
        }
    }

    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        Session current = session;
        if (current == null) {
            return;
        }
        RenderLevelStageEvent.Stage stage = event.getStage();
        if (stage == RenderLevelStageEvent.Stage.AFTER_SKY) {
            CosmosCulling.refreshTerrainVisibility();
            return;
        }
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float elapsed = current.elapsed(partial);
        if (stage == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            if (current.shaders && ClientRenderCompatibility.isIrisShadowPass()) {
                return;
            }
            if (current.shaders && CinematicTimeline.sky(elapsed) != CinematicTimeline.Sky.REAL) {
                CinematicShell.draw(CinematicTimeline.sky(elapsed) == CinematicTimeline.Sky.BLACK_HOLE
                        ? BlackHoleSky.ready() : BigBangSky.ready());
            }
            current.renderPlates(event, elapsed);
        }
        else if (stage == RenderLevelStageEvent.Stage.AFTER_LEVEL && current.shaders && CinematicShell.drawn()) {
            CinematicTimeline.Sky sky = CinematicTimeline.sky(elapsed);
            Vector3f hole = current.holeDirection();
            UniverseSkyPass.Mask mask = CinematicShell.mask();
            if (mask.texture() == 0) {
                return;
            }
            if (sky == CinematicTimeline.Sky.BLACK_HOLE) {
                BlackHoleSky.draw(event.getModelViewMatrix(), event.getProjectionMatrix(), mask, hole,
                        CinematicTimeline.hole(elapsed), elapsed / 20.0F);
            }
            else if (sky == CinematicTimeline.Sky.BIG_BANG) {
                BigBangSky.draw(event.getModelViewMatrix(), event.getProjectionMatrix(), mask, hole,
                        CinematicTimeline.bigBang(elapsed), elapsed / 20.0F);
            }
        }
    }

    public static void onLogout() {
        end();
        BuildWaveFilter.forget();
    }

    /** The light's veil and the Big Bang's white-out over everything, 0 to 1 each; null outside a cinematic. */
    @Nullable
    static float[] overlay(float partial) {
        Session current = session;
        if (current == null) {
            return null;
        }
        float elapsed = current.elapsed(partial);
        return new float[] {CinematicTimeline.veil(elapsed), CinematicTimeline.whiteOut(elapsed)};
    }

    /** Under a shader pack, when the shell could not stand for the void: the GUI fallback's dark sky. */
    static boolean needsFallback() {
        Session current = session;
        if (current == null || !current.shaders) {
            return false;
        }
        float elapsed = current.elapsed(0.0F);
        return CinematicTimeline.sky(elapsed) != CinematicTimeline.Sky.REAL && CinematicShell.faulted()
                && !CinematicTimeline.terrainShown(elapsed, current.infallReady(), false, 0.0F);
    }

    @Nullable
    static Frame frame(float partial) {
        Session current = session;
        if (current == null) {
            return null;
        }
        float elapsed = current.elapsed(partial);
        return new Frame(elapsed, elapsed / 20.0F, CinematicTimeline.sky(elapsed), current.holeDirection());
    }

    static boolean hidesTerrain(float partial) {
        Session current = session;
        return current != null && !current.terrainShown(current.elapsed(partial));
    }

    private static boolean paintsSky() {
        Session current = session;
        return current != null && !current.shaders
                && CinematicTimeline.sky(current.elapsed(0.0F)) != CinematicTimeline.Sky.REAL;
    }

    @Nullable
    private static ClientSkyPresentation daysPresentation() {
        Session current = session;
        if (current == null || CinematicTimeline.daysAhead(current.elapsed(0.0F)) <= 0.0F) {
            return null;
        }
        return new ClientSkyPresentation() {
            @Override
            public float timeOfDay(float original, float partialTick) {
                float behind = CinematicTimeline.daysAhead(current.elapsed(partialTick));
                float shown = original - (behind - (float) Math.floor(behind));
                return shown - (float) Math.floor(shown);
            }
        };
    }

    @Nullable
    private static CosmosFarTerrain.Source farSource() {
        Session current = session;
        return current != null && current.farActive() ? current : null;
    }

    @Nullable
    private static Session sync() {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        LocalPlayer player = minecraft.player;
        UniverseView universe = UniverseClientState.get();
        if (level == null || player == null || universe.cinematicKind() == CinematicKind.NONE || skipped()) {
            end();
            return null;
        }
        long start = universe.cinematicStart();
        float elapsed = level.getGameTime() - start;
        if (elapsed < 0.0F || elapsed >= CinematicTimeline.END) {
            end();
            return null;
        }
        boolean shaders = CosmosPackRouter.general() != CosmosPackRoute.NO_SHADERS;
        if (session == null || session.level != level || session.start != start || session.shaders != shaders) {
            end();
            session = new Session(minecraft, level, player, start, elapsed);
        }
        return session;
    }

    private static boolean skipped() {
        return MadeInHeavenClientConfig.SPEC.isLoaded() && MadeInHeavenClientConfig.SKIP_UNIVERSE_CINEMATIC.get();
    }

    private static boolean platesWanted() {
        return !MadeInHeavenClientConfig.SPEC.isLoaded() || MadeInHeavenClientConfig.UNIVERSE_CINEMATIC_PLATES.get();
    }

    private static void end() {
        Session ended = session;
        if (ended == null) {
            return;
        }
        session = null;
        try {
            ended.close();
        }
        finally {
            try {
                CinematicShell.close();
            }
            catch (RuntimeException | LinkageError failure) {
                LOGGER.warn("The universe's void shell could not be released.", failure);
            }
            CosmosCulling.sync(false);
        }
    }

    private static final class Session implements CosmosFarTerrain.Source {
        private final ClientLevel level;
        private final LocalPlayer player;
        private final long start;
        private final boolean shaders;
        private final boolean plates;
        private final long seed;
        private final int range;
        private final long createdAt = System.nanoTime();
        private final InfallPlan infallPlan;
        private final int infallY;
        private final Vec3 hole;
        private CinematicPlates infall;
        private FormationPlan terrainPlan;
        private FormationPlan buildsPlan;
        private CinematicPlates terrain;
        private CinematicPlates builds;
        private int formationY;
        private boolean formationTried;
        private long frameStartedAt;

        private Session(Minecraft minecraft, ClientLevel level, LocalPlayer player, long start, float elapsed) {
            this.level = level;
            this.player = player;
            this.start = start;
            CosmosPackRoute route = CosmosPackRouter.general();
            this.shaders = route != CosmosPackRoute.NO_SHADERS;
            this.plates = platesWanted();
            int x = player.getBlockX();
            int z = player.getBlockZ();
            this.infallY = player.getBlockY();
            this.range = Math.max(32, Math.min(MOST_RANGE, minecraft.options.getEffectiveRenderDistance() * 16));
            this.seed = start * 0x2545F4914F6CDD1DL ^ ((long) x & 0xFFFFFFL) << 24 ^ (long) z & 0xFFFFFFL;
            this.infallPlan = InfallPlan.facing(x, z, range, seed, player.getYRot());
            this.hole = new Vec3(x + 0.5D + infallPlan.holeX(), infallY + infallPlan.holeY(), z + 0.5D + infallPlan.holeZ());
            if (plates && elapsed < LATEST_INFALL_START) {
                infall = start(infallPlan, infallY, null, "the end");
            }
            LOGGER.info("Universe cinematic on this client: route {}, plates {}, range {}, from tick {} of the cinematic",
                    route, plates, range, (int) elapsed);
        }

        private CinematicPlates start(CosmosPlatePlan plan, int originY, BuildWaveClassifier.Wave wave, String name) {
            try {
                return new CinematicPlates(level, plan, originY, range, seed,
                        wave == null ? CosmosPlateBuilder.Filter.ALL : BuildWaveFilter.filter(wave), shaders, name);
            }
            catch (RuntimeException | LinkageError failure) {
                LOGGER.warn("Universe cinematic plates ({}) could not start; the cinematic goes on without them.", name,
                        failure);
                return null;
            }
        }

        float elapsed(float partial) {
            return level.getGameTime() - start + partial;
        }

        Vector3f holeDirection() {
            Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            Vec3 toward = hole.subtract(camera);
            double length = toward.length();
            return length < 1.0E-6D ? new Vector3f(0.0F, 0.4F, 0.9F).normalize()
                    : new Vector3f((float) (toward.x / length), (float) (toward.y / length), (float) (toward.z / length));
        }

        boolean infallReady() {
            return infall != null && infall.ready();
        }

        private boolean formationReady() {
            return terrain != null && terrain.ready();
        }

        private float settledTick() {
            return builds != null && builds.ready() ? buildsPlan.settledTick() : terrainPlan != null ? terrainPlan.settledTick() : 0.0F;
        }

        boolean terrainShown(float elapsed) {
            return CinematicTimeline.terrainShown(elapsed, infallReady(), formationReady(), settledTick());
        }

        void tick(float elapsed) {
            if (!shaders) {
                poll();
            }
            if (infall != null && elapsed >= CinematicTimeline.COMPRESSION_END + 5.0F) {
                infall.close();
                infall = null;
            }
            if (plates && !formationTried && elapsed >= FORMATION_FROM) {
                if (elapsed >= LATEST_FORMATION_START) {
                    formationTried = true;
                }
                else if (elapsed >= FORMATION_WAIT_UNTIL || arrivalLoaded()) {
                    formationTried = true;
                    startFormation();
                }
            }
            CosmosCulling.sync(shaders && !terrainShown(elapsed));
        }

        private boolean arrivalLoaded() {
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

        private void startFormation() {
            int x = player.getBlockX();
            int z = player.getBlockZ();
            formationY = player.getBlockY();
            terrainPlan = new FormationPlan(x, z, range, seed ^ 0x5DEECE66DL, FormationPlan.Wave.TERRAIN);
            buildsPlan = terrainPlan.as(FormationPlan.Wave.BUILDS);
            terrain = start(terrainPlan, formationY, BuildWaveClassifier.Wave.TERRAIN, "the ground");
            builds = start(buildsPlan, formationY, BuildWaveClassifier.Wave.BUILDS, "the builds");
        }

        private void poll() {
            if (infall != null) {
                infall.poll();
            }
            if (terrain != null) {
                terrain.poll();
            }
            if (builds != null) {
                builds.poll();
            }
        }

        void bake(long frameNanos) {
            if (infall != null) {
                infall.bake(frameNanos);
            }
            if (terrain != null) {
                terrain.bake(frameNanos);
            }
            if (builds != null) {
                builds.bake(frameNanos);
            }
        }

        void renderPlates(RenderLevelStageEvent event, float elapsed) {
            Vec3 userAt = player.getPosition(ClientUtil.partialTick(player)).add(0.0D, 1.1D, 0.0D);
            if (infall != null && infallReady() && elapsed >= CinematicTimeline.LIGHT_END
                    && elapsed < CinematicTimeline.COMPRESSION_END) {
                infall.render(event, userAt, CinematicTimeline.infallTick(elapsed));
            }
            if (elapsed >= CinematicTimeline.BIG_BANG_END && !terrainShown(elapsed)) {
                float tick = CinematicTimeline.formationTick(elapsed);
                if (terrain != null) {
                    terrain.render(event, userAt, tick);
                }
                if (builds != null) {
                    builds.render(event, userAt, tick);
                }
            }
        }

        private boolean farActive() {
            float elapsed = elapsed(0.0F);
            return elapsed >= CinematicTimeline.LIGHT_END && !CinematicTimeline.farTerrainShown(elapsed);
        }

        private boolean forming() {
            return elapsed(0.0F) >= CinematicTimeline.BIG_BANG_END;
        }

        @Nullable
        private CinematicPlates near() {
            return forming() ? terrain : infall;
        }

        @Override
        public long startedAt() {
            return start;
        }

        @Override
        public long createdAt() {
            return createdAt;
        }

        @Override
        public boolean iris() {
            return shaders;
        }

        @Override
        public boolean failed() {
            CinematicPlates near = near();
            return near == null || near.failed();
        }

        @Override
        public boolean ready() {
            CinematicPlates near = near();
            return near != null && near.ready();
        }

        @Override
        public boolean paused() {
            return false;
        }

        @Override
        public boolean running() {
            return farActive();
        }

        @Override
        public int ticks() {
            float elapsed = elapsed(0.0F);
            return (int) (forming() ? CinematicTimeline.formationTick(elapsed) : CinematicTimeline.infallTick(elapsed));
        }

        @Override
        public long seed() {
            return seed;
        }

        @Override
        public int originX() {
            return forming() && terrainPlan != null ? terrainPlan.originX() : infallPlan.originX();
        }

        @Override
        public int originY() {
            return forming() && terrainPlan != null ? formationY : infallY;
        }

        @Override
        public int originZ() {
            return forming() && terrainPlan != null ? terrainPlan.originZ() : infallPlan.originZ();
        }

        @Override
        public int nearRange() {
            return range;
        }

        @Override
        public CosmosNearFootprint footprint() {
            CinematicPlates near = near();
            return near == null ? null : near.footprint();
        }

        @Override
        public CosmosPlatePlan farPlan(int farRange) {
            return forming() && terrainPlan != null
                    ? new FormationPlan(terrainPlan.originX(), terrainPlan.originZ(), farRange, seed ^ 0x5DEECE66DL,
                            FormationPlan.Wave.TERRAIN)
                    : infallPlan.farther(farRange);
        }

        @Override
        public int shellEntityId() {
            return CosmosEntityIds.NO_ENTITY_ID;
        }

        @Override
        public long frameStartedAt() {
            return frameStartedAt;
        }

        @Override
        public boolean bakedThisFrame() {
            CinematicPlates near = near();
            return near != null && near.bakedThisFrame();
        }

        void close() {
            if (infall != null) {
                infall.close();
            }
            if (terrain != null) {
                terrain.close();
            }
            if (builds != null) {
                builds.close();
            }
            infall = null;
            terrain = null;
            builds = null;
        }
    }
}
