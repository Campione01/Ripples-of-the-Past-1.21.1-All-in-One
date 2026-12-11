package rotp.addons.kingcrimson.epitaph.human.goal;

import java.util.EnumSet;

import javax.annotation.Nullable;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.addons.kingcrimson.epitaph.human.EpitaphPlayerPhantom;
import rotp.addons.kingcrimson.epitaph.human.HumanAwareness;
import rotp.addons.kingcrimson.epitaph.human.PhantomBrain;
import rotp.addons.kingcrimson.epitaph.sandbox.SandboxRoom;

/**
 * What a human phantom gets out of the way of, before anything else it wants: a creeper that swells and primed TNT,
 * which it runs from until it is out of their blast; a shot that is going to meet it, whose line it steps out of; a
 * block that is falling on it, from under which it steps. A mind that sees as a person does also steps across the line of
 * a bow it sees drawn at it, as the archer is about to loose.
 */
public final class PhantomAvoidHarmGoal extends Goal {
    /** A blast harms within twice its power; a creeper's power is 3 (6 when charged), that of TNT is 4. */
    private static final double CREEPER_BLAST = 6.0D;
    private static final double TNT_BLAST = 8.0D;
    private static final double BLAST_MARGIN = 1.5D;
    /** How many places away from a blast the mind looks at before it runs. */
    private static final int WAYS_TRIED = 5;
    /** How many ticks ahead a shot is followed along its flight, and how near the body that flight counts as a hit. */
    private static final int SHOT_TICKS = 20;
    private static final double SHOT_NEAR = 0.9D;
    /** What a shot keeps of its speed each tick in the air. */
    private static final double SHOT_DRAG = 0.99D;
    private static final double SIDE_STEP = 2.5D;
    private static final int LOOK_AGAIN = 4;

    /** A shot seen coming is stepped out of only this near (revision 3, H6). */
    private static final double SEEN_SHOT_RANGE = 8.0D;
    /** A bow is fully drawn after this many ticks: a skeleton looses then, and so does a person drawing to the full. */
    static final int FULL_DRAW_TICKS = 20;
    /**
     * How many ticks before the full draw a person who watches the archer starts his step: his own read of each draw, at
     * random between these. A read at or after the loose (0 or less) comes too late: about a third of the draws he does
     * not get out of.
     */
    static final int READ_EARLIEST = 6;
    static final int READ_LATEST = -2;
    /** An archer aims at him when its look is this close to the line to him (cosine of about 12 degrees). */
    private static final double AIMED_COS = 0.978D;
    /**
     * Out of a drawn bow's line he runs across, on through the loose and this long after it: an archer looses at where
     * he stands then, so a step that ends at the loose is struck (pass 4e, stop 30: a 2.5-block step ended on it).
     */
    private static final double DRAW_STEP = 4.0D;
    private static final int AFTER_LOOSE_TICKS = 8;

    private final PhantomBrain mind;
    private final SandboxRoom room;
    /** What a mind of the manga form has seen: it gets out of the way only of that, and only after a person's delay. */
    @Nullable
    private final HumanAwareness awareness;
    /** By entity id: the tick a blast about to go off was first heard. */
    private final java.util.Map<Integer, Integer> heardSince = new java.util.HashMap<>();
    /** By archer id: the draw (the tick it began) already stepped from; and that draw's tick and how early it is read. */
    private final java.util.Map<Integer, Integer> steppedFromDraw = new java.util.HashMap<>();
    private final java.util.Map<Integer, int[]> readOfDraw = new java.util.HashMap<>();
    @Nullable
    private Vec3 wayOut;
    private int wait;
    /** Until this tick of the room the step out of a drawn bow's line is run, whatever else comes up. */
    private int stepUntil = Integer.MIN_VALUE;

    public PhantomAvoidHarmGoal(PhantomBrain mind, SandboxRoom room) {
        this(mind, room, null);
    }

    public PhantomAvoidHarmGoal(PhantomBrain mind, SandboxRoom room, @Nullable HumanAwareness awareness) {
        this.mind = mind;
        this.room = room;
        this.awareness = awareness;
        setFlags(EnumSet.of(Goal.Flag.MOVE));
    }

    // Whether it reacts to this harm yet: always without an awareness; with one, once it has seen it (or heard a blast)
    // for a person's reaction time.
    private boolean reacts(Entity harm, boolean blast) {
        if (awareness == null) {
            return true;
        }
        if (awareness.reactsTo(harm)) {
            return true;
        }
        if (blast && awareness.hears(harm)) {
            int since = heardSince.computeIfAbsent(harm.getId(), id -> room.workingTick());
            return room.workingTick() - since >= awareness.reactionTicks();
        }
        heardSince.remove(harm.getId());
        return false;
    }

