package rotp.core.api.client.render;

import java.util.Objects;

import rotp.core.client.entityrender.stand.aura.StandAuraFxClient;

import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/** Public exact-target request surface retained from StandAuraFx. */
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
