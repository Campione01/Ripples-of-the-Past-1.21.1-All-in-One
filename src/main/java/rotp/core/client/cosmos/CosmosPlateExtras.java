package rotp.core.client.cosmos;

import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.renderer.RenderType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * An effect's own detail drawn with its plates, after the cracks and the rising blocks (King Crimson's wind of crests). Built off
 * the render thread with the plates, from the plan and the ground the plates were read from; drawn as a function of the tick.
 */
@OnlyIn(Dist.CLIENT)
public interface CosmosPlateExtras {
    RenderType renderType();

    /** Nothing of it is drawn from this tick on. */
    float lastTick();

    /**
     * Draws what is left of it at a tick; returns the vertices written. The offsets take the plan's origin column, at its corner,
     * to the camera; heights come as the ground gave them, and {@code oy} takes those to the camera.
     */
    int draw(VertexConsumer out, float tick, float ox, float oy, float oz, int light);

    /** The surface walked out from the feet, relative to the origin's height; NaN where nothing is known. */
    @FunctionalInterface
    interface Ground {
        float groundAt(double dx, double dz);
    }

    @FunctionalInterface
    interface Factory {
        /** Off the render thread, once the cut lines are sampled; {@code seed} is the builder's next draw. */
        CosmosPlateExtras build(CosmosPlatePlan plan, Ground ground, long seed);
    }
}
