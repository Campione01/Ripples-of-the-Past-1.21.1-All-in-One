package rotp.addons.anubis.strike;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.core.api.entity.TargetContacts;

/**
 * Whom a blade comes through on its way: lines from the eye to the tip, spread over the arc around where the body looks. A
 * being further round a corner is met as soon as one of them gets to it.
 */
final class Sweep {
    /** Half the breadth of what the blade cuts beside its line, and half the height. */
    private static final double HALF_BREADTH_BLOCKS = 0.3;
    private static final double HALF_HEIGHT_BLOCKS = 0.5;
    /** Between two lines at the tip; narrower than the narrowest body with the blade's own breadth. */
    private static final double BETWEEN_LINES_BLOCKS = 0.6;

    /**
     * @param contact what the blade touches: the body, or one limb of it
     * @param at where it touches it
     * @param aimedAt whether the crosshair lies on it, with nothing before it that would stop the blade
     */
    record Met(Entity contact, Entity body, Vec3 at, double blocksAway, boolean aimedAt) {}

    private Sweep() {}

    /** One entry for each being, the nearest first. */
    static List<Met> of(LivingEntity body, double reachBlocks, float arcDegrees, boolean passesMatter, Predicate<Entity> mayMeet) {
        Vec3 eye = body.getEyePosition();
        List<Vec3> lines = lines(body, reachBlocks, arcDegrees);
        AABB around = new AABB(eye, eye).inflate(reachBlocks);
        Map<Entity, Met> met = new HashMap<>();
        for (Entity contact : TargetContacts.candidates(body.level(), body, around, null)) {
            if (contact.isMultipartEntity() && !contact.isPickable() || !mayMeet.test(contact)) {
                continue;
            }
            Vec3 at = touch(body, eye, lines, contact, reachBlocks, passesMatter);
            if (at != null) {
                Entity owner = TargetContacts.owner(contact);
                boolean aimedAt = aimedAt(body, eye, lines.getFirst(), contact, reachBlocks, passesMatter);
                met.merge(owner, new Met(contact, owner, at, eye.distanceTo(at), aimedAt), Sweep::better);
            }
        }
        return met.values().stream().sorted(Comparator.comparingDouble(Met::blocksAway)).toList();
    }

    /** A creature looks with its head, and its body turns after it. */
    static Vec3 look(LivingEntity body) {
        return body instanceof Mob ? body.getViewVector(1) : body.getLookAngle();
    }

    /** Of two limbs the one the crosshair lies on, else the nearer one. */
    private static Met better(Met one, Met other) {
        if (one.aimedAt() != other.aimedAt()) {
            return one.aimedAt() ? one : other;
        }
        return other.blocksAway() < one.blocksAway() ? other : one;
    }

    /** Directions, the middle one first and then alternately to both sides. */
    private static List<Vec3> lines(LivingEntity body, double reachBlocks, float arcDegrees) {
        Vec3 ahead = look(body);
        Vec3 aside = ahead.cross(body.getUpVector(1)).normalize();
        double halfArc = Math.toRadians(arcDegrees) / 2;
        int toEachSide = Mth.ceil(halfArc * reachBlocks / BETWEEN_LINES_BLOCKS);
        List<Vec3> lines = new ArrayList<>();
        lines.add(ahead);
        for (int step = 1; step <= toEachSide; step++) {
            double angle = halfArc * step / toEachSide;
            for (double turned : new double[] {angle, -angle}) {
                lines.add(ahead.scale(Math.cos(turned)).add(aside.scale(Math.sin(turned))));
            }
        }
        return lines;
    }

    @Nullable
    private static Vec3 touch(LivingEntity body, Vec3 eye, List<Vec3> lines, Entity contact, double reachBlocks, boolean passesMatter) {
        AABB skin = contact.getBoundingBox();
        AABB cut = skin.inflate(HALF_BREADTH_BLOCKS, HALF_HEIGHT_BLOCKS, HALF_BREADTH_BLOCKS);
        for (Vec3 line : lines) {
            Vec3 entry = entry(cut, eye, line, reachBlocks + HALF_HEIGHT_BLOCKS);
            Vec3 at = entry == null ? null : nearest(skin, entry);
            if (at != null && eye.distanceTo(at) <= reachBlocks && Matter.lets(body, eye, at, passesMatter)) {
                return at;
            }
        }
        return null;
    }

    private static boolean aimedAt(LivingEntity body, Vec3 eye, Vec3 ahead, Entity contact, double reachBlocks, boolean passesMatter) {
        Vec3 entry = entry(contact.getBoundingBox().inflate(contact.getPickRadius()), eye, ahead, reachBlocks);
        return entry != null && Matter.lets(body, eye, entry, passesMatter);
    }

    /** Where a line enters the box. One that begins inside meets it at once, unless it leads away from its middle. */
    @Nullable
    private static Vec3 entry(AABB box, Vec3 eye, Vec3 line, double length) {
        if (box.contains(eye)) {
            return line.dot(box.getCenter().subtract(eye)) >= 0 ? eye : null;
        }
        return box.clip(eye, eye.add(line.scale(length))).orElse(null);
    }

    private static Vec3 nearest(AABB box, Vec3 to) {
        return new Vec3(Mth.clamp(to.x, box.minX, box.maxX), Mth.clamp(to.y, box.minY, box.maxY), Mth.clamp(to.z, box.minZ, box.maxZ));
    }
}
