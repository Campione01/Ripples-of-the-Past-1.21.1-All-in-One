package rotp.addons.anubis.client.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.anubis.client.fx.FxTime;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * What the user of a steered Stand sees through its eyes: the core draws its arms among the hands of the first person, but gives what
 * they hold as if seen from outside. Render thread only.
 */
public final class StandEyes {
    private static boolean handsAreDrawn;

    private StandEyes() {}

    static boolean handsAreDrawn() {
        return handsAreDrawn;
    }

    /** Whether this body is a Stand whose hands are drawn now before its own eyes. */
    static boolean seeHandsOf(LivingEntity body) {
        return handsAreDrawn && body instanceof StandEntity && body == Minecraft.getInstance().getCameraEntity();
    }

    /**
     * @param hands draws all there is of hands before one's own eyes
     * @param buffers what they are drawn into; the trail of a Stand's blade is drawn at once, after them
     */
    public static void around(Runnable hands, MultiBufferSource.BufferSource buffers) {
        handsAreDrawn = true;
        try {
            hands.run();
        } finally {
            handsAreDrawn = false;
        }
        BladeShade.afterHands();
        if (Minecraft.getInstance().getCameraEntity() instanceof StandEntity stand) {
            for (InteractionHand hand : InteractionHand.values()) {
                BladeTrails.drawInHand(stand, hand, buffers, FxTime.partialOf(stand));
            }
            buffers.endBatch(AnubisRenderTypes.VEIL);
        }
    }
}
