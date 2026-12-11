package rotp.addons.madeinheaven.api;

import java.util.UUID;

import rotp.addons.madeinheaven.state.CinematicKind;
import rotp.addons.madeinheaven.state.UniverseSavedData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.Event;

/**
 * The universe reset's server events, posted on NeoForge.EVENT_BUS on the server thread, for the cinematic, fate and
 * tells lanes. None can be cancelled; each comes after the record changed, so {@link #universe()} reads the new state.
 */
public abstract class UniverseEvent extends Event {
    private final MinecraftServer server;

    protected UniverseEvent(MinecraftServer server) {
        this.server = server;
    }

    public MinecraftServer server() {
        return server;
    }

    public UniverseSavedData universe() {
        return UniverseSavedData.get(server);
    }

    /** A cinematic started for every client at {@code startGameTime}. */
    public static final class CinematicStarted extends UniverseEvent {
        private final CinematicKind kind;
        private final long startGameTime;

        public CinematicStarted(MinecraftServer server, CinematicKind kind, long startGameTime) {
            super(server);
            this.kind = kind;
            this.startGameTime = startGameTime;
        }

        public CinematicKind kind() {
            return kind;
        }

        public long startGameTime() {
            return startGameTime;
        }
    }

    /**
     * The cut's step (f), inside its transaction: the new universe exists (day time 0, the new epoch and sky seed, the
     * survivors arrived, the dead spectating). Re-roll loaded entities here.
     */
    public static final class Cut extends UniverseEvent {
        private final int epoch;
        private final long skySeed;

        public Cut(MinecraftServer server, int epoch, long skySeed) {
            super(server);
            this.epoch = epoch;
            this.skySeed = skySeed;
        }

        public int epoch() {
            return epoch;
        }

        public long skySeed() {
            return skySeed;
        }
    }

    /** The catch-up's acceleration started, after the cinematic or from its owner's Time System. */
    public static final class CatchUpStarted extends UniverseEvent {
        private final UUID owner;

        public CatchUpStarted(MinecraftServer server, UUID owner) {
            super(server);
            this.owner = owner;
        }

        public UUID owner() {
            return owner;
        }
    }

    /** The catch-up's acceleration stopped before T0: the incomplete universe waits for its owner's next one. */
    public static final class CatchUpStopped extends UniverseEvent {
        private final StopReason reason;

        public CatchUpStopped(MinecraftServer server, StopReason reason) {
            super(server);
            this.reason = reason;
        }

        public StopReason reason() {
            return reason;
        }
    }

    /** The new universe reached T0: fate is fixed for everyone, its user included. */
    public static final class Completed extends UniverseEvent {
        public Completed(MinecraftServer server) {
            super(server);
        }
    }

    /** The user died before T0: every vision is void, the date stays, no further universe. */
    public static final class SecondReset extends UniverseEvent {
        private final UUID owner;

        public SecondReset(MinecraftServer server, UUID owner) {
            super(server);
            this.owner = owner;
        }

        public UUID owner() {
            return owner;
        }
    }

    /** A survivor woke up in the new universe: at the cut, or at his first login after it. */
    public static final class PlayerArrived extends UniverseEvent {
        private final ServerPlayer player;

        public PlayerArrived(ServerPlayer player) {
            super(player.getServer());
            this.player = player;
        }

        public ServerPlayer player() {
            return player;
        }
    }

    /** A dead player came back as a new person; the instance is the respawned one. */
    public static final class PlayerReborn extends UniverseEvent {
        private final ServerPlayer player;

        public PlayerReborn(ServerPlayer player) {
            super(player.getServer());
            this.player = player;
        }

        public ServerPlayer player() {
            return player;
        }
    }

    public enum StopReason {
        /** The owner's Time System clear. */
        MANUAL,
        /** The owner was offline for more than five seconds (owner, round 5). */
        OFFLINE,
        /** The owner no longer has Made in Heaven. */
        STAND_LOSS,
        /** Another user's Stand nullification returned it to zero (Gold Experience Requiem's Disabler). */
        NULLIFIED
    }
}
