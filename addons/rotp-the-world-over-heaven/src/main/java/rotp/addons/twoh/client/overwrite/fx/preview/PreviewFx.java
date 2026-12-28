package rotp.addons.twoh.client.overwrite.fx.preview;

import java.util.concurrent.CompletableFuture;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.util.Mth;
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
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.area.AreaPreviewPayload;
import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.client.cosmos.CosmosRenderExtent;
import rotp.core.client.postfx.PostFxGl;
import rotp.core.client.postfx.SceneDepth;

/**
 * The preview of a noted place (rotp_twoh:area_preview): while its writer has it chosen and stands in it, the blocks that
 * would come back stand there half in the light, and those that would go have a pale veil that rises and falls slowly.
 * What is shown is built once for each telling, off the frame, and stays until the next is ready.
 *
 * <p>Without a shader pack it is drawn after the blocks and creatures of the level and before its water, glass and
 * particles, which lie over it as over any block. A pack has no place for that: there it is laid over the finished picture,
 * with the core's copy of the scene's depth, so what stands behind water or glass is not shown.</p>
 *
 * <p>A failure is logged once and keeps the preview away until the next resource reload. Render thread.</p>
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class PreviewFx {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long PULSE_MILLIS = 4_000;
    /** The target of the size of the screen is given back so long after its last use. */
    private static final long IDLE_NANOS = 10_000_000_000L;

    private static final AreaPreviewPayload.Parts PARTS = new AreaPreviewPayload.Parts();
    private static @Nullable PreviewPass pass;
    private static boolean failed;
    /** What was told last, for a resource reload; null if nothing is to be shown. */
    private static byte @Nullable [] told;
    /** Every telling and every end makes older work void. */
    private static int building;
    private static @Nullable PreviewBuffers shown;
    /** The next one, until it is filled. */
    private static @Nullable PreviewBuffers coming;
    private static long lastUsedNanos;
    private static int lightmap;
    private static boolean overPack;

    private PreviewFx() {}

    private static void accept(AreaPreviewPayload part) {
        if (!PreviewChoice.isStill(part.choice())) return;
        if (part.parts() == 0) {
            end();
            return;
        }
        var whole = PARTS.accept(part);
        if (whole == null) return;
        told = whole;
        build();
    }

    /** Shows nothing any more, at once. */
    static void end() {
        building++;
        told = null;
        if (shown != null) shown.delete();
        if (coming != null) coming.delete();
        shown = null;
        coming = null;
    }

    // ---------------------------------------------------------------------------------------------- building
    private static void build() {
        if (failed || told == null) return;
        int mine = ++building;
        var bytes = told;
        var client = Minecraft.getInstance();
        CompletableFuture.supplyAsync(() -> PreviewSource.Wants.read(bytes), Util.backgroundExecutor())
                .thenApplyAsync(wants -> mine != building || client.level == null ? null : PreviewSource.take(client.level, wants), client)
                .thenApplyAsync(source -> source == null ? null : new PreviewMesher(source).mesh(), Util.backgroundExecutor())
                .whenCompleteAsync((mesh, failure) -> {
                    if (mine == building) built(mesh, failure);
                }, client);
    }

    private static void built(@Nullable PreviewMesh mesh, @Nullable Throwable failure) {
        if (failure != null) {
            fail("building the blocks", failure);
            return;
        }
        if (coming != null) coming.delete();
        coming = null;
        if (mesh == null || mesh.parts().isEmpty()) {
            // too much, or nothing of it can be seen
            if (shown != null) shown.delete();
            shown = null;
            return;
        }
        try {
            PostFxGl.saving(() -> coming = new PreviewBuffers(mesh));
        } catch (RuntimeException | LinkageError broken) {
            fail("making the buffers", broken);
        }
    }

    private static void fail(String what, Throwable failure) {
        LOGGER.warn("Preview of a noted place: {} failed; it is not shown until the next resource reload.", what, failure);
        failed = true;
        end();
    }

    private static void reload(ResourceManager resources) {
        var again = told;
        end();
        failed = false;
        lightmap = 0;
        try {
            PostFxGl.saving(() -> {
                if (pass != null) pass.delete();
                pass = null;
                pass = new PreviewPass(resources);
            });
        } catch (RuntimeException | LinkageError broken) {
            fail("building the program", broken);
            return;
        }
        told = again;
        build();
    }

    // ---------------------------------------------------------------------------------------------- drawing
    /** Between the frames, where nothing of the level is being drawn. */
    private static void frameStart(Minecraft client) {
        if (pass == null || failed) return;
        long now = System.nanoTime();
        if (shown == null && coming == null) {
            if (now - lastUsedNanos > IDLE_NANOS) pass.releaseTarget();
            return;
        }
        lastUsedNanos = now;
        overPack = ClientRenderCompatibility.snapshot().irisShaderPackInUse();
        if (overPack) SceneDepth.request();
        if (lightmap == 0) lightmap = lightmap(client);
        var main = client.getMainRenderTarget();
        if (coming == null && pass.fits(main)) return;
        try {
            PostFxGl.saving(() -> {
                if (!pass.fits(main)) pass.fit(main);
                if (coming == null || !coming.fill()) return;
                if (shown != null) shown.delete();
                shown = coming;
                coming = null;
            });
        } catch (RuntimeException | LinkageError broken) {
            fail("filling the buffers", broken);
        }
    }

    /** The light texture tells its number only when it is switched on. */
    private static int lightmap(Minecraft client) {
        int before = RenderSystem.getShaderTexture(2);
        client.gameRenderer.lightTexture().turnOnLightLayer();
        int found = RenderSystem.getShaderTexture(2);
        RenderSystem.setShaderTexture(2, before);
        return found;
    }

    private static void draw(RenderLevelStageEvent event) {
        var client = Minecraft.getInstance();
        var main = client.getMainRenderTarget();
        if (!pass.fits(main) || !shown.isInSight(event.getFrustum())) return;
        int depth = main.getDepthTextureId();
        float filledX = 1;
        float filledY = 1;
        if (overPack) {
            depth = SceneDepth.depthB() != 0 ? SceneDepth.depthB() : SceneDepth.depthA();
            // the core has logged why a copy or an upscaler's extent is missing; a size that differs is one frame of a resize
            if (depth == 0 || CosmosRenderExtent.unavailable() || SceneDepth.width() != main.width
                    || SceneDepth.height() != main.height) return;
            filledX = SceneDepth.extentX();
            filledY = SceneDepth.extentY();
        } else if (ClientRenderCompatibility.snapshot().irisLoaded()) {
            // Iris keeps creatures and chests back until the water, without a pack too: they would have no depth yet
            client.renderBuffers().bufferSource().endBatch();
        }
        var frame = new PreviewPass.Frame(event.getModelViewMatrix(), event.getProjectionMatrix(), event.getCamera().getPosition(),
                depth, filledX, filledY, overPack, lightmap, pulse(client));
        try {
            PostFxGl.saving(() -> pass.draw(shown, frame));
        } catch (RuntimeException | LinkageError broken) {
            fail("drawing", broken);
        }
    }

    /** Slow and small. With the game's Distortion Effects off it stands in its middle. */
    private static float pulse(Minecraft client) {
        float turn = (Util.getMillis() % PULSE_MILLIS) / (float) PULSE_MILLIS;
        return Mth.sin(turn * Mth.TWO_PI) * client.options.screenEffectScale().get().floatValue();
    }

    // ---------------------------------------------------------------------------------------------- events
    @SubscribeEvent
    static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> AreaPreviewPayload.receiveWith(PreviewFx::accept));
    }

    @SubscribeEvent
    static void onReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) PreviewFx::reload);
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        PreviewChoice.tick();
    }

    @SubscribeEvent
    static void onFrameStart(RenderFrameEvent.Pre event) {
        frameStart(Minecraft.getInstance());
    }

    /** Before the realm's paint and all effects, which hang in the world that this is a part of. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    static void onRenderStage(RenderLevelStageEvent event) {
        if (shown == null || event.getStage() != (overPack ? RenderLevelStageEvent.Stage.AFTER_LEVEL
                : RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) || ClientRenderCompatibility.isIrisShadowPass()) return;
        draw(event);
    }

    /** The level is another one now, or none: what was built from it goes, and the choice with it. */
    @SubscribeEvent
    static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel) PreviewChoice.noLongerChosen();
    }

    @SubscribeEvent
    static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        PreviewChoice.forget();
    }
}
