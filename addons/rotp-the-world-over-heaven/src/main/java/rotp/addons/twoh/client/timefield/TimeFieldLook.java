package rotp.addons.twoh.client.timefield;

import java.lang.ref.WeakReference;
import java.util.Arrays;
import java.util.List;

import javax.annotation.Nullable;

import org.joml.Matrix4f;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.core.api.client.render.AddonPostEffect;
import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.time.TimeFields;
import rotp.core.client.postfx.PostFxProgram;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.EffectInstance;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

/**
 * The time fields drawn in the world (owner 2026-12-12): TWOH's time flow, the realm's and every stop with a boundary,
 * from the core's field geometry (TimeFields.visuals). One post pass after the level (shaders/post/time_field.json)
 * rebuilds each pixel's place from the scene's depth and draws the start ring, the boundary line, the faint tint and
 * the colour drawing back when a field ends; nothing is added to the scene. A field of chunks the client was sent only
 * around itself is written into a chunk grid around the camera, so its line is drawn only between chunks this client
 * holds. Under an Iris shader pack the chain rests, as it would find no depth after the pack's composites, and
 * TimeFieldPackPass draws the same program with the same numbers over the pack's picture. Keeps no level, player or
 * entity: the fields are the core's immutable records, the level is told apart by its identity hash, and everything is
 * dropped at level unload, logout and resource reload.
 */
public final class TimeFieldLook {
    private static final ResourceLocation CHAIN = TheWorldOverHeavenAddon.id("shaders/post/time_field.json");
    private static final ResourceLocation ENTER = TheWorldOverHeavenAddon.id("twoh.time_field_enter");
    private static final int MAX = FieldLookMath.MAX_FIELDS;
    private static final String[] FIELD_UNIFORMS = {"Field0", "Field1", "Field2", "Field3", "Field4", "Field5", "Field6",
            "Field7"};
    /** The chunk grid's texel: coverage bits in red, green where this client holds the chunk. */
    private static final int HELD = 0xFF00FF00;
    private static final int UNHELD = 0xFF000000;
    /** Chunks arrive and leave while he stands still: the grid is rebuilt this often besides on a change. */
    private static final int GRID_REFRESH_TICKS = 10;
    private static final RandomSource RANDOM = RandomSource.create();

    @Nullable
    private static AddonPostEffect effect;
    /** The fields drawn, by slot; a slot's index is its bit in the chunk grid. */
    private static final TimeFields.Visual[] SHOWN = new TimeFields.Visual[MAX];
    /** The client tick the slot was taken. */
    private static final long[] FIRST = new long[MAX];
    /** The field's age in ticks when first seen; RING_TICKS when it was found already running (no ring). */
    private static final int[] AGE = new int[MAX];
    /** The client tick its colour began to draw back, or -1. */
    private static final long[] ENDED = new long[MAX];
    private static final boolean[] INSIDE = new boolean[MAX];
    private static final boolean[] LISTED = new boolean[MAX];
    /** A chunk set's bounds in chunks: min x, min z, max x, max z. */
    private static final int[] BOX = new int[MAX * 4];
    private static final float[][] DATA = new float[MAX][16];
    private static final Matrix4f INVERSE = new Matrix4f();
    private static final Matrix4f ROW = new Matrix4f();
    /** There are fields and a shader pack draws the world: TimeFieldPackPass has them, not the chain. */
    private static boolean packed;
    private static List<TimeFields.Visual> listed = List.of();
    private static int levelId;
    private static long ticks;
    private static int drawn;
    private static int cameraChunkX;
    private static int cameraChunkZ;
    private static float cameraX;
    private static float cameraY;
    private static float cameraZ;
    private static float pixel;
    private static float fadeFrom;
    private static float fadeTo;
    @Nullable
    private static NativeImage grid;
    private static int gridX;
    private static int gridZ;
    private static boolean gridDirty = true;
    private static boolean gridUsed;
    private static long gridVersion;
    private static long uploadedVersion = -1;
    /** The chain the grid was last uploaded into: the core may release and reload it, and GL reuses texture ids. */
    @Nullable
    private static WeakReference<PostChain> uploadedChain;

    static {
        Arrays.fill(ENDED, -1);
    }

    private TimeFieldLook() {}

