package rotp.addons.twoh.client.canonfx.overwrite.pixel;

import java.util.ArrayList;
import java.util.List;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import org.joml.Vector4f;

import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.StoppedTime;
import rotp.addons.twoh.client.canonfx.overwrite.real.AuraFlare;
import rotp.addons.twoh.client.canonfx.overwrite.real.FlameStance;
import rotp.addons.twoh.client.canonfx.overwrite.real.WrittenBody;
import rotp.addons.twoh.client.overwrite.fx.Written;

/**
 * The flame on the viewer's own body, seen out of it: in both lower corners of the screen, under the hands. Its cells are
 * those of the screen, 64 to half of its height, whichever way the view turns or sways.
 */
@OnlyIn(Dist.CLIENT)
final class PixelOwnView {
    private static final int TICKS = 2;
    /** Of half the picture's height. */
    static final int CELLS_OF_HALF = 64;
    /** The roots lie a little under the screen's edge. */
    private static final int BELOW = 66;
    /** Nearer than anything of the world can be, and beyond the nearest that is drawn. */
    private static final float AWAY = 0.12F;

    @Nullable private Written write;
    private final List<FlameStance> stances = new ArrayList<>();
    private long body;
    /** Whose flame the pictures are. */
    private long shownBody;
    private PixelSlot slot = PixelPlaces.ownView(BELOW);
    private PixelBeat beat = new PixelBeat();

    void clear() {
        beat = new PixelBeat();
        begin();
        slot = PixelPlaces.ownView(BELOW);
    }

    /** What is given after this is for the frame that begins. */
    void begin() {
        write = null;
        stances.clear();
    }

    void write(Written written) {
        write = written;
        body = written.entityId();
    }

    void stand(long bodyId, FlameStance stance) {
        stances.add(stance);
        body = bodyId;
    }

    void render(PixelFrame frame) {
        slot.receive(frame.sheet());
        boolean over = write == null && stances.isEmpty();
        if (over || body != shownBody) {
            slot.forget();
            shownBody = body;
        }
        if (over) {
            return;
        }
        Window window = Minecraft.getInstance().getWindow();
        double aspect = window.getWidth() / (double) Math.max(window.getHeight(), 1);
        Entity viewer = frame.level().getEntity((int) body);
        boolean held = viewer != null && StoppedTime.holds(viewer);
        double now = beat.now(frame.now(), held, write == null ? PixelBeat.NONE : write.age(), PixelBeat.NONE);
        double at = slot.due(now, TICKS, write == null ? 0L : write.seed());
        if (!Double.isNaN(at)) {
            WrittenBody written = write == null ? null : PixelBodies.earlier(frame.level(), write, (float) (now - at));
            List<FlameStance> stand = stances.stream().map(PixelBodies::inSteps).toList();
            long seed = body;
            slot.ask(frame.worker(), at, TICKS, (painter, into) -> {
                into[0].clear();
                AuraFlare flare = AuraFlare.inOwnView(written, stand, seed, at, aspect);
                painter.flame(into[0], flare.pale() > 0.0F ? new PixelHues(flare.pale()) : PixelHues.PLAIN, flare, false, 1.0 / CELLS_OF_HALF);
                into[0].close();
            });
        }
        PixelPicture picture = slot.picture(0);
        if (picture != null) {
            lay(frame, picture, (float) aspect);
        }
    }

    private void lay(PixelFrame frame, PixelPicture picture, float aspect) {
        Vector3f middle = onScreen(frame, 0.0F, 0.0F);
        Vector3f right = onScreen(frame, 1.0F, 0.0F).sub(middle).div(aspect * CELLS_OF_HALF);
        Vector3f up = onScreen(frame, 0.0F, 1.0F).sub(middle).div(CELLS_OF_HALF);
        PixelSheet.lay(PixelSheet.buffer(frame.ctx().buffers()), frame.plane().set(frame.ctx().pose(), middle, right, up, 1.0F), slot.places[0],
                picture);
    }

    /** What is seen at a point of the screen, -1 to 1, on one plane before the eye. */
    private static Vector3f onScreen(PixelFrame frame, float x, float y) {
        Vector3f nearest = through(frame, 0.0F, 0.0F, -1.0F);
        Vector3f farthest = through(frame, 0.0F, 0.0F, 1.0F);
        float from = nearest.dot(frame.forward());
        float share = (AWAY - from) / (farthest.dot(frame.forward()) - from);
        return through(frame, x, y, -1.0F).lerp(through(frame, x, y, 1.0F), share);
    }

    private static Vector3f through(PixelFrame frame, float x, float y, float depth) {
        Vector4f p = frame.screen().transform(new Vector4f(x, y, depth, 1.0F));
        return new Vector3f(p.x / p.w, p.y / p.w, p.z / p.w);
    }
}
