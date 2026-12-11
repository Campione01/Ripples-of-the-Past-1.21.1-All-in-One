package rotp.addons.madeinheaven.state;

import rotp.core.api.history.WorldHistory;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

/**
 * Where the universe reset marks a barrier in the core's world history (WorldHistory.barrier): the cut, the completion
 * and the second reset, after each has changed the world, and the finish of the merged climb's critical crossing, when
 * its arrivals are done and the reset is counted. Every whole-world session open then is closed, so no rewind reaches
 * back across a universe's end, its fixed fate or its second reset; and what asked to end with the timeline (a prediction
 * of King Crimson's Epitaph, the fate it decided) is void, as the crossing's end is the old timeline's end.
 */
final class UniverseHistoryBarrier {
    enum Point {
        CUT("universe_cut"),
        COMPLETION("universe_complete"),
        SECOND_RESET("universe_second_reset"),
        CRITICAL("universe_critical");

        final ResourceLocation cause;

        Point(String path) {
            this.cause = MadeInHeavenAddon.id(path);
        }
    }

    private UniverseHistoryBarrier() {}

    /** How many whole-world sessions it closed. */
    static int mark(MinecraftServer server, Point point) {
        return WorldHistory.barrier(server, point.cause);
    }
}
