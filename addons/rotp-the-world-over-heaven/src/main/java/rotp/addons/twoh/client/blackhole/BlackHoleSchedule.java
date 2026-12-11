package rotp.addons.twoh.client.blackhole;

import java.util.ArrayList;
import java.util.List;

/**
 * The steps of one frame's AFTER_LEVEL work for the black hole, in the order the pass runs them (UD-D16). Plain logic, so
 * the GameTests drive it with no GL context.
 *
 * <p>Under a shader pack the core composites the Stand over the pack's final image only after every AFTER_LEVEL
 * listener has run (just before the hand), so a lens drawn first lay under the Stand: the charge's dot between the palms
 * vanished behind the Stand's chest. With no pack the Stand is composited before AFTER_LEVEL. The plan asks for the
 * Stand's pending composite first on every route, and only when a lens is going to be drawn; with nothing pending the
 * step does nothing.
 */
final class BlackHoleSchedule {
    enum Step {
        /** The core's pending Stand composite, so the frame the lenses bend and cover already holds the Stand. */
        COMPOSE_STAND,
        ENSURE_TARGETS,
        COPY_DEPTH_A,
        COPY_DEPTH_B,
        DRAW
    }

    private BlackHoleSchedule() {}

    /**
     * @param frameEmpty no lens and no aim marker to draw this frame
     * @param sized the pass's targets exist at the frame's size
     * @param depthA depth copy A was taken in the middle of this frame
     * @param depthB depth copy B was taken in the middle of this frame
     * @param underPack the frame is drawn under a shader pack
     */
    static List<Step> afterLevel(boolean frameEmpty, boolean sized, boolean depthA, boolean depthB, boolean underPack) {
        if (frameEmpty) {
            return List.of();
        }
        List<Step> steps = new ArrayList<>(5);
        steps.add(Step.COMPOSE_STAND);
        if (!sized) {
            steps.add(Step.ENSURE_TARGETS);
            depthA = false;
            depthB = false;
        }
        if (!depthA) {
            steps.add(Step.COPY_DEPTH_A);
        }
        // with no pack the end of the frame holds the translucent surfaces (the hand comes after the pass)
        if (!depthB || !underPack) {
            steps.add(Step.COPY_DEPTH_B);
        }
        steps.add(Step.DRAW);
        return steps;
    }
}