    // ---------------------------------------------------------------------------------------------- ticks
    static void tick(Minecraft mc) {
        ClientLevel level = mc.level;
        if (level == null) {
            if (levelId != 0) {
                reset();
            }
            return;
        }
        int id = System.identityHashCode(level);
        if (id != levelId) {
            reset();
            levelId = id;
        }
        if (mc.isPaused()) {
            return;
        }
        ticks++;
        List<TimeFields.Visual> now = TimeFields.visuals(level);
        if (now != listed) {
            listed = now;
            sweep(now, level.getGameTime());
        }
        boolean any = false;
        boolean chunks = false;
        for (int i = 0; i < MAX; i++) {
            if (SHOWN[i] == null) {
                continue;
            }
            if (ENDED[i] >= 0 && ticks - ENDED[i] >= FieldLookMath.RETREAT_TICKS) {
                SHOWN[i] = null;
                INSIDE[i] = false;
                ENDED[i] = -1;
                gridDirty = true;
                continue;
            }
            any = true;
            chunks |= SHOWN[i].geometry().shape() == TimeFields.Shape.CHUNKS;
        }
        Entity camera = mc.getCameraEntity();
        if (camera != null) {
            enter(mc, camera);
            if (chunks) {
                cells(level, camera);
            }
        }
        gridUsed = chunks;
        boolean pack = any && ClientRenderCompatibility.snapshot().irisShaderPackInUse();
        packed = pack;
        if (effect != null) {
            effect.setActive(any && !pack);
        }
    }

    private static void sweep(List<TimeFields.Visual> list, long gameTime) {
        Arrays.fill(LISTED, false);
        for (int n = 0; n < list.size(); n++) {
            TimeFields.Visual v = list.get(n);
            TimeFields.Shape shape = v.geometry().shape();
            if (!FieldLookMath.drawn(v.source().getNamespace(), v.stop(), shape == TimeFields.Shape.DIMENSION)) {
                continue;
            }
            int i = slotOf(v);
            if (i < 0) {
                i = v.fading() ? -1 : freeSlot();
                if (i < 0) {
                    continue;
                }
                long age = gameTime - v.startTick();
                AGE[i] = FieldLookMath.rings(age) ? (int) age : FieldLookMath.RING_TICKS;
                FIRST[i] = ticks;
                INSIDE[i] = false;
                ENDED[i] = -1;
                SHOWN[i] = v;
                if (shape == TimeFields.Shape.CHUNKS) {
                    box(i);
                }
            }
            else {
                boolean moved = !v.geometry().equals(SHOWN[i].geometry());
                SHOWN[i] = v;
                ENDED[i] = !v.fading() ? -1 : ENDED[i] >= 0 ? ENDED[i] : ticks;
                if (moved && shape == TimeFields.Shape.CHUNKS) {
                    box(i);
                }
            }
            LISTED[i] = true;
        }
        for (int i = 0; i < MAX; i++) {
            if (SHOWN[i] != null && !LISTED[i] && ENDED[i] < 0) {
                ENDED[i] = ticks;
            }
        }
    }

    /** The slot of the same field: a flow or still field by its id, a stop by its movement segment. */
    private static int slotOf(TimeFields.Visual v) {
        for (int i = 0; i < MAX; i++) {
            TimeFields.Visual old = SHOWN[i];
            if (old != null && old.stop() == v.stop()
                    && (v.stop() ? old.segmentId() == v.segmentId() : v.fieldId().equals(old.fieldId()))) {
                return i;
            }
        }
        return -1;
    }

    private static int freeSlot() {
        for (int i = 0; i < MAX; i++) {
            if (SHOWN[i] == null) {
                return i;
            }
        }
        return -1;
    }

    private static void box(int i) {
        int minX = Integer.MAX_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (long chunk : SHOWN[i].geometry().chunks()) {
            int x = ChunkPos.getX(chunk);
            int z = ChunkPos.getZ(chunk);
            minX = Math.min(minX, x);
            minZ = Math.min(minZ, z);
            maxX = Math.max(maxX, x);
            maxZ = Math.max(maxZ, z);
        }
        BOX[i * 4] = minX;
        BOX[i * 4 + 1] = minZ;
        BOX[i * 4 + 2] = maxX;
        BOX[i * 4 + 3] = maxZ;
        gridDirty = true;
    }

    /** The low pendulum thud when he walks into a field that was already there. */
    private static void enter(Minecraft mc, Entity camera) {
        double x = camera.getX();
        double z = camera.getZ();
        int chunkX = SectionPos.blockToSectionCoord(x);
        int chunkZ = SectionPos.blockToSectionCoord(z);
        boolean entered = false;
        for (int i = 0; i < MAX; i++) {
            TimeFields.Visual v = SHOWN[i];
            if (v == null) {
                continue;
            }
            boolean in = ENDED[i] < 0 && inside(v.geometry(), x, z, chunkX, chunkZ);
            entered |= FieldLookMath.entered(INSIDE[i], in, FIRST[i] == ticks);
            INSIDE[i] = in;
        }
        if (entered) {
            SoundManager sounds = mc.getSoundManager();
            if (sounds.getSoundEvent(ENTER) != null) {
                sounds.play(new SimpleSoundInstance(ENTER, SoundSource.PLAYERS, 0.9F, 1.0F, RANDOM, false, 0,
                        SoundInstance.Attenuation.NONE, 0.0, 0.0, 0.0, true));
            }
        }
    }

