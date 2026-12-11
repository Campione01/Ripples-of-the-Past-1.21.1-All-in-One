package rotp.addons.twoh.client.overwrite;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;

/**
 * The individual time states this client knows (rotp_twoh:individual_time_state v1, HANDOFF-CLIENT.md): one per
 * entity, applied only while the entity's network id and its UUID both match, so a reused id never wears another
 * body's state. A state that comes before its entity waits in this connection and world until the entity does; a repeat
 * changes nothing; the server's clear (active false) ends it. Leaving the client, another world or the connection drops
 * states and waiting packets without an end. Pure: the world is asked through {@link Entities}.
 */
public final class IndividualTimeStates {
    /** The highest rate the channel carries. */
    public static final float MAX_RATE = 8F;
    /** A packet whose entity has not come in this long (game ticks) was for a body this client will not see. */
    public static final long WAIT_TICKS = 600;

    /** The world as the store sees it: the UUID of the entity with this network id, null when there is none. */
    @FunctionalInterface
    public interface Entities {
        @Nullable
        UUID identity(int entityId);
    }

    /** One applied state: the nominal rate, its end (server game time, 0 none) and when it was applied here. */
    public record State(int entityId, UUID identity, float rate, long expiresAt, long since) {
        public boolean still() {
            return rate <= 0F;
        }
    }

    /** What a packet did to what is shown. */
    public enum Change { NONE, START, UPDATE, END }

    private final Map<Integer, State> applied = new HashMap<>();
    private final Map<Integer, State> waiting = new HashMap<>();

    /** A finite rate from 0 to 8; anything else is not a state this client can show. */
    public static boolean valid(float rate) {
        return Float.isFinite(rate) && rate >= 0F && rate <= MAX_RATE;
    }

    /** One packet; the change tells the effects whether a state began, changed or ended on a body that is here. */
    public Change accept(int entityId, UUID identity, float rate, boolean active, long expiresAt, long now,
            Entities world) {
        if (identity == null || active && !valid(rate)) {
            return Change.NONE;
        }
        UUID present = world.identity(entityId);
        State old = applied.get(entityId);
        if (old != null && !old.identity().equals(identity) && !identity.equals(present)) {
            // a packet for a body this id no longer names leaves the shown state alone
            old = null;
        }
        if (!identity.equals(present)) {
            if (active) {
                waiting.put(entityId, new State(entityId, identity, rate, Math.max(0, expiresAt), now));
            }
            else {
                State w = waiting.get(entityId);
                if (w != null && w.identity().equals(identity)) {
                    waiting.remove(entityId);
                }
                if (old != null && old.identity().equals(identity)) {
                    applied.remove(entityId);
                }
            }
            return Change.NONE;
        }
        waiting.remove(entityId);
        if (old != null && !old.identity().equals(identity)) {
            applied.remove(entityId);
            old = null;
        }
        if (!active) {
            return applied.remove(entityId) != null ? Change.END : Change.NONE;
        }
        long since = old != null && old.rate() == rate ? old.since() : now;
        applied.put(entityId, new State(entityId, identity, rate, Math.max(0, expiresAt), since));
        if (old == null) {
            return Change.START;
        }
        return old.rate() != rate ? Change.UPDATE : Change.NONE;
    }

    /** Waiting states whose entity has come are applied (a late start of tracking: no start of its own). */
    public List<State> settle(long now, Entities world) {
        if (waiting.isEmpty()) {
            return List.of();
        }
        List<State> out = new ArrayList<>();
        for (Iterator<State> it = waiting.values().iterator(); it.hasNext();) {
            State w = it.next();
            if (now - w.since() > WAIT_TICKS || now < w.since()) {
                it.remove();
            }
            else if (w.identity().equals(world.identity(w.entityId()))) {
                it.remove();
                State s = new State(w.entityId(), w.identity(), w.rate(), w.expiresAt(), now);
                applied.put(w.entityId(), s);
                out.add(s);
            }
        }
        return out;
    }

    /** States whose body is gone or is another one now are dropped without an end. */
    public void prune(Entities world) {
        applied.values().removeIf(s -> !s.identity().equals(world.identity(s.entityId())));
    }

    /** The entity left this client (no longer tracked): its state and any packet waiting for it go, without an end. */
    public void forget(int entityId) {
        applied.remove(entityId);
        waiting.remove(entityId);
    }

    /** Another world or the end of the connection. */
    public void clear() {
        applied.clear();
        waiting.clear();
    }

    @Nullable
    public State of(int entityId) {
        return applied.get(entityId);
    }

    @Nullable
    public State of(int entityId, @Nullable UUID identity) {
        State s = applied.get(entityId);
        return s != null && s.identity().equals(identity) ? s : null;
    }

    public Collection<State> all() {
        return Collections.unmodifiableCollection(applied.values());
    }

    public int waitingCount() {
        return waiting.size();
    }
}
