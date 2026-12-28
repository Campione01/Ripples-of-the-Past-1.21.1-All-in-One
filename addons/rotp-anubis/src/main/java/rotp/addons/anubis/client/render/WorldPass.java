package rotp.addons.anubis.client.render;

import org.joml.Matrix4f;
import org.joml.Quaternionf;

import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import rotp.addons.anubis.AnubisAddon;
import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.EntityMaskPostEffect;

/** Tells a being that is drawn where it stands from a picture of one: in a window of the inventory, in a mask, as a shadow. */
@EventBusSubscriber(modid = AnubisAddon.MOD_ID, value = Dist.CLIENT)
final class WorldPass {
    /** Of the picture of one's own hand, which has a field of view of its own: 1 / tan(70 degrees / 2). */
    private static final float HAND_ZOOM = 1.428F;

    private static boolean beingsAreDrawn;
    private static float worldZoom = HAND_ZOOM;

    private WorldPass() {}

    /** Whether whatever is drawn now is the being itself, at its place in the world. */
    static boolean isOn() {
        return beingsAreDrawn && !EntityMaskPostEffect.isCapturePass() && !ClientRenderCompatibility.isIrisShadowPass();
    }

    /** Whether it is a being in a window of the inventory, and not in one's own hand: there up and down are those of the screen. */
    static boolean isInWindow() {
        return !beingsAreDrawn && !ClientRenderCompatibility.isIrisShadowPass();
    }

    /** How much farther from the middle of the view a thing before one's own eyes has to be in the world to be seen in the same place. */
    static float handIsWiderBy() {
        return HAND_ZOOM / worldZoom;
    }

    /** From the picture of one's own hand, as seen from the camera, to the places in the world that one sees there. */
    static Matrix4f handInWorld() {
        Quaternionf view = Minecraft.getInstance().gameRenderer.getMainCamera().rotation();
        return new Matrix4f().rotation(view).scale(handIsWiderBy(), handIsWiderBy(), 1).rotate(view.conjugate(new Quaternionf()));
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    static void onStage(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
            beingsAreDrawn = true;
            worldZoom = event.getProjectionMatrix().m11();
        } else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            beingsAreDrawn = false;
        }
    }
}
