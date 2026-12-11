package rotp.addons.kingcrimson.epitaph.human;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import rotp.addons.kingcrimson.epitaph.record.ActorKey;
import rotp.addons.kingcrimson.epitaph.record.RecordedOp;
import rotp.addons.kingcrimson.epitaph.sandbox.SandboxRoom;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * What a human phantom of the manga form has seen (revision 3, R9 and H1; EP3-13). Each tick of the room, before its mind
 * thinks, it looks: what is near enough, inside the cone of its view and in clear sight from its eyes is perceived then,
 * and known from the first tick it is perceived to the end of the room; where and how it moved when last seen is kept.
 * Its mind sets on a foe only once it has had him in view for a person's reaction time, strikes, shoots and uses its Stand
 * only at what it sees now, and goes after a foe it lost sight of to where it last saw him. The phantom of the one who
 * foresees notes each entity it comes to know, for the choice of his clip: an attack by one he did not know is one he
 * could not see coming. A shot or a cast is seen as itself, never as its maker (EP3-20).
 */
public final class HumanAwareness {
    /** A person's reaction: 250 ms. */
    public static final int REACTION_TICKS = 5;
    /** A blast is heard within this distance, wherever it is. */
    public static final double HEAR_RADIUS = 5.0D;

    private final LivingEntity body;
    private final IntSupplier tick;
    private final Supplier<? extends Collection<Entity>> others;
    @Nullable
    private final Consumer<Entity> noted;
    private final double range;
    private final double cosHalfAngle;
    private final int reaction;
    /** By entity id: the tick it came to be known. */
    private final Map<Integer, Integer> known = new HashMap<>();
    /** By entity id: the tick from which it has been perceived without a break. */
    private final Map<Integer, Integer> perceivedSince = new HashMap<>();
    /** By entity id: the last tick it was perceived, where it stood and how it moved then. */
    private final Map<Integer, Seen> lastSeen = new HashMap<>();

    /** Where and how an entity was when last seen. */
    public record Seen(int tick, Vec3 position, Vec3 motion) {}

    /**
     * @param range     how far it sees
     * @param halfAngle half the angle of its view's cone, in degrees
     * @param notes     whether what it comes to know is noted in the record (the phantom of the one who foresees)
     * @param jitter    its own reaction differs from a person's by this many ticks (-1, 0 or 1)
     */
    public HumanAwareness(SandboxRoom room, EpitaphPlayerPhantom body, double range, double halfAngle, boolean notes, int jitter) {
        this(body, room::workingTick, room::phantoms,
                notes ? seen -> room.record(new RecordedOp.Noticed(ActorKey.of(body), ActorKey.of(seen))) : null,
                range, halfAngle, jitter);
    }

    /** Eyes over any entities, on any clock: what the room gives a phantom, and what a test gives real entities. */
    public HumanAwareness(LivingEntity body, IntSupplier tick, Supplier<? extends Collection<Entity>> others,
            @Nullable Consumer<Entity> noted, double range, double halfAngle, int jitter) {
        this.body = body;
        this.tick = tick;
        this.others = others;
        this.noted = noted;
        this.range = range;
        this.cosHalfAngle = Math.cos(Math.toRadians(Mth.clamp(halfAngle, 1.0D, 180.0D)));
        this.reaction = Math.max(1, REACTION_TICKS + Mth.clamp(jitter, -1, 1));
    }

    /** It knows this entity from the start: a player who aimed at it at the press, with it in clear sight. */
    public void knowFromTheStart(Entity entity) {
        known.putIfAbsent(entity.getId(), 0);
        perceivedSince.putIfAbsent(entity.getId(), -reaction);
        lastSeen.put(entity.getId(), new Seen(0, entity.position(), entity.getDeltaMovement()));
        if (noted != null) {
            noted.accept(entity);
        }
    }

    /** One look, this tick. Its eyes and its look are taken once; range, then cone, then the ray. */
    public void look() {
        int now = tick.getAsInt();
        Vec3 eye = body.getEyePosition();
        Vec3 view = body.getViewVector(1.0F);
        double reach = range * range;
        for (Entity other : others.get()) {
            if (other == body || other.isRemoved() || mine(other)) {
                continue;
            }
            int id = other.getId();
            Vec3 at = other instanceof LivingEntity living ? living.getEyePosition() : other.getBoundingBox().getCenter();
            if (at.distanceToSqr(eye) <= reach && inCone(eye, view, at) && body.hasLineOfSight(other)) {
                perceivedSince.putIfAbsent(id, now);
                lastSeen.put(id, new Seen(now, other.position(), other.getDeltaMovement()));
                if (known.putIfAbsent(id, now) == null && noted != null) {
                    noted.accept(other);
                }
            } else {
                perceivedSince.remove(id);
            }
        }
    }

    private boolean inCone(Vec3 eye, Vec3 view, Vec3 at) {
        Vec3 toward = at.subtract(eye);
        double distance = toward.length();
        return distance <= 1.0E-3D || view.dot(toward.scale(1.0D / distance)) >= cosHalfAngle;
    }

    /** Whether it has seen this entity at any tick up to now. */
    public boolean known(Entity entity) {
        return known.containsKey(entity.getId());
    }

    /** Whether it sees this entity this tick. */
    public boolean seesNow(Entity entity) {
        Seen seen = lastSeen.get(entity.getId());
        return seen != null && seen.tick() == tick.getAsInt() && perceivedSince.containsKey(entity.getId());
    }

    /** Whether it has had this entity in view long enough to act on it: it sees it now, and has for a reaction. */
    public boolean reactsTo(Entity entity) {
        Integer since = perceivedSince.get(entity.getId());
        return since != null && tick.getAsInt() - since >= reaction;
    }

    /** Whether it may shoot or strike at this entity now: it sees it now, and has for a reaction. */
    public boolean actsOn(Entity entity) {
        return seesNow(entity) && reactsTo(entity);
    }

    /** Where and how this entity was when it last saw it; null for one never seen. */
    @Nullable
    public Seen lastSeen(Entity entity) {
        return lastSeen.get(entity.getId());
    }

    /** Whether it hears this blast about to go off, wherever it looks: near enough. */
    public boolean hears(Entity entity) {
        return entity.distanceToSqr(body) <= HEAR_RADIUS * HEAR_RADIUS;
    }

    public int reactionTicks() {
        return reaction;
    }

    // What is its own: its Stand, and what it or its Stand shot or cast.
    private boolean mine(Entity other) {
        if (other instanceof StandEntity stand) {
            return stand.getUser() == body;
        }
        if (other instanceof net.minecraft.world.entity.projectile.Projectile shot) {
            Entity owner = shot.getOwner();
            return owner == body || owner instanceof StandEntity stand && stand.getUser() == body;
        }
        return false;
    }

    /**
     * Whether a person standing as this body does sees that entity now: near enough, inside the cone around his look,
     * and in clear sight of his eyes (walls, glass and leaves hide).
     */
    public static boolean perceives(LivingEntity eye, Entity other, double range, double cosHalfAngle) {
        Vec3 from = eye.getEyePosition();
        Vec3 to = other instanceof LivingEntity living ? living.getEyePosition() : other.getBoundingBox().getCenter();
        Vec3 toward = to.subtract(from);
        double distance = toward.length();
        if (distance > range) {
            return false;
        }
        if (distance > 1.0E-3D && eye.getViewVector(1.0F).dot(toward.scale(1.0D / distance)) < cosHalfAngle) {
            return false;
        }
        return eye.hasLineOfSight(other);
    }
}