    private static boolean inside(TimeFields.Geometry g, double x, double z, int chunkX, int chunkZ) {
        return switch (g.shape()) {
            case DIMENSION -> true;
            case SQUARE -> FieldLookMath.inSquare(x, z, g.centerX(), g.centerZ(), g.radius());
            case REALM_CIRCLE -> FieldLookMath.inCircle(x, z, g.centerX(), g.centerZ(), g.radius());
            case CHUNKS -> g.covers(chunkX, chunkZ);
        };
    }

    /** The chunk grid around the camera's chunk: which chunks this client holds and which fields cover them. */
    private static void cells(ClientLevel level, Entity camera) {
        int chunkX = SectionPos.blockToSectionCoord(camera.getX());
        int chunkZ = SectionPos.blockToSectionCoord(camera.getZ());
        if (!gridDirty && chunkX == gridX && chunkZ == gridZ && ticks % GRID_REFRESH_TICKS != 0) {
            return;
        }
        if (grid == null) {
            grid = new NativeImage(FieldLookMath.GRID, FieldLookMath.GRID, true);
        }
        ClientChunkCache held = level.getChunkSource();
        int half = FieldLookMath.GRID_HALF;
        for (int y = 0; y < FieldLookMath.GRID; y++) {
            for (int x = 0; x < FieldLookMath.GRID; x++) {
                grid.setPixelRGBA(x, y, held.hasChunk(chunkX - half + x, chunkZ - half + y) ? HELD : UNHELD);
            }
        }
        for (int i = 0; i < MAX; i++) {
            TimeFields.Visual v = SHOWN[i];
            if (v == null || v.geometry().shape() != TimeFields.Shape.CHUNKS) {
                continue;
            }
            for (long chunk : v.geometry().chunks()) {
                int x = FieldLookMath.cell(ChunkPos.getX(chunk), chunkX);
                int y = FieldLookMath.cell(ChunkPos.getZ(chunk), chunkZ);
                if (x >= 0 && y >= 0) {
                    grid.setPixelRGBA(x, y, grid.getPixelRGBA(x, y) | 1 << i);
                }
            }
        }
        gridX = chunkX;
        gridZ = chunkZ;
        gridDirty = false;
        gridVersion++;
    }

    // ---------------------------------------------------------------------------------------------- frames
    /** Before the core runs the add-on post chains at the same stage: the camera and each field for this frame. */
    static void frame(RenderLevelStageEvent event) {
        drawn = 0;
        if (!packed && (effect == null || !effect.isActive())) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Matrix4f projection = event.getProjectionMatrix();
        INVERSE.set(projection).mul(event.getModelViewMatrix()).invert();
        pixel = 2F / (Math.max(1E-4F, Math.abs(projection.m11())) * Math.max(1, mc.getMainRenderTarget().height));
        rows(mc, event.getCamera().getPosition(), event.getPartialTick().getGameTimeDeltaPartialTick(true));
    }

    /**
     * The start of a frame under a shader pack: whether a field can show from where the camera stood a frame ago. Only
     * then does the pass ask for the scene's depth and get ready.
     */
    static boolean inSight(Minecraft mc, float partial) {
        if (packed) {
            rows(mc, mc.gameRenderer.getMainCamera().getPosition(), partial);
        }
        return packed && drawn > 0;
    }

    /** The camera, the view's reach and a row for each field; under a shader pack only for those that can show. */
    private static void rows(Minecraft mc, Vec3 camera, float partial) {
        cameraChunkX = SectionPos.blockToSectionCoord(camera.x);
        cameraChunkZ = SectionPos.blockToSectionCoord(camera.z);
        cameraX = (float) (camera.x - cameraChunkX * 16.0);
        cameraY = (float) camera.y;
        cameraZ = (float) (camera.z - cameraChunkZ * 16.0);
        float reach = mc.options.getEffectiveRenderDistance() * 16F;
        fadeFrom = reach * 0.8F;
        fadeTo = reach;
        drawn = 0;
        for (int i = 0; i < MAX; i++) {
            if (SHOWN[i] != null) {
                fill(DATA[drawn], i, partial, reach);
                if (!packed || FieldLookMath.shows(DATA[drawn], cameraX, cameraZ, reach)) {
                    drawn++;
                }
            }
        }
    }

