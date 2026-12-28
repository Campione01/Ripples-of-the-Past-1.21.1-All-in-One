package rotp.addons.twoh.client.canonfx.overwrite.pixel;

import java.util.ArrayList;
import java.util.List;

import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.slf4j.Logger;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.FxDraw;
import rotp.addons.twoh.client.canonfx.overwrite.real.RealOverwrite;
import rotp.addons.twoh.client.canonfx.real.RealFx;
import rotp.addons.twoh.client.canonfx.refvideo.RefAuraFx;
import rotp.addons.twoh.client.canonfx.refvideo.RefTwirlPass;
import rotp.addons.twoh.client.overwrite.fx.OwFx;
import rotp.addons.twoh.client.selfoverwrite.SelfOverwriteClassicLight;

/**
 * The overwriting and the Stand's aura in fine cells, for whoever has the realistic skill effects off, and wherever those
 * cannot be drawn. The same flame, the same movement and the same colours as the realistic pictures, drawn like a film by
 * hand: a frame every two ticks, whole cells of a thirty-second of a block, six steps of violet and ink. Another thread
 * paints them ({@link PixelWorker}); what is drawn is one texture in the pixel aura's own render type. Should that fail,
 * the aura is what it was before. Render thread only.
 */
@OnlyIn(Dist.CLIENT)
public final class PixelFx {
    private static final Logger LOGGER = LogUtils.getLogger();

    private static final PixelSheet SHEET = new PixelSheet();
    private static final PixelWorker WORKER = new PixelWorker();
    private static final PixelBodies BODIES = new PixelBodies();
    private static final PixelShots SHOTS = new PixelShots();
    private static final PixelBlocks BLOCKS = new PixelBlocks();
    private static final PixelItems ITEMS = new PixelItems();
    private static PixelStill still = new PixelStill();
    private static boolean failed;
    private static final int SOURCE_BYTES = 256 * 1024;
    /** Made at the first frame and kept for the session, as the game's own buffers are. */
    @Nullable private static MultiBufferSource.BufferSource own;

    private PixelFx() {}

    /** For the rest of the session: the aura is what it was before, and of the overwriting nothing is drawn in cells. */
    static boolean failed() {
        return failed || WORKER.failed();
    }

    static void fail(Throwable e) {
        failed = true;
        LOGGER.warn("The pixel flames cannot be drawn; the aura is drawn as before from now on.", e);
    }

    /**
     * AFTER_BLOCK_ENTITIES, while the realistic step does not draw: all of it writes depth, so what is seen through comes after
     * it. It is drawn at once, by a source of its own: the frame's may be one that ignores endBatch(type) (Iris puts one in
     * even without a shader pack), and what it had got would be drawn a frame late, where the camera was before.
     *
     * @param frames the frame's context, of which all but the source is taken
     * @param now    the canon FX's clock, in ticks, with the partial tick
     */
    public static void render(FxDraw.Ctx frames, ClientLevel level, Camera camera, Matrix4f view, Matrix4f projection, float partial, float now) {
        if (own == null) {
            own = MultiBufferSource.immediate(new ByteBufferBuilder(SOURCE_BYTES));
        }
        BodyOutlines.close();
        FxDraw.Ctx ctx = new FxDraw.Ctx(own, frames.pose(), frames.camera(), frames.left(), frames.up(), frames.glass());
        List<RefAuraFx.Body> auras = RefAuraFx.bodies(level, camera.getPosition(), partial);
        if (failed()) {
            RefAuraFx.render(ctx, auras, now, true);
            own.endBatch();
            return;
        }
        try {
            BLOCKS.receive(SHEET);
            RealOverwrite.INSTANCE.oldBlocks(ctx, level, partial, BLOCKS::shownAge);
            PixelFrame frame = PixelFrame.of(ctx, level, view, projection, partial, now, SHEET, WORKER);
            BODIES.render(frame, auras, still);
            SHOTS.render(frame, still);
            PixelEchoes.render(frame, still);
            PixelBorders.render(frame, still);
            BLOCKS.render(frame, OwFx.written(partial));
            List<PixelItems.Flash> stars = new ArrayList<>();
            SelfOverwriteClassicLight.stars(level, camera, projection, partial,
                    (key, at, age, scale) -> stars.add(new PixelItems.Flash(key, at, age, scale)));
            ITEMS.render(frame, stars);
            own.endBatch();
            BODIES.veils(frame, own);
        } catch (RuntimeException | LinkageError e) {
            fail(e);
        }
        own.endBatch();
    }

    /** The fronts over written blocks in this frame, for the bend that comes over the finished one; null where there are none. */
    @Nullable
    public static RefTwirlPass.Keep fronts() {
        return RealFx.enabled() || failed() ? null : BLOCKS.fronts(SHEET.texture());
    }

    /** The level is gone: the thread ends, and nothing of it is shown in the next one. */
    public static void clear() {
        WORKER.stop();
        BODIES.clear();
        SHOTS.clear();
        BLOCKS.clear();
        ITEMS.clear();
        still = new PixelStill();
    }

    /** Logout: the texture goes as well. */
    public static void close() {
        clear();
        SHEET.close();
    }
}
