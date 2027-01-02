package rotp.addons.kingcrimson.epitaph.api;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.util.FakePlayer;
import rotp.addons.kingcrimson.epitaph.EpitaphEnd;
import rotp.addons.kingcrimson.epitaph.EpitaphSession;
import rotp.addons.kingcrimson.epitaph.EpitaphSessions;
import rotp.addons.kingcrimson.epitaph.EpitaphTargeting;
import rotp.addons.kingcrimson.epitaph.FateSpec;
import rotp.core.powersystem.ability.Ability;

/**
 * Visions of fate for another add-on (Made in Heaven's universe reset, DESIGN D.1 to D.4): Epitaph's foresight, aimed by
 * nobody, shown to every player of a cluster at once. The room lives the next lead ticks of the cluster ahead; its
 * phantoms are shown to all of its players in the chosen look; then the bodies walk that track. Players are walked and
 * cannot change what was foreseen, creatures cannot die before their track ends, and the foreseen hits land.
 * <p>
 * Only two things change a vision (the owner, DECISIONS round 2), and each frees only its own user (I.8): King Crimson's
 * Time Erase (its key, its passive and its step) and Gold Experience Requiem's Return to Zero (its press, and its rewind
 * for the one who rewound). Every other rewind, Mandom's and Bites the Dust's among them, leaves a vision as it is. A
 * player who dies, logs out or leaves the level goes free and is shown it no more.
 * <p>
 * A caller that soft-depends on King Crimson names this class only behind {@code ModList.get().isLoaded("rotp_kingcrimson")}
 * and catches {@code LinkageError}; without King Crimson there is no fate. Everything here is for the server thread.
 */
public final class FateVisions {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** The cause Return to Zero names, at its press (EpitaphPredictions.breakPrediction) and in its rewind's event. */
    public static final ResourceLocation RETURN_TO_ZERO = ResourceLocation.fromNamespaceAndPath("geraddon", "return_to_zero");
    /** The ability type of Return to Zero: a walked player of a vision may press it. */
    public static final ResourceLocation RETURN_TO_ZERO_ABILITY = ResourceLocation.fromNamespaceAndPath("geraddon", "ger_return_to_zero");
    /** Epitaph's own range of foresight: 1 to 30 seconds. */
    public static final int MIN_LEAD_TICKS = 20;
    public static final int MAX_LEAD_TICKS = 600;
    /**
     * How long the phantoms take to show the lead, as a share of it, by default: 40 of 100 ticks with several players
     * (2 s of a 5 s lead; Epitaph's own 15 is too fast to watch), and Epitaph's 60 of 100 alone. Visions only: Epitaph's
     * phases stay its own. phaseShare(Lock, double) changes it for the visions that begin afterwards.
     */
    public static final double DEFAULT_BOUND_PHASE_SHARE = 0.4D;
    public static final double DEFAULT_SLOWED_PHASE_SHARE = 0.6D;
    public static final double MIN_PHASE_SHARE = 0.05D;

    /** How the phantoms look. */
    public enum Look {
        /** Epitaph's foreseen future: the red afterimages of a Time Erase, with their halo (the owner, 2026-12-31). */
        EPITAPH,
        /** The owner's gold phantoms (DECISIONS round 2: Epitaph-grade visions, the phantoms in gold): gold body, amber rim. */
        GOLD
    }

    /** How the bodies go through the vision. */
    public enum Lock {
        /** Several players: nobody slows, the bodies follow their tracks from the beginning while the phantoms run ahead. */
        BOUND,
        /**
         * One player: the bodies live a quarter as fast while the phantoms run, as Epitaph alone on a server. A cluster of
         * more than one player is taken as BOUND.
         */
        SLOWED
    }

    /**
     * Whom a vision foresees: these players, and up to maxCreatures of the nearest creatures within creatureRadius of any
     * of them, each with what it rides and what rides it, and what any of them has in flight. The caller groups the
     * players (DESIGN D.2, fate.clusterRadius); the first who can be foreseen is the one the room is lived for.
     */
    public record Cluster(List<ServerPlayer> players, double creatureRadius, int maxCreatures) {
        public Cluster {
            players = List.copyOf(players);
            creatureRadius = Math.max(0.0D, creatureRadius);
            maxCreatures = Math.max(0, maxCreatures);
        }
    }

    /** A vision that began. Its methods answer for the vision as it is now; it never runs again once it ended. */
    public static final class Vision {
        private final EpitaphSession session;

        private Vision(EpitaphSession session) {
            this.session = session;
        }

        public int id() {
            return session.id();
        }

        /** Whether it still runs: its phantoms are shown or its bodies are walked. */
        public boolean running() {
            return !session.ended();
        }

        /** Whether it ran to its end: every track was walked. */
        public boolean completed() {
            return session.endedAs() == EpitaphEnd.COMPLETE;
        }

        /** Whether its room has lived the whole lead: from here it costs only the walk. */
        public boolean foreseen() {
            return session.foreseen();
        }

        public int leadTicks() {
            return session.clock().foresight();
        }

        /** The players it was begun with that could be foreseen, the exempt among them. */
        public List<ServerPlayer> players() {
            FateSpec fate = Objects.requireNonNull(session.fate());
            return fate.players();
        }

        /** Whether it walks this player now. */
        public boolean walks(@Nullable Player player) {
            return session.fateWalks(player);
        }

        /** Whether this player was exempt when it began. */
        public boolean exempts(@Nullable Player player) {
            FateSpec fate = session.fate();
            return fate != null && fate.exempts(player);
        }

        /** Ends it now: every body goes free where it stands. */
        public void end(ResourceLocation cause) {
            if (!session.ended()) {
                LOGGER.info("Epitaph[fate] vision {} ended ({})", session.id(), cause);
                session.end(EpitaphEnd.CANCELLED);
            }
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Vision vision && vision.session == session;
        }