    /**
     * One field for the shader, by columns: shape, half its width (the realm's radius; the camera's reach when it has
     * no boundary), its grid bit, whether it has a line; its edges from the camera's chunk corner (min x, min z, max x,
     * max z; a circle's centre and radius); the tint and its strength; the ring, the retreat's inset in blocks, the
     * strength left and the ring's width.
     */
    private static void fill(float[] d, int i, float partial, float reach) {
        TimeFields.Visual v = SHOWN[i];
        TimeFields.Geometry g = v.geometry();
        float half;
        switch (g.shape()) {
            case SQUARE -> {
                d[0] = FieldLookMath.SQUARE;
                half = FieldLookMath.squareHalf(g.radius());
                d[4] = FieldLookMath.local(FieldLookMath.squareFirst(g.centerX(), g.radius()), cameraChunkX);
                d[5] = FieldLookMath.local(FieldLookMath.squareFirst(g.centerZ(), g.radius()), cameraChunkZ);
                d[6] = FieldLookMath.local(FieldLookMath.squareEnd(g.centerX(), g.radius()), cameraChunkX);
                d[7] = FieldLookMath.local(FieldLookMath.squareEnd(g.centerZ(), g.radius()), cameraChunkZ);
            }
            case REALM_CIRCLE -> {
                d[0] = FieldLookMath.CIRCLE;
                half = (float) Math.min(FieldLookMath.FAR, g.radius());
                d[4] = FieldLookMath.local(g.centerX(), cameraChunkX);
                d[5] = FieldLookMath.local(g.centerZ(), cameraChunkZ);
                d[6] = half;
                d[7] = 0F;
            }
            case CHUNKS -> {
                d[0] = FieldLookMath.CHUNKS;
                int b = i * 4;
                half = Math.max(BOX[b + 2] - BOX[b] + 1, BOX[b + 3] - BOX[b + 1] + 1) * 8F;
                d[4] = FieldLookMath.local(BOX[b] * 16.0, cameraChunkX);
                d[5] = FieldLookMath.local(BOX[b + 1] * 16.0, cameraChunkZ);
                d[6] = FieldLookMath.local((BOX[b + 2] + 1) * 16.0, cameraChunkX);
                d[7] = FieldLookMath.local((BOX[b + 3] + 1) * 16.0, cameraChunkZ);
            }
            default -> {
                d[0] = FieldLookMath.AROUND;
                half = reach;
                d[4] = cameraX;
                d[5] = cameraZ;
                d[6] = 0F;
                d[7] = 0F;
            }
        }
        d[1] = half;
        d[2] = i;
        d[3] = g.shape() == TimeFields.Shape.DIMENSION ? 0F : 1F;
        boolean tinted = FieldLookMath.tints(v.stop(), v.rate());
        for (int c = 0; c < 3; c++) {
            d[8 + c] = tinted ? FieldLookMath.tint(v.rate(), c) : 1F;
        }
        d[11] = tinted ? FieldLookMath.TINT : 0F;
        d[12] = FieldLookMath.ring(AGE[i] + (ticks - FIRST[i]) + partial);
        float back = ENDED[i] < 0 ? 0F : FieldLookMath.retreat(ticks - ENDED[i] + partial);
        d[13] = half * back;
        d[14] = 1F - back * 0.5F;
        d[15] = FieldLookMath.ringWidth(half);
    }

    /** The core's call right before the chain runs: the scene's depth, the chunk grid and the frame's uniforms. */
    private static void uniforms(PostChain chain, float partialTick, ClientRenderCompatibility.Snapshot compatibility) {
        Minecraft mc = Minecraft.getInstance();
        RenderTarget depth = chain.getTempTarget("depth");
        if (depth != null) {
            // Fabulous clears the main depth when it composites; its translucent target keeps the scene's
            RenderTarget scene = Minecraft.useShaderTransparency() ? mc.levelRenderer.getTranslucentTarget() : null;
            if (scene == null) {
                scene = mc.getMainRenderTarget();
            }
            if (scene.isStencilEnabled() && !depth.isStencilEnabled()) {
                depth.enableStencil();
            }
            depth.copyDepthFrom(scene);
        }
        RenderTarget cells = chain.getTempTarget("chunks");
        boolean chunks = gridUsed && grid != null && cells != null;
        boolean sameChain = uploadedChain != null && uploadedChain.refersTo(chain);
        if (chunks && (uploadedVersion != gridVersion || !sameChain)) {
            GlStateManager._bindTexture(cells.getColorTextureId());
            grid.upload(0, 0, 0, false);
            uploadedVersion = gridVersion;
            if (!sameChain) {
                uploadedChain = new WeakReference<>(chain);
            }
        }
        EffectInstance shader = chain.passes.get(0).getEffect();
        shader.safeGetUniform("InvViewProj").set(INVERSE);
        shader.safeGetUniform("CamInChunk").set(cameraX, cameraY, cameraZ);
        shader.safeGetUniform("Frame").set(pixel, fadeFrom, fadeTo, drawn);
        shader.safeGetUniform("Grid").set(gridX - cameraChunkX, gridZ - cameraChunkZ, chunks ? 1F : 0F, 0F);
        shader.safeGetUniform("ChunkSeed").set((float) (cameraChunkX & 1023), (float) (cameraChunkZ & 1023));
        for (int k = 0; k < drawn; k++) {
            shader.safeGetUniform(FIELD_UNIFORMS[k]).set(DATA[k]);
        }
    }

