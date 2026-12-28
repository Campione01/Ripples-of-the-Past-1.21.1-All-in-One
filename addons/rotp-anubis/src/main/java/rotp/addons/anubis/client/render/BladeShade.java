package rotp.addons.anubis.client.render;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import javax.annotation.Nullable;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.client.fx.Mood;
import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.EntityMaskPostEffect;
import rotp.core.client.postfx.SceneDepth;
import rotp.core.client.rendertype.AlphaMultiBufferSource;

/**
 * What tells everybody that the spirit lives in a sword that is not its own: a second blade behind it, of black glass, close to the sword
 * as a rule, and out from behind it while the spirit is after somebody. It has no light but that of the place.
 *
 * <p>It is noted while the game draws the sword and drawn when all swords are there: those in the world after its last pass, those before
 * one's own eyes after the hands. A shader pack lets nothing of ours into its picture, so with one both come over the finished picture.
 * Render thread only.</p>
 */
@EventBusSubscriber(modid = AnubisAddon.MOD_ID, value = Dist.CLIENT)
final class BladeShade {
    /**
     * One sword of this frame.
     *
     * @param toView from the space of its model
     * @param toEdgeSide whether the second blade stands over the edge: before one's own eyes that is the side of the middle of the picture
     * @param out 0 close to the sword, 1 as far as it goes
     * @param until as {@link LooseSteel#wholeUntil}
     * @param opacity of the sword itself, 0 to 1: a Stand in one's way is seen through, and so is what it holds
     * @param light block and sky, as the game packs them
     */
    record Seen(ShadeForm.Sword sword, Matrix4f toView, Matrix4f projection, boolean toEdgeSide, float out, float until, float seconds,
            float opacity, int light) {}

    private static final int TICKS_PER_SECOND = 20;
    /** The shader counts in floats, and a drifting pattern that starts anew once an hour is not seen. */
    private static final int TICKS_PER_ROUND = 3600 * TICKS_PER_SECOND;

    private static final List<Seen> IN_WORLD = new ArrayList<>();
    private static final List<Seen> IN_HAND = new ArrayList<>();
    private static boolean underPack;

    private BladeShade() {}

    /**
     * That of a sword in somebody's hand. A Stand's afterimages have none: they are faint, and a whole one of glass beside each would stand
     * out.
     *
     * @param firstPerson the view the hand is posed for
     * @param toEdgeSide as {@link Seen#toEdgeSide}
     * @param out as {@link Seen#out}
     * @param until as {@link Seen#until}
     * @param ticks in the time of whoever has the sword
     * @param pose in the space of the model
     * @param buffers what the sword itself is drawn into
     * @return null when it is not drawn in this pass
     */
    @Nullable
    static Seen note(ShadeForm.Sword sword, boolean firstPerson, boolean toEdgeSide, float out, float until, float ticks, PoseStack.Pose pose,
            MultiBufferSource buffers, int light) {
        return buffers instanceof AlphaMultiBufferSource.FadingCopies ? null
                : note(sword, firstPerson, toEdgeSide, out, until, ticks, pose, AlphaMultiBufferSource.alphaOf(buffers), light);
    }

    @Nullable
    private static Seen note(ShadeForm.Sword sword, boolean firstPerson, boolean toEdgeSide, float out, float until, float ticks,
            PoseStack.Pose pose, float opacity, int light) {
        boolean inHand = firstPerson || StandEyes.handsAreDrawn();
        if (until <= 0 || opacity <= 0 || !inHand && !WorldPass.isOn() || EntityMaskPostEffect.isCapturePass()) {
            return null;
        }
        Seen seen = new Seen(sword, toView(pose), new Matrix4f(RenderSystem.getProjectionMatrix()), toEdgeSide, out, until,
                ticks % TICKS_PER_ROUND / TICKS_PER_SECOND, opacity, light);
        (inHand ? IN_HAND : IN_WORLD).add(seen);
        return seen;
    }

    /** From where something is drawn now to the view. */
    static Matrix4f toView(PoseStack.Pose pose) {
        return new Matrix4f(RenderSystem.getModelViewMatrix()).mul(pose.pose());
    }

    /** Less of one that is noted already. @param until as {@link Seen#until}; nothing is left of it from 0 down */
    static void endAt(Seen seen, float until) {
        for (List<Seen> swords : List.of(IN_HAND, IN_WORLD)) {
            for (int i = swords.size() - 1; i >= 0; i--) {
                if (swords.get(i) != seen) {
                    continue;
                }
                if (until <= 0) {
                    swords.remove(i);
                } else {
                    swords.set(i, new Seen(seen.sword, seen.toView, seen.projection, seen.toEdgeSide, seen.out, until, seen.seconds, seen.opacity,
                            seen.light));
                }
                return;
            }
        }
    }

    /** That of a whole one that nobody has: it sleeps. */
    @Nullable
    static Seen noteAlone(ShadeForm.Sword sword, float ticks, PoseStack.Pose pose, int light) {
        return note(sword, false, false, Mood.ASLEEP.shadeOut(0), 1, ticks, pose, 1F, light);
    }

    /** All hands before one's own eyes are there now, and nothing else is in the depth. */
    static void afterHands() {
        if (!underPack) {
            draw(IN_HAND, false);
        }
    }

    /** Early, so that the core still takes the depth for this frame. */
    @SubscribeEvent
    static void onFrameStart(RenderFrameEvent.Pre event) {
        underPack = ClientRenderCompatibility.snapshot().irisShaderPackInUse();
        if (underPack && !(IN_WORLD.isEmpty() && IN_HAND.isEmpty())) {
            SceneDepth.request();
        }
        IN_WORLD.clear();
        IN_HAND.clear();
    }

    /** Before what paints over the whole picture. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    static void onStage(RenderLevelStageEvent event) {
        if (ClientRenderCompatibility.isIrisShadowPass()) {
            return;
        }
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES && !underPack) {
            draw(IN_WORLD, false);
        } else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL && underPack) {
            draw(IN_WORLD, true);
            draw(IN_HAND, true);
        }
    }

    private static void draw(List<Seen> swords, boolean overPicture) {
        if (swords.isEmpty() || Minecraft.getInstance().level == null) {
            return;
        }
        swords.sort(Comparator.comparingDouble((Seen seen) -> seen.toView.getTranslation(new Vector3f()).lengthSquared()).reversed());
        ShadePainter.paint(swords, overPicture);
        if (!overPicture) {
            swords.clear();
        }
    }
}