        @Override
        public int hashCode() {
            return session.id();
        }
    }

    private FateVisions() {}

    /**
     * Begins one vision of a cluster. Players who cannot be foreseen now are left out: dead, watching, a fake player, in
     * another level than the first, or already in a prediction of Epitaph or another vision. Null when nobody is left, or
     * the room could not be built.
     *
     * @param leadTicks how far ahead it foresees, kept to 20 to 600 ticks
     */
    @Nullable
    public static Vision begin(Cluster cluster, Look look, Lock lock, int leadTicks) {
        Objects.requireNonNull(cluster, "cluster");
        Objects.requireNonNull(look, "look");
        Objects.requireNonNull(lock, "lock");
        List<ServerPlayer> players = new ArrayList<>();
        ServerLevel level = null;
        for (ServerPlayer player : cluster.players()) {
            if (player == null || player instanceof FakePlayer || !player.isAlive() || player.isSpectator() || player.isRemoved()
                    || player.connection == null || player.hasDisconnected() || players.contains(player)
                    || level != null && player.serverLevel() != level || EpitaphSessions.holds(player)
                    || EpitaphSessions.of(player) != null || EpitaphSessions.telling(player) != null
                    || EpitaphSessions.fateShownTo(player) != null) {
                continue;
            }
            level = player.serverLevel();
            players.add(player);
        }
        if (players.isEmpty()) {
            return null;
        }
        int lead = Math.max(MIN_LEAD_TICKS, Math.min(MAX_LEAD_TICKS, leadTicks));
        Lock taken = lock == Lock.SLOWED && players.size() > 1 ? Lock.BOUND : lock;
        List<Entity> roots = EpitaphTargeting.cluster(players, cluster.creatureRadius(), cluster.maxCreatures());
        // The room is lived for the first player who is foreseen; one in a group that cannot be is shown it all the same.
        players.sort((a, b) -> Boolean.compare(!roots.contains(a), !roots.contains(b)));
        int phase = Math.max(1, (int) Math.round(lead * FateSpec.phaseShare(taken)));
        EpitaphSession session = EpitaphSessions.foresee(new FateSpec(look, taken, players), roots, lead, phase);
        return session != null ? new Vision(session) : null;
    }

    /**
     * From now on this player is exempt from the visions that begin (DESIGN D.3, the user's freedom): he is shown them and
     * his phantom is shown to the others, but he is not walked, and nothing foreseen of him or for him happens. Others'
     * locked bodies take his real hits as outsiders. Kept by UUID until endExemption or the server stops; a vision that
     * runs keeps what he was when it began.
     */
    public static void exempt(ServerPlayer player) {
        FateSpec.exempt(Objects.requireNonNull(player, "player"));
    }

    /** From now on the visions that begin walk this player like anybody else (DESIGN D.3, at completion). */
    public static void endExemption(ServerPlayer player) {
        FateSpec.endExemption(Objects.requireNonNull(player, "player"));
    }

    public static boolean isExempt(@Nullable Player player) {
        return FateSpec.isExempt(player);
    }

    /**
     * Ends every vision of fate now (DESIGN F.3, the second reset): every body goes free where it stands. Predictions of
     * Epitaph go on. Returns how many ended.
     */
    public static int endAll(ResourceLocation cause) {
        Objects.requireNonNull(cause, "cause");
        int ended = 0;
        for (EpitaphSession session : EpitaphSessions.all()) {
            if (session.isFate() && !session.ended()) {
                session.end(EpitaphEnd.CANCELLED);
                ended++;
            }
        }
        if (ended > 0) {
            LOGGER.info("Epitaph[fate] {} visions ended ({})", ended, cause);
        }
        return ended;
    }

    /** The visions that run now. */
    public static List<Vision> running() {
        List<Vision> running = new ArrayList<>();
        for (EpitaphSession session : EpitaphSessions.all()) {
            if (session.isFate() && !session.ended()) {
                running.add(new Vision(session));
            }
        }
        return running;
    }

    /** Whether a vision walks this player now: his keys and moves do nothing but its two exits. */
    public static boolean isWalked(@Nullable Entity player) {
        return EpitaphSessions.fateWalking(player) != null;
    }

    /**
     * The time all visions together may spend living their rooms in one server tick, beyond what their bodies need now
     * (DESIGN D.2, fate.budgetMillisPerTick, 8 by default). A vision is never cut short: when the budget runs out its
     * phantoms are shown only as far as its room has lived.
     */
    public static void budget(int millisPerTick) {
        FateSpec.budget(Math.max(0, millisPerTick) * 1_000_000L);
    }

    public static int budgetMillis() {
        return (int) (FateSpec.budgetNanos() / 1_000_000L);
    }

    /** The share of its lead in which a vision of this lock shows its phantoms (DEFAULT_*_PHASE_SHARE until changed). */
    public static double phaseShare(Lock lock) {
        return FateSpec.phaseShare(Objects.requireNonNull(lock, "lock"));
    }

    /** Sets that share for the visions that begin from now, kept to MIN_PHASE_SHARE..1; until the server stops. */
    public static void phaseShare(Lock lock, double share) {
        FateSpec.phaseShare(Objects.requireNonNull(lock, "lock"), share);
    }

    /** Whether this ability is Return to Zero, the exit of Gold Experience Requiem; named by its id, so no class of it is needed. */
    public static boolean isReturnToZero(@Nullable Ability ability) {
        return ability != null && ability.abilityType != null && RETURN_TO_ZERO_ABILITY.equals(ability.abilityType.registryKey);
    }
}