    @Override
    public boolean canUse() {
        wayOut = wayOut();
        return wayOut != null;
    }

    @Override
    public boolean canContinueToUse() {
        return wayOut != null;
    }

    @Override
    public void start() {
        wait = LOOK_AGAIN;
        go();
    }

    @Override
    public void stop() {
        wayOut = null;
        mind.getNavigation().stop();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (--wait <= 0 || mind.getNavigation().isDone()) {
            wait = LOOK_AGAIN;
            Vec3 chosen = wayOut;
            wayOut = wayOut();
            if (wayOut != null && wayOut != chosen) {
                go();
            }
        }
    }

    private void go() {
        if (wayOut != null) {
            mind.getNavigation().moveTo(wayOut.x, wayOut.y, wayOut.z, PhantomBrain.RUN);
        }
    }

    // Where to go to be out of the nearest harm, null when nothing threatens.
    @Nullable
    private Vec3 wayOut() {
        EpitaphPlayerPhantom body = mind.body();
        if (body == null) {
            return null;
        }
        if (wayOut != null && room.workingTick() < stepUntil && !mind.getNavigation().isDone()) {
            // a step out of a drawn bow's line is run to its end
            return wayOut;
        }
        Vec3 at = body.position();
        for (Entity other : room.phantoms()) {
            if (other == body || other.isRemoved()) {
                continue;
            }
            if (other instanceof Creeper creeper && (creeper.getSwellDir() > 0 || creeper.isIgnited())) {
                double blast = (creeper.isPowered() ? 2.0D : 1.0D) * CREEPER_BLAST + BLAST_MARGIN;
                if (creeper.distanceToSqr(body) < blast * blast && reacts(creeper, true)) {
                    return awayFrom(creeper.position(), at, blast);
                }
            } else if (other instanceof PrimedTnt tnt) {
                double blast = TNT_BLAST + BLAST_MARGIN;
                if (tnt.distanceToSqr(body) < blast * blast && reacts(tnt, true)) {
                    return awayFrom(tnt.position(), at, blast);
                }
            } else if (other instanceof FallingBlockEntity block) {
                double dx = at.x - block.getX();
                double dz = at.z - block.getZ();
                if (block.getY() > at.y + 1.0D && dx * dx + dz * dz < 1.0D) {
                    Vec3 aside = dx * dx + dz * dz > 1.0E-4D ? new Vec3(dx, 0.0D, dz).normalize() : body.getLookAngle().multiply(1.0D, 0.0D, 1.0D);
                    return at.add(aside.scale(SIDE_STEP));
                }
            } else if (other instanceof Projectile shot && shot.getOwner() != body
                    && (awareness == null || shot.distanceToSqr(body) <= SEEN_SHOT_RANGE * SEEN_SHOT_RANGE && reacts(shot, false))) {
                Vec3 aside = outOfTheLine(shot, body);
                if (aside != null) {
                    return at.add(aside.scale(SIDE_STEP));
                }
            }
        }
        return awareness == null ? null : outOfADrawnLine(body, at);
    }

    // An archer it sees drawing a bow at it: a person who watches the draw steps across its line as it is about to loose,
    // once a draw, each at his own read of it. Stepping only from the arrow (seen for a reaction, within 8 blocks) left a
    // bow's arrow no time to be dodged (pass 4e).
    @Nullable
    private Vec3 outOfADrawnLine(EpitaphPlayerPhantom body, Vec3 at) {
        int now = room.workingTick();
        for (Entity other : room.phantoms()) {
            if (!(other instanceof LivingEntity archer) || other == body || other.isRemoved() || !archer.isUsingItem()
                    || !(archer.getUseItem().getItem() instanceof BowItem) || !awareness.actsOn(archer) || !aimsAt(archer, body)) {
                continue;
            }
            int drawn = archer.getTicksUsingItem();
            int began = now - drawn;
            Integer stepped = steppedFromDraw.get(archer.getId());
            if (stepped != null && stepped == began) {
                continue;
            }
            int[] read = readOfDraw.get(archer.getId());
            if (read == null || read[0] != began) {
                read = new int[] {began, READ_LATEST + mind.getRandom().nextInt(READ_EARLIEST - READ_LATEST + 1)};
                readOfDraw.put(archer.getId(), read);
            }
            if (drawn < FULL_DRAW_TICKS - read[1]) {
                continue;
            }
            Vec3 line = at.subtract(archer.position()).multiply(1.0D, 0.0D, 1.0D);
            if (line.lengthSqr() < 1.0E-4D) {
                continue;
            }
            Vec3 across = new Vec3(-line.z, 0.0D, line.x).normalize();
            // on to the side it already moves to; standing, to either
            double moving = body.getDeltaMovement().dot(across);
            if (Math.abs(moving) < 0.02D ? mind.getRandom().nextBoolean() : moving < 0.0D) {
                across = across.scale(-1.0D);
            }
            Vec3 to = at.add(across.scale(DRAW_STEP));
            if (mind.getNavigation().createPath(to.x, to.y, to.z, 0) == null) {
                to = at.subtract(across.scale(DRAW_STEP));
            }
            steppedFromDraw.put(archer.getId(), began);
            stepUntil = now + Math.max(0, FULL_DRAW_TICKS - drawn) + AFTER_LOOSE_TICKS;
            return to;
        }
        return null;
    }