    /** Whether the pass over a shader pack's picture has a field to draw in this frame. */
    static boolean drawsOverPack() {
        return packed && drawn > 0;
    }

    /** The frame's numbers for that pass, whose program is in use: the ones {@link #uniforms} gives the chain. */
    static void packUniforms(PostFxProgram shader) {
        shader.set("InvViewProj", INVERSE);
        shader.set("CamInChunk", cameraX, cameraY, cameraZ);
        shader.set("Frame", pixel, fadeFrom, fadeTo, drawn);
        shader.set("Grid", gridX - cameraChunkX, gridZ - cameraChunkZ, gridUsed && grid != null ? 1F : 0F, 0F);
        shader.set("ChunkSeed", (float) (cameraChunkX & 1023), (float) (cameraChunkZ & 1023));
        for (int k = 0; k < drawn; k++) {
            shader.set(FIELD_UNIFORMS[k], ROW.set(DATA[k]));
        }
    }

    /** Writes the chunk grid into the bound texture unless that holds it already; the version it holds then. */
    static long uploadGrid(long held) {
        if (!gridUsed || grid == null || held == gridVersion) {
            return held;
        }
        grid.upload(0, 0, 0, false);
        return gridVersion;
    }

    // ---------------------------------------------------------------------------------------------- lifetime
    static void reset() {
        Arrays.fill(SHOWN, null);
        Arrays.fill(INSIDE, false);
        Arrays.fill(ENDED, -1);
        listed = List.of();
        levelId = 0;
        drawn = 0;
        packed = false;
        gridDirty = true;
        gridUsed = false;
        if (effect != null) {
            effect.setActive(false);
        }
    }

    /** Logout and resource reload: the fields, the grid's native image and the targets of the pass. */
    static void release() {
        reset();
        TimeFieldPackPass.release();
        if (grid != null) {
            grid.close();
            grid = null;
        }
        uploadedVersion = -1;
        uploadedChain = null;
    }

    // FML hands each method to the mod bus by its event type (IModBusEvent): every event here is one.
    @EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
    public static final class ModEvents {
        private ModEvents() {}

        @SubscribeEvent
        public static void clientSetup(FMLClientSetupEvent event) {
            event.enqueueWork(() -> effect = AddonPostEffect.register(TheWorldOverHeavenAddon.id("time_field"), CHAIN,
                    RenderLevelStageEvent.Stage.AFTER_LEVEL, TimeFieldLook::uniforms));
        }

        @SubscribeEvent
        public static void reloads(RegisterClientReloadListenersEvent event) {
            event.registerReloadListener((ResourceManagerReloadListener) manager -> release());
            event.registerReloadListener((ResourceManagerReloadListener) TimeFieldPackPass::reload);
        }
    }

    @EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
    public static final class GameEvents {
        private GameEvents() {}

        @SubscribeEvent
        public static void onClientTick(ClientTickEvent.Post event) {
            tick(Minecraft.getInstance());
        }

        @SubscribeEvent
        public static void onFrameStart(RenderFrameEvent.Pre event) {
            Minecraft mc = Minecraft.getInstance();
            TimeFieldPackPass.frameStart(mc, inSight(mc, event.getPartialTick().getGameTimeDeltaPartialTick(true)));
        }

        @SubscribeEvent(priority = EventPriority.HIGH)
        public static void onRenderStage(RenderLevelStageEvent event) {
            if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
                frame(event);
            }
        }

        @SubscribeEvent
        public static void onLevelUnload(LevelEvent.Unload event) {
            if (event.getLevel().isClientSide()) {
                reset();
            }
        }

        @SubscribeEvent
        public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
            release();
        }
    }
}
