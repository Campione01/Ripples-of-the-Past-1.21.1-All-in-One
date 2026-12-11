package rotp.addons.madeinheaven.client.cinematic;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.core.client.cosmos.CosmosNearFootprint;
import rotp.core.client.cosmos.CosmosPlateBuilder;
import rotp.core.client.cosmos.CosmosPlateLevels;
import rotp.core.client.cosmos.CosmosPlateMesh;
import rotp.core.client.cosmos.CosmosPlatePlan;
import rotp.core.client.cosmos.CosmosPlatePresentation;
import rotp.core.client.cosmos.CosmosPlateRenderer;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * One mesh of the cinematic's plates: built from the real client terrain in the background, then baked (all at once
 * with no shaders, in slices at frame starts under a shader pack) and drawn through the core's plate renderer as a
 * function of its plan's clock. A failure leaves it failed: the cinematic goes on without these plates.
 */
@OnlyIn(Dist.CLIENT)
final class CinematicPlates {
    private static final Logger LOGGER = LogUtils.getLogger();

    final CosmosPlatePlan plan;
    private final boolean shaders;
    private final String name;
    private final AtomicBoolean cancelled = new AtomicBoolean();
    private CompletableFuture<CosmosPlateMesh> build;
    private CosmosPlateMesh mesh;
    private CosmosPlateRenderer renderer;
    private boolean failed;
    private boolean bakedThisFrame;

    CinematicPlates(ClientLevel level, CosmosPlatePlan plan, int originY, int range, long seed,
            CosmosPlateBuilder.Filter filter, boolean shaders, String name) {
        this.plan = plan;
        this.shaders = shaders;
        this.name = name;
        CosmosPlateBuilder builder = new CosmosPlateBuilder(level, plan, originY, range, seed, cancelled::get,
                CosmosPlateLevels.NONE, null, false, filter);
        build = CompletableFuture.supplyAsync(builder::build, Util.backgroundExecutor());
    }

    boolean ready() {
        return renderer != null && renderer.ready();
    }

    boolean failed() {
        return failed;
    }

    boolean bakedThisFrame() {
        return bakedThisFrame;
    }

    CosmosNearFootprint footprint() {
        CosmosPlateMesh built = mesh;
        return built == null ? null : built.footprint();
    }

    /** On the client thread: takes the finished mesh. */
    void poll() {
        CompletableFuture<CosmosPlateMesh> pending = build;
        if (pending == null || !pending.isDone()) {
            return;
        }
        build = null;
        try {
            mesh = pending.join();
            if (mesh == null) {
                failed = true;
                return;
            }
            renderer = new CosmosPlateRenderer(plan, mesh, shaders, CosmosPlatePresentation.general());
            LOGGER.info("Universe cinematic plates ({}): {} plates, {}+{}+{} vertices, built in {} ms", name,
                    mesh.plateCount(), mesh.solidVertices(), mesh.cutoutVertices(), mesh.flatVertices(), mesh.buildMillis());
        }
        catch (RuntimeException | LinkageError failure) {
            fail(failure);
        }
    }

    /** At a frame start under a shader pack: one slice of the bake. */
    void bake(long frameNanos) {
        bakedThisFrame = false;
        poll();
        if (!shaders || renderer == null || renderer.ready() || failed) {
            return;
        }
        bakedThisFrame = true;
        try {
            renderer.bakeIrisSliceFor(frameNanos);
        }
        catch (RuntimeException | LinkageError failure) {
            fail(failure);
        }
    }

    void render(RenderLevelStageEvent event, Vec3 userAt, float tick) {
        if (!ready() || failed) {
            return;
        }
        try {
            renderer.render(event.getCamera(), event.getFrustum(), Minecraft.getInstance().renderBuffers().bufferSource(),
                    userAt, tick);
        }
        catch (RuntimeException | LinkageError failure) {
            fail(failure);
        }
    }

    void close() {
        cancelled.set(true);
        build = null;
        mesh = null;
        if (renderer != null) {
            try {
                renderer.close();
            }
            catch (RuntimeException | LinkageError failure) {
                LOGGER.warn("Universe cinematic plates ({}) could not release their buffers.", name, failure);
            }
            renderer = null;
        }
    }

    private void fail(Throwable failure) {
        if (failed) {
            return;
        }
        failed = true;
        LOGGER.warn("Universe cinematic plates ({}) could not be drawn; the cinematic goes on without them.", name, failure);
        close();
    }
}
