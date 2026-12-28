package rotp.addons.twoh.overwrite;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohRealm;
import rotp.addons.twoh.overwrite.OverwriteStates.StateRecord;

@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class PositionRestrictions {
    private static final String ANCHOR = "rotp_twoh:position_anchor";
    private static final String FORMER = "former";
    private static final String RETURN_BLOCKS = "rotp_twoh:banish_returns";
    private static final double RETURN_RADIUS_SQUARED = 36;
    private static final double EPSILON = 1.0E-7;
    private static final int SEARCH_INTERVAL_TICKS = 20;
    private static final Map<Entity, Tick> TICKS = new WeakHashMap<>();

    private PositionRestrictions() {}

    private record Anchor(ResourceLocation dimension, Vec3 origin, double radius, boolean strict) {
        private boolean holds(Vec3 position) {
            return position.distanceToSqr(origin) <= radius * radius + EPSILON;
        }
    }

    /** The body at the start of its tick, and the last place in its range at which it began one. */
    private record Tick(BodyPlace start, @Nullable Vec3 inside) {}

    static void anchor(LivingEntity target, StateRecord hold, Vec3 origin, double radius, boolean strict) {
        var tag = point(target.level().dimension().location(), origin);
        tag.putUUID("state", hold.id());
        tag.putDouble("radius", radius);
        tag.putBoolean("strict", strict);
        var covered = hold.realm() == null ? null : hold.realm().previous();
        var data = target.getPersistentData();
        var mark = data.getCompound(ANCHOR);
        var former = isMarkOf(mark, covered) ? mark : mark.getCompound(FORMER);
        if (isMarkOf(former, covered)) tag.put(FORMER, former);
        data.put(ANCHOR, tag);
    }

    private static boolean isMarkOf(CompoundTag mark, @Nullable StateRecord hold) {
        return hold != null && mark.hasUUID("state") && mark.getUUID("state").equals(hold.id());
    }

    @Nullable
    private static StateRecord hold(LivingEntity held, CompoundTag mark) {
        return mark.hasUUID("state") ? OverwriteStates.find(held, mark.getUUID("state")) : null;
    }

    /** A place in a Heaven is gone with it, so its hold ends too, however long it was written for. */
    public static void endRealmHold(Entity entity) {
        if (!(entity instanceof LivingEntity held) || !(entity.level() instanceof ServerLevel)) return;
        var mark = currentMark(held, true);
        var hold = mark == null ? null : hold(held, mark);
        if (hold != null && TwohRealm.DIMENSION.location().toString().equals(mark.getString("dimension"))
                && OverwriteStates.restore(held, hold.id())) {
            held.getPersistentData().remove(ANCHOR);
        }
    }

    /** The mark of the hold that is written now; the one under a Heaven's hold comes back when that has ended. */
    @Nullable
    private static CompoundTag currentMark(LivingEntity held, boolean prune) {
        var data = held.getPersistentData();
        if (!data.contains(ANCHOR)) return null;
        var mark = data.getCompound(ANCHOR);
        if (hold(held, mark) != null) return mark;
        var former = mark.getCompound(FORMER);
        boolean back = hold(held, former) != null;
        if (prune) {
            if (back) data.put(ANCHOR, former);
            else data.remove(ANCHOR);
        }
        return back ? former : null;
    }

    static void blockReturn(Entity target, ResourceLocation dimension, Vec3 origin, long expires) {
        var blocks = returnBlocks(target, OverwritePosition.now((ServerLevel) target.level()));
        var tag = point(dimension, origin);
        tag.putLong("expires", expires);
        blocks.add(tag);
        target.getPersistentData().put(RETURN_BLOCKS, blocks);
    }

    private static ListTag returnBlocks(Entity target, long tick) {
        var data = target.getPersistentData();
        var tags = data.getList(RETURN_BLOCKS, Tag.TAG_COMPOUND);
        tags.removeIf(tag -> ((CompoundTag) tag).getLong("expires") <= tick);
        if (tags.isEmpty()) {
            data.remove(RETURN_BLOCKS);
        }
        return tags;
    }

    static CompoundTag point(ResourceLocation dimension, Vec3 origin) {
        var tag = new CompoundTag();
        tag.putString("dimension", dimension.toString());
        tag.putDouble("x", origin.x);
        tag.putDouble("y", origin.y);
        tag.putDouble("z", origin.z);
        return tag;
    }

    static Vec3 position(CompoundTag tag) {
        return new Vec3(tag.getDouble("x"), tag.getDouble("y"), tag.getDouble("z"));
    }

    @Nullable
    private static Anchor activeAnchor(Entity entity, boolean prune) {
        if (!(entity instanceof LivingEntity living) || !(entity.level() instanceof ServerLevel)
                || !entity.getPersistentData().contains(ANCHOR) || !LivingOverwriteHandlers.enforcing()) {
            return null;
        }
        var tag = currentMark(living, prune);
        if (tag == null) return null;
        var dimension = ResourceLocation.tryParse(tag.getString("dimension"));
        return dimension == null ? null : new Anchor(dimension, position(tag), tag.getDouble("radius"),
                tag.getBoolean("strict"));
    }

    public static boolean canTeleport(Entity entity, ResourceKey<Level> destination, Vec3 position) {
        return canTeleport(entity, destination, position, true);
    }

    /** A quote can inspect expired locks but only execution and normal upkeep may remove them. */
    static boolean canPlanTeleport(Entity entity, ResourceKey<Level> destination, Vec3 position) {
        return canTeleport(entity, destination, position, false);
    }

    private static boolean canTeleport(Entity entity, ResourceKey<Level> destination, Vec3 position, boolean prune) {
        if (!(entity.level() instanceof ServerLevel level) || !LivingOverwriteHandlers.enforcing()) {
            return true;
        }
        var anchor = activeAnchor(entity, prune);
        boolean sameLevel = level.dimension().equals(destination);
        if (anchor != null && (anchor.strict() || (sameLevel && anchor.dimension().equals(destination.location())
                && !anchor.holds(position)))) {
            return sameLevel && position.distanceToSqr(entity.position()) < EPSILON;
        }
        return !returnBlocked(entity, level, destination, position, prune);
    }

    private static boolean returnBlocked(Entity entity, ServerLevel level, ResourceKey<Level> destination,
            @Nullable Vec3 position, boolean prune) {
        if (!entity.getPersistentData().contains(RETURN_BLOCKS)) {
            return false;
        }
        var dimension = destination.location().toString();
        long now = OverwritePosition.now(level);
        var blocks = prune ? returnBlocks(entity, now)
                : entity.getPersistentData().getList(RETURN_BLOCKS, Tag.TAG_COMPOUND);
        for (Tag tag : blocks) {
            var blocked = (CompoundTag) tag;
            if (blocked.getLong("expires") > now && dimension.equals(blocked.getString("dimension"))
                    && (!level.dimension().equals(destination)
                        || position != null && position.distanceToSqr(position(blocked)) <= RETURN_RADIUS_SQUARED
                            && position.distanceToSqr(entity.position()) >= EPSILON)) {
                return true;
            }
        }
        return false;
    }

    /** A body in its range stops at the edge. One that stands outside may come nearer or fall; its tick puts it back. */
    public static Vec3 limitMovement(Entity entity, Vec3 movement) {
        var anchor = activeAnchor(entity, true);
        if (anchor == null || !anchor.dimension().equals(entity.level().dimension().location())) {
            return movement;
        }
        Vec3 position = entity.position();
        Vec3 offset = position.add(movement).subtract(anchor.origin());
        if (offset.lengthSqr() <= anchor.radius() * anchor.radius()) {
            return movement;
        }
        if (!anchor.holds(position)) {
            return offset.lengthSqr() < position.distanceToSqr(anchor.origin()) ? movement
                    : new Vec3(0, Math.min(movement.y, 0), 0);
        }
        return anchor.origin().add(offset.normalize().scale(anchor.radius())).subtract(position);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onTeleport(EntityTeleportEvent event) {
        boolean ownWill = event instanceof EntityTeleportEvent.EnderEntity || event instanceof EntityTeleportEvent.EnderPearl
                || event instanceof EntityTeleportEvent.ChorusFruit;
        // The command event has no destination dimension. The teleport overloads do.
        if (!(event instanceof EntityTeleportEvent.TeleportCommand)
                && !canTeleport(event.getEntity(), event.getEntity().level().dimension(), event.getTarget())
                || ownWill && event.getEntity() instanceof LivingEntity body && MobOrders.stays(body)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onTravel(EntityTravelToDimensionEvent event) {
        var entity = event.getEntity();
        if (entity.level() instanceof ServerLevel level && LivingOverwriteHandlers.enforcing()
                && !level.dimension().equals(event.getDimension())) {
            var anchor = activeAnchor(entity, true);
            if ((anchor != null && anchor.strict()) || returnBlocked(entity, level, event.getDimension(), null, true)) {
                event.setCanceled(true);
            }
        }
    }

    /** His writes come along when he returns from the End, and what they hold him to must too. */
    @SubscribeEvent
    public static void onReturnFromTheEnd(PlayerEvent.Clone event) {
        if (!event.isWasDeath()) carry(event.getOriginal(), event.getEntity());
    }

    /** What a body is held to goes along when another one takes its place. */
    static void carry(Entity former, Entity body) {
        for (String mark : List.of(ANCHOR, RETURN_BLOCKS)) {
            var tag = former.getPersistentData().get(mark);
            if (tag != null) body.getPersistentData().put(mark, tag.copy());
        }
    }

    @SubscribeEvent
    public static void beforeEntityTick(EntityTickEvent.Pre event) {
        var entity = event.getEntity();
        if (!(entity.level() instanceof ServerLevel level)) return;
        var anchor = activeAnchor(entity, true);
        if (anchor == null || !anchor.dimension().equals(level.dimension().location())) {
            if (!TICKS.isEmpty()) TICKS.remove(entity);
            return;
        }
        var last = TICKS.get(entity);
        TICKS.put(entity, new Tick(BodyPlace.of(entity), anchor.holds(entity.position()) ? entity.position()
                : last == null ? null : last.inside()));
    }

    /** However it got out of its range: by its own way of moving, a teleport or a place that somebody set. */
    @SubscribeEvent
    public static void onEntityTick(EntityTickEvent.Post event) {
        var entity = event.getEntity();
        if (!(entity.level() instanceof ServerLevel level) || !entity.isAlive() || entity.getPersistentData().isEmpty()) {
            return;
        }
        if (entity.getPersistentData().contains(RETURN_BLOCKS)) {
            returnBlocks(entity, OverwritePosition.now(level));
        }
        var anchor = activeAnchor(entity, true);
        if (anchor == null || !anchor.dimension().equals(level.dimension().location()) || anchor.holds(entity.position())) {
            return;
        }
        var tick = TICKS.get(entity);
        Vec3 place = tick != null && tick.inside() != null && anchor.holds(tick.inside()) ? tick.inside()
                : landing(level, entity, anchor);
        if (place == null) return;
        entity.stopRiding();
        (tick == null ? BodyPlace.of(entity) : tick.start()).putBack(entity, place);
        OverwritePosition.setMomentum(entity, Vec3.ZERO);
    }

    /** For a body that has not been in its range since it was loaded. */
    @Nullable
    private static Vec3 landing(ServerLevel level, Entity entity, Anchor anchor) {
        var bounds = PositionLanding.bounds(entity);
        Vec3 origin = anchor.origin();
        if (PositionLanding.safety(level, origin, bounds, entity, null, List.of()) != PositionLanding.Safety.UNSAFE) {
            return origin;
        }
        if (entity.tickCount % SEARCH_INTERVAL_TICKS != 0) return null;
        Vec3 near = PositionLanding.find(level, origin, bounds, entity, null, List.of());
        if (near != null && anchor.holds(near)) return near;
        // It stood there when it was held: in water, among others or, as some bosses do, in the ground.
        var box = bounds.move(origin);
        return PositionLanding.chunksReady(level, box) && (entity.noPhysics || level.noBlockCollision(entity, box))
                ? origin : null;
    }
}
