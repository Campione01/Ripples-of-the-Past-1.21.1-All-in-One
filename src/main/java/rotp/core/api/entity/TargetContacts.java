package rotp.core.api.entity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.PartEntity;

/** Shared target queries. Filters receive the physical contact first and its body second. */
public final class TargetContacts {
    private TargetContacts() {}

    /** The multipart parent, never the projectile shooter or a Stand's user. */
    public static Entity owner(Entity contact) {
        return contact instanceof PartEntity<?> part ? part.getParent() : contact;
    }

    /** Resolve a synced contact by its original id; parts are outside the normal entity lookup. */
    @Nullable
    public static Entity byId(Level level, int id) {
        Entity entity = level.getEntity(id);
        if (entity != null) return entity;
        for (PartEntity<?> part : level.getPartEntities()) {
            if (part.getId() == id && !part.isRemoved() && !part.getParent().isRemoved()
                    && level.getEntity(part.getParent().getId()) == part.getParent()) {
                return part;
            }
        }
        return null;
    }

    /**
     * Mutable broad-phase list for attacks with custom geometry. Level already includes intersecting
     * parts. Add bodies whose position section the normal search missed, without extending the box.
     */
    public static List<Entity> candidates(Level level, @Nullable Entity except, AABB box,
            @Nullable Predicate<Entity> filter) {
        List<Entity> targets = level.getEntities(except, box, e -> !e.isRemoved() && !owner(e).isRemoved()
                && (except == null || owner(e) != owner(except)) && (filter == null || filter.test(e)));
        for (PartEntity<?> part : level.getPartEntities()) {
            Entity body = part.getParent();
            if ((except == null || body != owner(except)) && !body.isRemoved()
                    && body.getBoundingBox().intersects(box) && !targets.contains(body)
                    && (filter == null || filter.test(body))) {
                targets.add(body);
            }
        }
        OversizedTargets.collect(level, box, body -> {
            if (body != except && !body.isRemoved() && !targets.contains(body) && (filter == null || filter.test(body))) {
                targets.add(body);
            }
        });
        return targets;
    }

    /** Body-only effects: a limb outside the body cannot bring it into the area. */
    public static List<TargetContact> ownerIntersects(Level level, AABB box, Vec3 origin, Predicate<Entity> eligible) {
        List<TargetContact> result = new ArrayList<>();
        for (Entity body : candidates(level, null, box, e -> !(e instanceof PartEntity<?>) && eligible.test(e))) {
            result.add(closest(body, body, origin, body.getBoundingBox().intersect(box)));
        }
        return result;
    }

    /** One closest eligible contact per owner in the given attack volume. */
    public static List<TargetContact> partContacts(Level level, AABB box, Vec3 origin,
            BiPredicate<Entity, Entity> eligible) {
        return select(candidates(level, null, box, null), box, origin, eligible);
    }

    /** For a list already filtered by an event, never re-add a contact the event removed. */
    public static List<TargetContact> partContacts(Collection<Entity> candidates, Vec3 origin,
            BiPredicate<Entity, Entity> eligible) {
        return select(candidates, null, origin, eligible);
    }

    private static List<TargetContact> select(Collection<Entity> candidates, @Nullable AABB box, Vec3 origin,
            BiPredicate<Entity, Entity> eligible) {
        Map<Entity, TargetContact> hits = new LinkedHashMap<>();
        for (Entity entity : candidates) {
            Entity body = owner(entity);
            if (entity.isMultipartEntity() && !entity.isPickable() || !eligible.test(entity, body)) continue;
            AABB bounds = entity.getBoundingBox();
            TargetContact hit = closest(entity, body, origin, box == null ? bounds : bounds.intersect(box));
            hits.merge(body, hit, (first, next) -> next.distanceSq() < first.distanceSq() ? next : first);
        }
        return List.copyOf(hits.values());
    }

    private static TargetContact closest(Entity entity, Entity body, Vec3 origin, AABB bounds) {
        Vec3 point = new Vec3(Mth.clamp(origin.x, bounds.minX, bounds.maxX),
                Mth.clamp(origin.y, bounds.minY, bounds.maxY), Mth.clamp(origin.z, bounds.minZ, bounds.maxZ));
        return new TargetContact(entity, body, point, origin.distanceToSqr(point));
    }

    /** Nearest contact along a segment. The caller clips the segment at blocking terrain before querying. */
    public static Optional<TargetContact> nearestRay(Level level, @Nullable Entity except, Vec3 from, Vec3 to,
            AABB search, double padding, BiPredicate<Entity, Entity> eligible) {
        return trace(level, except, from, to, search, padding, eligible, false);
    }

    /**
     * ProjectileUtil's entry-face trace. Ordinary boxes already surrounding the muzzle (notably
     * the shooter's Stand) do not intercept the shot. A step inside a multipart limb still hits it.
     * The caller supplies the projectile's collision filter.
     */
    public static Optional<TargetContact> projectileRay(Level level, @Nullable Entity except, Vec3 from, Vec3 to,
            AABB search, double padding, BiPredicate<Entity, Entity> eligible) {
        return trace(level, except, from, to, search, padding, eligible, true);
    }

    private static Optional<TargetContact> trace(Level level, @Nullable Entity except, Vec3 from, Vec3 to,
            AABB search, double padding, BiPredicate<Entity, Entity> eligible, boolean projectile) {
        TargetContact best = null;
        for (Entity entity : candidates(level, except, search, null)) {
            Entity body = owner(entity);
            boolean entryOnly = projectile && entity == body && !body.isMultipartEntity();
            if ((!entryOnly && !entity.isPickable()) || !eligible.test(entity, body)) continue;
            AABB bounds = entity.getBoundingBox().inflate(padding);
            Vec3 point = !entryOnly && bounds.contains(from) ? from : bounds.clip(from, to).orElse(null);
            if (point == null) continue;
            double distance = from.distanceToSqr(point);
            if (best == null || distance < best.distanceSq()) best = new TargetContact(entity, body, point, distance);
        }
        return Optional.ofNullable(best);
    }
}
