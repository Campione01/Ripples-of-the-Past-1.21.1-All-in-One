package rotp.addons.twoh.client.canonfx.overwrite.lasting;

import org.joml.Vector3f;

/**
 * Whatever takes single tongues of the aura that stand in the room: {@link Tongues} draws them as smoke and light, the pixel
 * style in cells. Positions are camera-relative, lengths in blocks. Render thread.
 */
public interface TongueSink {
    /**
     * A tongue from its root over a middle point to its tip, and besides it, where {@code haze} is more than 0, a small dark
     * haze of that radius round {@code middle}.
     *
     * @param halfWide at the root
     * @param much     0 to 1: how much of it there is
     * @param number   its own, for the noise; small
     */
    void add(Vector3f root, Vector3f mid, Vector3f tip, float halfWide, float much, float number, Vector3f middle, float haze);

    default void add(Vector3f root, Vector3f mid, Vector3f tip, float halfWide, float much, float number) {
        add(root, mid, tip, halfWide, much, number, root, 0.0F);
    }

    /** What moves along the tongues added from here on runs by this clock, in ticks, and not by the frame's. */
    default void runBy(float clock) {}
}
