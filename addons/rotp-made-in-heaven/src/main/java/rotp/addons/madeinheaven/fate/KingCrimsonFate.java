package rotp.addons.madeinheaven.fate;

import java.util.List;

import rotp.addons.kingcrimson.epitaph.api.FateVisions;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/**
 * The one class that names King Crimson's vision API (FateVisions). MihFateService calls it only with King Crimson
 * loaded and catches the LinkageError of a King Crimson without the API: then there is no fate.
 */
final class KingCrimsonFate {
    private KingCrimsonFate() {}

    /** Whether a vision began: the players who could be foreseen are shown it in gold, their bodies walk its track. */
    static boolean begin(List<ServerPlayer> players, double creatureRadius, int maxCreatures, boolean slowed,
            int leadTicks) {
        return FateVisions.begin(new FateVisions.Cluster(players, creatureRadius, maxCreatures), FateVisions.Look.GOLD,
                slowed ? FateVisions.Lock.SLOWED : FateVisions.Lock.BOUND, leadTicks) != null;
    }

    /** Whether a running vision has not yet lived its whole lead: a new one waits, so the interval stretches. */
    static boolean anyForeseeing() {
        for (FateVisions.Vision vision : FateVisions.running()) {
            if (!vision.foreseen()) {
                return true;
            }
        }
        return false;
    }

    /** Whether a running vision has this player: shown it, walked by it, or free in it. */
    static boolean inVision(ServerPlayer player) {
        for (FateVisions.Vision vision : FateVisions.running()) {
            if (vision.players().contains(player)) {
                return true;
            }
        }
        return FateVisions.isWalked(player);
    }

    static int running() {
        return FateVisions.running().size();
    }

    static void exempt(ServerPlayer player, boolean exempt) {
        if (exempt && !FateVisions.isExempt(player)) {
            FateVisions.exempt(player);
        }
        else if (!exempt && FateVisions.isExempt(player)) {
            FateVisions.endExemption(player);
        }
    }

    static boolean isExempt(ServerPlayer player) {
        return FateVisions.isExempt(player);
    }

    static void budget(int millisPerTick) {
        if (FateVisions.budgetMillis() != millisPerTick) {
            FateVisions.budget(millisPerTick);
        }
    }

    static int endAll(ResourceLocation cause) {
        return FateVisions.endAll(cause);
    }

    static boolean walks(ServerPlayer player) {
        return FateVisions.isWalked(player);
    }
}