    // Whether that archer aims at this body: a creature set on it, anyone whose look runs along the line to it.
    private static boolean aimsAt(LivingEntity archer, EpitaphPlayerPhantom body) {
        if (archer instanceof Mob mob && mob.getTarget() == body) {
            return true;
        }
        Vec3 toward = body.getBoundingBox().getCenter().subtract(archer.getEyePosition());
        return toward.lengthSqr() > 1.0E-4D && archer.getViewVector(1.0F).dot(toward.normalize()) >= AIMED_COS;
    }

    // A run away from a blast is run to its end: a new place every few ticks would turn the mind about on the spot. Of the
    // places it finds, the nearest that is out of the blast; if none is, the farthest from it; else straight away.
    private Vec3 awayFrom(Vec3 harm, Vec3 at, double blast) {
        if (wayOut != null && !mind.getNavigation().isDone() && wayOut.distanceToSqr(harm) > at.distanceToSqr(harm)) {
            return wayOut;
        }
        Vec3 best = null;
        for (int tried = 0; tried < WAYS_TRIED; tried++) {
            Vec3 found = DefaultRandomPos.getPosAway(mind, 12, 5, harm);
            if (found != null && (best == null || better(found, best, harm, at, blast))) {
                best = found;
            }
        }
        if (best != null && best.distanceToSqr(harm) > at.distanceToSqr(harm)) {
            return best;
        }
        Vec3 away = at.subtract(harm).multiply(1.0D, 0.0D, 1.0D);
        away = away.lengthSqr() > 1.0E-4D ? away.normalize() : mind.body().getLookAngle().multiply(-1.0D, 0.0D, -1.0D);
        return at.add(away.scale(blast));
    }

    private static boolean better(Vec3 found, Vec3 than, Vec3 harm, Vec3 at, double blast) {
        boolean out = found.distanceToSqr(harm) >= blast * blast;
        if (out != than.distanceToSqr(harm) >= blast * blast) {
            return out;
        }
        return out ? found.distanceToSqr(at) < than.distanceToSqr(at) : found.distanceToSqr(harm) > than.distanceToSqr(harm);
    }

    // The side to step to when this shot, flown on as it flies (it slows a little and falls), is going to pass through
    // the body; null when it is not.
    @Nullable
    private static Vec3 outOfTheLine(Projectile shot, EpitaphPlayerPhantom body) {
        Vec3 speed = shot.getDeltaMovement();
        if (speed.lengthSqr() < 0.01D) {
            return null;
        }
        double beside = SHOT_NEAR - body.getBbWidth() / 2.0D;
        AABB near = body.getBoundingBox().inflate(beside, 0.3D, beside);
        Vec3 from = shot.position();
        double fall = shot.getGravity();
        for (int tick = 0; tick < SHOT_TICKS; tick++) {
            Vec3 to = from.add(speed);
            Vec3 met = near.contains(from) ? from : near.clip(from, to).orElse(null);
            if (met != null) {
                // Across its flight, to the side the body already is; dead on, to the left of the shot.
                Vec3 across = new Vec3(-speed.z, 0.0D, speed.x);
                if (across.lengthSqr() < 1.0E-8D) {
                    // It comes straight down: any side will do.
                    across = body.getLookAngle().multiply(1.0D, 0.0D, 1.0D);
                }
                if (across.lengthSqr() < 1.0E-8D) {
                    return null;
                }
                across = across.normalize();
                double side = body.getBoundingBox().getCenter().subtract(from).dot(across);
                return side < -1.0E-3D ? across.scale(-1.0D) : across;
            }
            from = to;
            speed = speed.scale(SHOT_DRAG).add(0.0D, -fall, 0.0D);
        }
        return null;
    }
}
