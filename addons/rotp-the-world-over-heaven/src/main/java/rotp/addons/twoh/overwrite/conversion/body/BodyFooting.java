package rotp.addons.twoh.overwrite.conversion.body;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * Standing on a walking block, running against it and being taken along by it. Every body is moved by the side that decides where
 * it is: a player's own client, the server for all others. The server never holds a player up at a body itself, because he sees it
 * later than it is there; it only asks whether it was there lately. Lengths in blocks.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class BodyFooting {
    /** Two boxes that only touch differ by the last digits of their numbers. */
    private static final double TOUCHING = 1e-3;
    /** How far beside its way a player may have seen a body that his client drew between two of its places. */
    private static final double SEEN_BESIDE = 0.1;
    private static final double AROUND = 0.6;
    /** At each side a cell is wider than the body that settles in it by at most this. */
    private static final double WIDER_IN_WORLD = (1 - BodyShape.WIDEST) / 2 + BodyRest.IN_THE_MIDDLE + TOUCHING;
    /** Whoever is farther away after one tick has not walked there. */
    private static final double LONGEST_WALK = 4;
    private static final double PUSH_PER_TICK = 0.3;

    private BodyFooting() {}

    /** The game has just settled whether this entity is on the ground, and on which block of the world. */
    public static void stand(Entity entity, boolean onGround) {
        BodyGuest guest = (BodyGuest) entity;
        Ride ride = guest.twoh$ride();
        List<WalkingBody> bodies = Walkers.in(entity.level());
        if (bodies.isEmpty() && ride == null || entity instanceof ServerPlayer) return;
        WalkingBody under = onGround && entity.mainSupportingBlockPos.isEmpty() ? under(entity, bodies) : null;
        if (under == null) guest.twoh$ride(null);
        else if (ride == null || ride.body != under) {
            guest.twoh$ride(new Ride(under));
            under.riders.add(entity);
        }
    }

    @Nullable
    private static WalkingBody under(Entity entity, List<WalkingBody> bodies) {
        AABB feet = entity.getBoundingBox();
        return bodies.stream().filter(body -> body.being != entity && body.holdsOthersUp())
                .filter(body -> {
                    AABB box = body.box();
                    return Math.abs(box.maxY - feet.minY) < TOUCHING && box.minX < feet.maxX && box.maxX > feet.minX
                            && box.minZ < feet.maxZ && box.maxZ > feet.minZ;
                })
                .min(Comparator.comparingDouble(body -> body.being.distanceToSqr(entity))).orElse(null);
    }

    /** The walking block this player stands on as he sees it, or null. Server side. */
    @Nullable
    public static WalkingBody seenUnder(ServerPlayer player) {
        List<WalkingBody> bodies = Walkers.in(player.level());
        if (bodies.isEmpty() || player.mainSupportingBlockPos.isPresent()) return null;
        AABB feet = player.getBoundingBox();
        return bodies.stream().filter(body -> body.being != player && body.holdsOthersUp() && body.carriedLately(feet, SEEN_BESIDE))
                .min(Comparator.comparingDouble(body -> body.being.distanceToSqr(player))).orElse(null);
    }

    /** Whether a walking block holds this one or stands beside it, as it sees it: then it does not hang in empty air. Server side. */
    public static boolean isBeside(Entity entity) {
        List<WalkingBody> bodies = Walkers.in(entity.level());
        if (bodies.isEmpty()) return false;
        AABB box = entity.getBoundingBox();
        return bodies.stream()
                .anyMatch(body -> body.being != entity && body.holdsOthersUp() && body.touchedLately(box, AROUND));
    }

    /** The walking block this entity stands on, or null. Both sides. */
    @Nullable
    public static WalkingBody carrier(Entity entity) {
        if (entity instanceof ServerPlayer player) return seenUnder(player);
        Ride ride = ((BodyGuest) entity).twoh$ride();
        return ride == null ? null : ride.body;
    }

    /** What it stands on: the block it is told, or the walking one. */
    public static BlockState under(Entity entity, BlockState block) {
        WalkingBody body = carrier(entity);
        return body == null ? block : body.block();
    }

    /** What the walking block under this entity does with whoever lands or stands on it, asked of it at that place. */
    public static void onItsBlock(WalkingBody body, Entity entity, BlockPos pos, Runnable deed) {
        BodyCell.act(body, pos, entity, deed);
    }

    /**
     * The server's own step of a player knows nothing of the walking block he stands on. He must not fall through it meanwhile,
     * nor be one who falls afterwards.
     */
    public static void step(ServerPlayer player, WalkingBody body, Runnable step) {
        Vec3 pace = player.getDeltaMovement();
        if (pace.y < 0) player.setDeltaMovement(pace.x, 0, pace.z);
        step.run();
        if (!body.holdsOthersUp() || player.isRemoved() || player.level() != body.being.level()) return;
        player.setOnGround(true);
        BlockPos pos = player.getOnPosLegacy();
        onItsBlock(body, player, pos, () -> body.block().getBlock().stepOn(player.level(), pos, body.block(), player));
    }

    /** Whether the one passes through the other because that is a walking block, although it is one that holds others up. */
    public static boolean passes(Entity mover, Entity other) {
        WalkingBody body = Walkers.bodyOf(other);
        if (body == null) return false;
        AABB mine = mover.getBoundingBox();
        AABB its = other.getBoundingBox();
        return mover instanceof ServerPlayer || !body.holdsOthersUp()
                // Nobody is held fast by a body that has come over him.
                || mine.deflate(TOUCHING).intersects(its)
                // And no body by one that stands on it.
                || Walkers.bodyOf(mover) != null && its.minY > mine.maxY - TOUCHING;
    }

    @SubscribeEvent
    public static void onTick(EntityTickEvent.Pre event) {
        if (((BodyGuest) event.getEntity()).twoh$ride() != null) follow(event.getEntity(), 0);
    }

    static void takeAlong(WalkingBody body) {
        for (Entity rider : List.copyOf(body.riders)) {
            Ride ride = ((BodyGuest) rider).twoh$ride();
            if (rider.isRemoved() || ride == null || ride.body != body) body.riders.remove(rider);
            else follow(rider, 0);
        }
    }

    /** @param below how many ride on one another down to this one */
    private static void follow(Entity rider, int below) {
        BodyGuest guest = (BodyGuest) rider;
        Ride ride = guest.twoh$ride();
        if (ride == null) return;
        Entity carrier = ride.body.being;
        // It may stand on another one that has walked on.
        if (below < Walkers.in(rider.level()).size()) follow(carrier, below + 1);
        Vec3 now = ride.body.footing();
        Vec3 way = now.subtract(ride.at);
        if (!ride.body.isThere() || carrier.level() != rider.level() || rider.noPhysics || rider.isPassenger()
                || way.lengthSqr() > LONGEST_WALK * LONGEST_WALK) {
            guest.twoh$ride(null);
            return;
        }
        ride.at = now;
        if (way.lengthSqr() > 0 && isMovedHere(rider)) {
            rider.setPos(rider.position().add(free(rider, way)));
        }
    }

    /** A client finds a ride only for those it moves itself, his own player and the things that lie or drive about. */
    private static boolean isMovedHere(Entity entity) {
        return entity.level().isClientSide || !(entity instanceof ServerPlayer) && entity.isControlledByLocalInstance();
    }

    /** As much of this way as no wall and no other body stands in. */
    private static Vec3 free(Entity entity, Vec3 way) {
        Level level = entity.level();
        AABB box = entity.getBoundingBox();
        return Entity.collideBoundingBox(entity, way, box, level, level.getEntityCollisions(entity, box.expandTowards(way)));
    }

    /** The room this entity takes up, without what the block of a body that it leans against may take of that. */
    public static AABB withoutLeaning(Entity entity) {
        return entity.getBoundingBox().deflate(WIDER_IN_WORLD, 0, WIDER_IN_WORLD);
    }

    /** Whom it walks into it pushes aside, and whoever leans against it makes room for the whole block of the world it becomes. */
    static void pushAside(WalkingBody body) {
        if (body.holdsOthersUp()) pushAside(body, body.box());
        else if (body.hasJustSettled()) body.boxesInWorld().forEach(box -> pushAside(body, box));
    }

    /** The shortest way that is wholly free. Where none is the block stays in him, and he can walk out. */
    private static void pushAside(WalkingBody body, AABB box) {
        for (Entity other : body.being.level().getEntities(body.being, box, EntitySelector.pushableBy(body.being))) {
            AABB its = other.getBoundingBox();
            if (other instanceof StandEntity || WalkingForms.of(other) != null || other.noPhysics || other.isPassenger()
                    || !isMovedHere(other) || !its.deflate(TOUCHING).intersects(box)) continue;
            Stream.of(new Vec3(box.maxX - its.minX, 0, 0), new Vec3(box.minX - its.maxX, 0, 0), new Vec3(0, box.maxY - its.minY, 0),
                    new Vec3(0, 0, box.maxZ - its.minZ), new Vec3(0, 0, box.minZ - its.maxZ))
                    .sorted(Comparator.comparingDouble(Vec3::lengthSqr))
                    .filter(way -> free(other, way).distanceToSqr(way) < TOUCHING * TOUCHING).findFirst()
                    .ifPresent(way -> other.setPos(other.position().add(
                            way.scale(Math.min(1, PUSH_PER_TICK / way.length())))));
        }
    }
}
