package rotp.addons.killerqueen.btd;

import java.util.List;
import java.util.Objects;

import javax.annotation.Nullable;

import net.minecraft.world.phys.Vec3;

/**
 * Where Bites the Dust's server-to-client payloads land. The common side only knows this interface; the client
 * installs its implementation at setup, and a dedicated server keeps the no-op default.
 */
public interface BitesTheDustClientSink {
    BitesTheDustClientSink NONE = new BitesTheDustClientSink() {};

    /** {@code kind}: 0 the user's activation, 1 a player host after a detonation, 2 a killed target's picture. */
    default void sequence(int kind, int ticksToRewind, long fromDayTime, long toDayTime) {}

    /**
     * The tiny Killer Queen leaves the host's eye for the trigger player's, over {@code flightTicks}, in the user's
     * skin ({@code skinId}, "" for the default).
     */
    default void triggerCue(int hostId, int triggerId, int flightTicks, String skinId) {}

    /** This client's player is to be hit in {@code ticks}. */
    default void targetCue(int ticks) {}

    /** Fireballs at {@code places}; {@code fated} for a fate node's cause visual or the press's settled scene. */
    default void blast(List<Vec3> places, float scale, boolean fated) {}

    /** {@code kind}: 0 lodge shrink-in, 1 press enter, 2 return, 3 guard out, 4 guard in; the return in {@code skinId}. */
    default void flight(int kind, int fromId, int toId, int ticks, String skinId) {}

    /** Method 2's hold on the user and his Stand. */
    default void press(int standId, int userId, int ticks) {}

    /** Golden cracks spreading over an entity's body for {@code ticks}; 0 takes them off (G7). */
    default void cracks(int entityId, int ticks) {}

    default void resumeCracks(int entityId, int elapsed, int duration) {}

    /** A player host's own HUD; {@code identityName} only once, at the lodge. */
    default void hostHud(boolean lodged, float gaze, float stay, @Nullable String identityName) {}

    static BitesTheDustClientSink get() {
        return Holder.sink;
    }

    static void install(BitesTheDustClientSink sink) {
        Holder.sink = Objects.requireNonNull(sink, "sink");
    }

    final class Holder {
        private static volatile BitesTheDustClientSink sink = NONE;

        private Holder() {}
    }
}
