package rotp.core.api.client.render;

import java.util.Objects;

import rotp.core.client.entityrender.stand.aura.StandAuraFxClient;

import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * Public exact-target request surface retained from StandAuraFx. The player's look, colour and speed of the aura, and whom it
 * shows on, are of the ordinary aura: a request with a colour of its own is drawn in that colour and in the classic look. The
 * other settings, and numbers the player made of the classic look, count for every request.
 */
@OnlyIn(Dist.CLIENT)
public final class StandAuraFx {
    private StandAuraFx() {}

    public static void renderAura(Entity entity) {
        StandAuraFxClient.queue(entity, null, Style.NORMAL);
    }

    public static void renderAura(Entity entity, int auraColor) {
        StandAuraFxClient.queue(entity, auraColor & 0xFFFFFF, Style.NORMAL);
    }

    /**
     * Requests this frame's aura in the given style. The player's aura settings still decide whether it is drawn and
     * how strong, how fine and how thick it is.
     */
    public static void renderAura(Entity entity, int auraColor, Style style) {
        StandAuraFxClient.queue(entity, auraColor & 0xFFFFFF, Objects.requireNonNull(style, "style"));
    }

    /**
     * Requests this frame's aura as {@link #renderAura(Entity, int, Style)} does, but only a share of it, so that it can come
     * and go. Client, render thread, in every frame before the entity is drawn.
     *
     * @param entity    whose aura it is; null asks for nothing
     * @param auraColor 0xRRGGBB
     * @param style     never null
     * @param strength  the share of its usual opacity, 0 to 1: 1 is the aura of the other requests, 0 is none
     */
    public static void renderAura(Entity entity, int auraColor, Style style, float strength) {
        StandAuraFxClient.queue(entity, auraColor & 0xFFFFFF, Objects.requireNonNull(style, "style"), strength);
    }

    public enum Style {
        /** The flame-edged band round the silhouette. */
        NORMAL,
        /**
         * A soft thin mist round the silhouette, fading outward, drifting slowly up, with no bright outer edge. Under a
         * shader pack it is drawn as soft translucent quads born on the body's surface.
         */
        MIST
    }
}
