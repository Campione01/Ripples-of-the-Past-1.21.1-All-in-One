package rotp.addons.kingcrimson.epitaph;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import rotp.addons.kingcrimson.epitaph.api.FateVisions;

/**
 * What makes a prediction a vision of fate (epitaph.api.FateVisions): nobody foresees it, every player of its cluster is
 * shown all its phantoms in its look, and only Time Erase and Return to Zero free a player from it, each its own user.
 * Also the state the visions share: the players exempt from them and the budget their rooms live in.
 */
public final class FateSpec {
    /** Exempt players by UUID, so that a respawn keeps it. Server thread only, cleared when the server stops. */
    private static final Set<UUID> EXEMPT = new HashSet<>();
    private static long budgetNanos = 8_000_000L;
    private static int budgetTick = Integer.MIN_VALUE;
    private static long spentNanos;
    private static double boundPhaseShare = FateVisions.DEFAULT_BOUND_PHASE_SHARE;
    private static double slowedPhaseShare = FateVisions.DEFAULT_SLOWED_PHASE_SHARE;

    private final FateVisions.Look look;
    private final FateVisions.Lock lock;
    private final List<ServerPlayer> players;
    private final Set<ServerPlayer> exempt;

    public FateSpec(FateVisions.Look look, FateVisions.Lock lock, List<ServerPlayer> players) {
        this.look = look;
        this.lock = lock;
        this.players = List.copyOf(players);
        Set<ServerPlayer> free = new HashSet<>();
        for (ServerPlayer player : this.players) {
            // Asked once, at the beginning: what he is then is what he is for this vision.
            if (isExempt(player)) {
                free.add(player);
            }
        }
        this.exempt = Set.copyOf(free);
    }

    public FateVisions.Look look() {
        return look;
    }

    public FateVisions.Lock lock() {
        return lock;
    }

    /** The players of the cluster, the first of them the one the room is lived for. */
    public List<ServerPlayer> players() {
        return players;
    }

    /** Whether this player was exempt when the vision began: shown it and his phantom, never walked. */
    public boolean exempts(@Nullable Player player) {
        return player != null && exempt.contains(player);
    }

    /** Whether none of its players is still there to be shown it: all gone, or in another level. */
    boolean nobodyLeft(ServerLevel level, Set<ServerPlayer> dropped) {
        for (ServerPlayer player : players) {
            if (!dropped.contains(player) && !player.isRemoved() && player.level() == level && player.connection != null
                    && !player.hasDisconnected()) {
                return false;
            }
        }
        return true;
    }

    public static boolean isExempt(@Nullable Player player) {
        return player != null && EXEMPT.contains(player.getUUID());
    }

    public static void exempt(ServerPlayer player) {
        EXEMPT.add(player.getUUID());
    }

    public static void endExemption(ServerPlayer player) {
        EXEMPT.remove(player.getUUID());
    }

    public static void budget(long nanosPerTick) {
        budgetNanos = Math.max(0L, nanosPerTick);
    }

    public static long budgetNanos() {
        return budgetNanos;
    }

    /** The share of its lead in which a vision's phantoms play it, for visions only; Epitaph keeps its own phases. */
    public static double phaseShare(FateVisions.Lock lock) {
        return lock == FateVisions.Lock.SLOWED ? slowedPhaseShare : boundPhaseShare;
    }

    public static void phaseShare(FateVisions.Lock lock, double share) {
        double kept = Math.max(FateVisions.MIN_PHASE_SHARE, Math.min(1.0D, share));
        if (lock == FateVisions.Lock.SLOWED) {
            slowedPhaseShare = kept;
        } else {
            boundPhaseShare = kept;
        }
    }

    /** What is left of the budget all visions share in this server tick. */
    static long allowance(int serverTick) {
        if (serverTick != budgetTick) {
            budgetTick = serverTick;
            spentNanos = 0L;
        }
        return Math.max(0L, budgetNanos - spentNanos);
    }

    static void spend(int serverTick, long nanos) {
        allowance(serverTick);
        spentNanos += Math.max(0L, nanos);
    }

    static void reset() {
        EXEMPT.clear();
        boundPhaseShare = FateVisions.DEFAULT_BOUND_PHASE_SHARE;
        slowedPhaseShare = FateVisions.DEFAULT_SLOWED_PHASE_SHARE;
        budgetTick = Integer.MIN_VALUE;
        spentNanos = 0L;
    }
}
