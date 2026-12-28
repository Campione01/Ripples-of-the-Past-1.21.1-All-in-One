package rotp.addons.twoh.overwrite;

import java.util.Arrays;
import java.util.Comparator;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohRaycast;
import rotp.addons.twoh.net.OverwriteWire.CrosshairKind;
import rotp.addons.twoh.net.TouchPress;
import rotp.core.api.entity.TargetContacts;
import rotp.core.impl.stands._entitybase.StandMeleeReach;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** Shared geometry for the overwrite hint and the server's object target lock. */
public final class OverwriteReach {
    /**
     * So far beyond the reach the server still takes what stood before the fist on the presser's own screen: on a slow line
     * both have moved on before his press arrives.
     */
    public static final double SLOW_LINE_BLOCKS = 1.5;
    private static final double RAY_LENGTH = 32.0;
    private static final double ENTITY_TIE = 0.001;
    /** In blocks: how far beside a thing the crosshair may be. For the fist only beside a small one. */
    private static final float ENTITY_INFLATION = 0.25F;
    /** In blocks: the longest side of a small thing. A dropped item, an arrow and an orb are small, a frame is not. */
    private static final double SMALL_THING_BLOCKS = 0.6;
    private static final double CORNER = 0.95;
    private static final TagKey<EntityType<?>> IMMUNE =
            TagKey.create(Registries.ENTITY_TYPE, TheWorldOverHeavenAddon.id("overwrite/immune"));
    private static final ResourceLocation BLACK_HOLE = TheWorldOverHeavenAddon.id("black_hole");

    private OverwriteReach() {}

    public record Target(CrosshairKind kind, ResourceLocation type, @Nullable BlockPos position,
            @Nullable Direction face, @Nullable UUID entity, Vec3 hit, double distance) {}

    /** Includes hits past the reach limit so the preview can show their distance. */
    public static @Nullable Target pick(Level level, Entity caster, @Nullable StandEntity stand, float partialTick) {
        return pick(level, caster, stand, partialTick, null);
    }

    /**
     * What a fist meets, on either side, near or not: the nearest body or object on the same ray. A small thing just beside
     * the ray is met as well, when on it there is nobody and nothing for the fist but a block farther off.
     */
    public static @Nullable Target contact(Level level, LivingEntity caster, StandEntity stand) {
        return pick(level, caster, stand, 1, caster);
    }

    /** @param striker whose fist it is that looks for something to meet; null for the page, which passes over the living */
    private static @Nullable Target pick(Level level, Entity caster, @Nullable StandEntity stand, float partialTick,
            @Nullable LivingEntity striker) {
        if (stand == null || stand.isRemoved() || stand.level() != level) {
            return null;
        }
        boolean contact = striker != null;
        Entity eye = stand.isManuallyControlled() ? stand : caster;
        Vec3 from = eye.getEyePosition(partialTick);
        Vec3 to = from.add(eye.getViewVector(partialTick).normalize().scale(RAY_LENGTH));
        var terrain = TwohRaycast.loadedBlocks(level);
        var hit = terrain.clip(new ClipContext(from, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.ANY, eye));
        boolean terrainHit = hit.getType() == HitResult.Type.BLOCK;
        double free = terrainHit ? from.distanceTo(hit.getLocation()) + ENTITY_TIE : Double.POSITIVE_INFINITY;
        Predicate<Entity> candidates = candidate -> !surroundsParts(candidate)
                && TargetContacts.owner(candidate) != stand && rayCandidate(TargetContacts.owner(candidate), caster, contact);
        var entityHit = before(free, from, TwohRaycast.clipEntities(level, eye, from, to, candidates,
                contact ? 0 : ENTITY_INFLATION));
        if (contact && (entityHit == null || !withinFist(striker, stand, TargetContacts.owner(entityHit.getEntity()),
                target(stand, entityHit)))) {
            var beside = before(entityHit == null ? free : from.distanceTo(entityHit.getLocation()), from,
                    TwohRaycast.clipEntities(level, eye, from, to, candidates.and(OverwriteReach::isSmallThing),
                            ENTITY_INFLATION));
            if (beside != null && reaches(stand, beside.getEntity().getBoundingBox(), objectReach())) {
                entityHit = new EntityHitResult(beside.getEntity(),
                        nearest(beside.getEntity().getBoundingBox(), beside.getLocation()));
            }
        }
        if (entityHit != null) {
            return contact || isObject(TargetContacts.owner(entityHit.getEntity())) ? target(stand, entityHit) : null;
        }
        if (!terrainHit) {
            return null;
        }

        // Both fluid and outline hits are represented by BlockHitResult.
        var outline = terrain.clip(new ClipContext(from, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, eye));
        boolean fluid = outline.getType() != HitResult.Type.BLOCK
                || from.distanceToSqr(hit.getLocation()) < from.distanceToSqr(outline.getLocation());
        BlockPos position = hit.getBlockPos();
        ResourceLocation id = fluid ? BuiltInRegistries.FLUID.getKey(terrain.getFluidState(position).getType())
                : BuiltInRegistries.BLOCK.getKey(terrain.getBlockState(position).getBlock());
        return new Target(fluid ? CrosshairKind.FLUID : CrosshairKind.BLOCK, id, position, hit.getDirection(),
                null, hit.getLocation(), distance(stand.getBoundingBox(), new AABB(position)));
    }

