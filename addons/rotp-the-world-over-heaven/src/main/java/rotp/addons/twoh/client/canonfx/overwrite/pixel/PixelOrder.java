package rotp.addons.twoh.client.canonfx.overwrite.pixel;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import rotp.addons.twoh.client.canonfx.overwrite.real.FlameStance;
import rotp.addons.twoh.client.canonfx.overwrite.real.WrittenBody;

/**
 * All that one frame of a body's pictures is made of, as numbers: no entity, no level, nothing that the game goes on changing.
 * The worker thread reads it, nobody writes it any more. All places are on the plane of the flame, behind the body, for the
 * pictures before it have the same cells as they are seen.
 *
 * @param flame    the Stand's aura on the body, or null
 * @param shape    the body, for the part of the flame that lies before it; null where there is none
 * @param behind   the tongues behind the body, with the place round which the aura is taken back; or null
 * @param before   those before it, or null
 * @param patch    the light at the breast besides a write's own, or null
 * @param pale     0 to 1: how far the violets have paled
 * @param cell     the side of a cell, in blocks
 * @param seen     how much larger the body is seen than what lies on the flame's plane
 * @param beat     the number of the frame, for what flickers
 */
record PixelOrder(@Nullable Flame flame, @Nullable PixelShape shape, @Nullable PixelStrokes behind, @Nullable PixelStrokes before,
                  @Nullable Patch patch, float pale, float cell, float seen, long beat) {
    /**
     * AuraFlare's numbers.
     *
     * @param breastSeen the viewer stands before the body and not behind it
     * @param few        a stance that has but a few tongues behind the body, which are {@link PixelOrder#behind}'s; or null
     */
    record Flame(@Nullable WrittenBody write, boolean whole, List<FlameStance> stances, double height, double width, long seed, double now,
                 boolean armament, float base, boolean breastSeen, @Nullable FlameStance few) {}

    /**
     * A small closed patch of light on the body.
     *
     * @param high above the body's middle, in blocks; {@code size}: 1 on a player's body
     * @param much 0 to 1
     */
    record Patch(float high, float size, float much) {}
}
