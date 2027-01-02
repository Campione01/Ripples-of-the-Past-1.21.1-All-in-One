package rotp.addons.twoh.client.canonfx.bend;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.canonfx.FxClock;
import rotp.addons.twoh.client.canonfx.real.RealFxGl;
import rotp.core.api.client.render.EntityMaskCompositeContext;
import rotp.core.api.client.render.EntityMaskPostEffect;

/**
 * Reality bent on a body: its own colours moved inside its own outline, and nothing beside it, in one way for both looks. A
 * first mark is MarkFx's, every other overwriting PetalFx's. The core draws what is bent once more, into its mask, and hands
 * over the picture so far, with no shader pack and after a pack's last image alike; what is drawn anew joins it there. With
 * nothing to bend nothing is queued, and nothing of it runs. At most {@link #MOST_BODIES} at once, the nearest, and none so
 * small on the screen that it could not be seen. Client, render thread.
 */
@OnlyIn(Dist.CLIENT)
public final class BendFx {
    /** Each has a mask, a copy of its part of the picture and some ten small passes of its own. */
    public static final int MOST_BODIES = 6;
    /**
     * An erased body's first frame is the dear one: its copy in the world, its mask and textures of its own. Of several erased
     * at once so many are taken in a frame, the nearest first; the others stand whole until it is their turn.
     */
    private static final int MOST_TAKEN_A_FRAME = 2;
    /** A body of size 1 whose block is smaller than this on the screen is left alone. */
    private static final float LEAST_PIXELS = 12.0F;
    /** After the auras: the bent picture has them in it. The marks come after the writes. */
    private static final int ORDER = 100;
    /** A little past what an effect says it reaches, for the soft end of it. */
    private static final float ROOM = 1.1F;

    static final BendField FIELD = new BendField();

    /** One body to bend in this frame. */
    abstract static class Bent {
        /** From the eye to it, in blocks. */
        abstract double distance();

        /** {@link MarkShow#bodySize}. */
        abstract float size();

        /** Whether it is a first mark, which lies on the picture that a write on the same body bends. */
        boolean isMark() {
            return false;
        }

        /** Whether it has a place before any that is nearer: a body that closes, and is nowhere but in its layer. */
        boolean goesOn() {
            return false;
        }

        /** Whether this is the dear first frame of it. */
        boolean isToBeTaken() {
            return false;
        }

        /** In place of {@link #queue}, for one that is to be taken in a later frame. */
        void waits() {}

        abstract void queue(EntityMaskPostEffect effect);

        /** Once its mask is there. */
        abstract void draw(EntityMaskCompositeContext context);
    }

    /** Two, for the core takes a body once for each: one that is marked and written on by one blow shows both. */
    @Nullable private static EntityMaskPostEffect writes;
    @Nullable private static EntityMaskPostEffect marks;

    private BendFx() {}

    public static void register() {
        if (marks == null) {
            writes = effect("reality_bend", ORDER);
            marks = effect("reality_bend_mark", ORDER + 1);
        }
    }

    private static EntityMaskPostEffect effect(String name, int order) {
        return EntityMaskPostEffect.register(TheWorldOverHeavenAddon.id(name), order,
                context -> ((Bent) context.groupKey()).draw(context));
    }

    public static void loadShaders(RegisterShadersEvent event) {
        MarkFx.loadShader(event);
        PetalFx.loadShader(event);
    }

    public static void tick(ClientLevel level) {
        MarkFx.tick(level);
        PetalFx.tick(level);
    }

    public static void clear() {
        MarkFx.clear();
        PetalFx.clear();
    }

    /** At logout: the textures too. */
    public static void close() {
        clear();
        RealFxGl.saving(() -> {
            FIELD.release();
            PetalFx.close();
        });
    }

    /** AFTER_ENTITIES: asks the core for the masks; it composites before the frame is over. */
    public static void queue(ClientLevel level, RenderLevelStageEvent event, float partialTick) {
        if (marks == null || MarkFx.active() == 0 && !PetalFx.isActive() || !BendField.ready()) {
            return;
        }
        BendView.catchFrame(event);
        double now = FxClock.exact(level, partialTick);
        List<Bent> bodies = new ArrayList<>();
        MarkFx.collect(level, event.getFrustum(), now, partialTick, bodies);
        PetalFx.collect(level, event.getFrustum(), now, partialTick, bodies);
        float blockPixelsAhead = BendView.blockPixelsAhead();
        bodies.removeIf(body -> !body.goesOn() && body.size() * blockPixelsAhead < LEAST_PIXELS * body.distance());
        bodies.sort(Comparator.comparing(Bent::goesOn).reversed().thenComparingDouble(Bent::distance));
        List<Bent> chosen = new ArrayList<>();
        int taken = 0;
        for (Bent body : bodies.subList(0, Math.min(bodies.size(), MOST_BODIES))) {
            if (body.isToBeTaken() && ++taken > MOST_TAKEN_A_FRAME) {
                body.waits();
            } else {
                chosen.add(body);
            }
        }
        // The farthest first, and a closing body after a mark behind it: a shader pack's depth does not know a body that closes,
        // so nothing but the order keeps another one behind it.
        chosen.sort(Comparator.comparingDouble(Bent::distance).reversed());
        boolean marked = false;
        for (Bent body : chosen) {
            marked |= body.isMark();
            body.queue(body.isMark() || marked && body.goesOn() ? marks : writes);
        }
    }

    static EntityMaskPostEffect.Reach reach(float blocks) {
        return (thickness, blockScale) -> blocks * ROOM * blockScale;
    }

    static BendField.Body body(EntityMaskCompositeContext.Sources from, BendView.Spot origin, boolean mayBeGone) {
        return new BendField.Body(from.groupDepth(), from.sceneDepth(), from.left(), from.bottom(), from.right(), from.top(),
                from.near(), from.nearOverFar(), origin.pixelX(from.width()), origin.pixelY(from.height()),
                origin.blockPixels(from.height()), mayBeGone);
    }
}