    private static @Nullable EntityHitResult before(double limit, Vec3 from, @Nullable EntityHitResult hit) {
        return hit == null || from.distanceTo(hit.getLocation()) > limit ? null : hit;
    }

    private static Target target(StandEntity stand, EntityHitResult hit) {
        Entity body = TargetContacts.owner(hit.getEntity());
        return new Target(CrosshairKind.ENTITY, BuiltInRegistries.ENTITY_TYPE.getKey(body.getType()), null, null,
                body.getUUID(), hit.getLocation(), distance(stand.getBoundingBox(), hit.getEntity().getBoundingBox()));
    }

    private static boolean isSmallThing(Entity entity) {
        var box = entity.getBoundingBox();
        return isObject(TargetContacts.owner(entity))
                && Math.max(box.getYsize(), Math.max(box.getXsize(), box.getZsize())) <= SMALL_THING_BLOCKS;
    }

    /**
     * What stood before the Stand's fist on his own screen as he pressed, measured here and now. It counts wherever he looks
     * by now, up to {@link #SLOW_LINE_BLOCKS} beyond the reach and with a clear line. Server.
     *
     * @return null when it is gone, too far or hidden, or when it is nothing that a fist meets
     */
    public static @Nullable Target named(ServerPlayer caster, StandEntity stand, TouchPress.Met met) {
        var level = caster.serverLevel();
        if (stand.isRemoved() || stand.level() != level) {
            return null;
        }
        double limit = objectReach() + SLOW_LINE_BLOCKS;
        if (met.entity() != null) {
            Entity entity = level.getEntity(met.entity());
            if (entity == null || entity == stand || !rayCandidate(entity, caster, true)) {
                return null;
            }
            AABB box = boxNearest(entity, met.point());
            boolean reached = entity instanceof LivingEntity body && !isObject(body)
                    ? reachesBody(caster, stand, body, SLOW_LINE_BLOCKS) : reaches(stand, box, limit);
            return !reached ? null : new Target(CrosshairKind.ENTITY, BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()),
                    null, null, entity.getUUID(), nearest(box, met.point()), distance(stand.getBoundingBox(), box));
        }
        BlockPos position = met.position();
        var box = new AABB(position);
        if (!reaches(stand, box, limit) || !level.isLoaded(position)) {
            return null;
        }
        var state = level.getBlockState(position);
        boolean fluid = met.kind() == CrosshairKind.FLUID;
        if (fluid ? state.getFluidState().isEmpty()
                : state.getShape(level, position, CollisionContext.of(caster)).isEmpty()) {
            return null;
        }
        return new Target(met.kind(), fluid ? BuiltInRegistries.FLUID.getKey(state.getFluidState().getType())
                : BuiltInRegistries.BLOCK.getKey(state.getBlock()), position, met.face(), null, nearest(box, met.point()),
                distance(stand.getBoundingBox(), box));
    }

    /** In blocks: the reach of blocks, items, projectiles and other objects. */
    public static double objectReach() {
        return TwohConfig.value(TwohConfig.OVERWRITE_OBJECT_REACH);
    }

    /** Whether the Stand's fist gets as far as a living one: within its own reach, and nothing in between. */
    public static boolean reachesBody(LivingEntity caster, StandEntity stand, LivingEntity body) {
        return reachesBody(caster, stand, body, 0);
    }

    /** @param beyond so many blocks more than the reach: {@link #SLOW_LINE_BLOCKS} once the fist has met the body */
    public static boolean reachesBody(LivingEntity caster, StandEntity stand, LivingEntity body, double beyond) {
        double reach = StandMeleeReach.baseReach(stand, caster) + beyond;
        return body.isAlive() && body.level() == caster.level()
                && distanceToSqr(body, stand.getEyePosition()) <= reach * reach && stand.hasLineOfSight(body);
    }

    /**
     * Whether the fist gets as far as what it would meet, on either side: a living one as {@link #reachesBody} says,
     * anything else, an armour stand too, by the reach for things.
     *
     * @param entity what the hit names, null for a block or a fluid
     */
    public static boolean withinFist(LivingEntity caster, StandEntity stand, @Nullable Entity entity, Target hit) {
        return entity instanceof LivingEntity body && !isObject(body) ? reachesBody(caster, stand, body)
                : hit.distance() <= objectReach();
    }

    /**
     * Whose facts a touch of this is about, on either side. What is done to a Stand is done to its user; a Stand whose user
     * is not to be seen from here, as an automatic one sent far off, is touched itself, and so is anything else.
     */
    public static Entity whoIsTouched(Player by, Entity touched) {
        return touched instanceof StandEntity stand && stand.getUser() instanceof LivingEntity user && isShownTo(by, user)
                ? user : touched;
    }

    /** A client knows a Stand's user only while it has them; the server goes by the same distance. */
    private static boolean isShownTo(Player viewer, Entity other) {
        if (!(viewer instanceof ServerPlayer player)) {
            return true;
        }
        int chunks = Math.min(other.getType().clientTrackingRange(),
                Math.min(player.requestedViewDistance(), player.server.getPlayerList().getViewDistance()));
        return other.level() == player.level()
                && other.position().closerThan(player.position(), SectionPos.sectionToBlockCoord(chunks));
    }

    /**
     * The one reach of blocks, items, projectiles and other objects, for writing and undoing: near enough to the Stand's
     * box, with a clear line from the Stand or from its user.
     */
    public static boolean reaches(StandEntity stand, AABB target, double limit) {
        if (distance(stand.getBoundingBox(), target) > limit) return false;
        var user = stand.getUser();
        return clearLine(stand, target) || user != null && user.level() == stand.level() && clearLine(user, target);
    }

    private static boolean clearLine(Entity viewer, AABB target) {
        Vec3 eye = viewer.getEyePosition();
        // A low wall collides up to the top of its block, above what the crosshair meets; grass is met and does not collide.
        return visiblePoints(eye, target).anyMatch(point -> clear(viewer, eye, point, target, ClipContext.Block.COLLIDER)
                || clear(viewer, eye, point, target, ClipContext.Block.OUTLINE));
    }

    private static boolean clear(Entity viewer, Vec3 eye, Vec3 point, AABB target, ClipContext.Block shape) {
        var hit = TwohRaycast.loadedBlocks(viewer.level())
                .clip(new ClipContext(eye, point, shape, ClipContext.Fluid.NONE, viewer));
        return hit.getType() == HitResult.Type.MISS || target.contains(Vec3.atCenterOf(hit.getBlockPos()));
    }

    private static Vec3 nearest(AABB box, Vec3 point) {
        return new Vec3(Math.clamp(point.x, box.minX, box.maxX), Math.clamp(point.y, box.minY, box.maxY),
                Math.clamp(point.z, box.minZ, box.maxZ));
    }

    private static Stream<Vec3> visiblePoints(Vec3 eye, AABB box) {
        Vec3 centre = box.getCenter();
        var half = new Vec3(box.getXsize(), box.getYsize(), box.getZsize()).scale(0.5);
        var faces = Direction.stream().map(side -> centre.add(half.multiply(Vec3.atLowerCornerOf(side.getNormal()))));
        var corners = IntStream.range(0, 8).mapToObj(corner -> centre.add(half.scale(CORNER).multiply(
                (corner & 1) * 2 - 1, (corner >> 1 & 1) * 2 - 1, (corner >> 2) * 2 - 1)));
        return Stream.of(Stream.of(centre, nearest(box, eye)), faces, corners).flatMap(points -> points);
    }

    /** A dragon's own box only holds its parts together: nothing can be hit in between. */
    public static boolean surroundsParts(Entity target) {
        return target.isMultipartEntity() && !target.isPickable();
    }

    /** Squared distance in blocks from a point to what can be hit of the body. */
    public static double distanceToSqr(Entity body, Vec3 from) {
        return boxNearest(body, from).distanceToSqr(from);
    }

    private static AABB boxNearest(Entity body, Vec3 point) {
        var parts = surroundsParts(body) ? body.getParts() : null;
        return parts == null || parts.length == 0 ? body.getBoundingBox() : Arrays.stream(parts).map(Entity::getBoundingBox)
                .min(Comparator.comparingDouble(box -> box.distanceToSqr(point))).orElseThrow();
    }

    private static boolean rayCandidate(Entity target, Entity caster, boolean contact) {
        return target != caster && (contact ? target.isAlive() : !(target instanceof StandEntity)) && !target.isSpectator()
                && !target.getType().is(IMMUNE) && !BLACK_HOLE.equals(BuiltInRegistries.ENTITY_TYPE.getKey(target.getType()));
    }

    public static boolean isObject(Entity target) {
        return !(target instanceof LivingEntity body) || OverwriteEntityCatalogue.isPuppet(body);
    }

    public static double distance(AABB first, AABB second) {
        double x = gap(first.minX, first.maxX, second.minX, second.maxX);
        double y = gap(first.minY, first.maxY, second.minY, second.maxY);
        double z = gap(first.minZ, first.maxZ, second.minZ, second.maxZ);
        return Math.sqrt(x * x + y * y + z * z);
    }

    private static double gap(double firstMin, double firstMax, double secondMin, double secondMax) {
        return Math.max(0, Math.max(firstMin - secondMax, secondMin - firstMax));
    }
}
