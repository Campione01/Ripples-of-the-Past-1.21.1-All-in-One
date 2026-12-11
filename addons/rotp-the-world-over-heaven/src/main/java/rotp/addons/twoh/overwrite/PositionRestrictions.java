package rotp.addons.twoh.overwrite;

import java.util.List;
import java.util.UUID;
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
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class PositionRestrictions {
    private static final String ANCHOR = "rotp_twoh:position_anchor";
    private static final String RETURN_BLOCKS = "rotp_twoh:banish_returns";
    private static final double RETURN_RADIUS_SQUARED = 36;
    private static final double EPSILON = 1.0E-7;

    private PositionRestrictions() {}

    private record Anchor(ResourceLocation dimension, Vec3 origin, double radius, boolean strict) {}

    static void anchor(LivingEntity target, UUID state, Vec3 origin, double radius, boolean strict) {
        var tag = point(target.level().dimension().location(), origin);
        tag.putUUID("state", state);
        tag.putDouble("radius", radius);
        tag.putBoolean("strict", strict);
        target.getPersistentData().put(ANCHOR, tag);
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
    private static Anchor activeAnchor(Entity entity) {
        if (!(entity instanceof LivingEntity living) || !(entity.level() instanceof ServerLevel)
                || !entity.getPersistentData().contains(ANCHOR) || !LivingOverwriteHandlers.enforcing()) {
            return null;
        }
        var tag = entity.getPersistentData().getCompound(ANCHOR);
        if (!tag.hasUUID("state") || OverwriteStates.find(living, tag.getUUID("state")) == null) {
            entity.getPersistentData().remove(ANCHOR);
            return null;
        }
        var dimension = ResourceLocation.tryParse(tag.getString("dimension"));
        return dimension == null ? null : new Anchor(dimension, position(tag), tag.getDouble("radius"),
                tag.getBoolean("strict"));
    }

    public static boolean canTeleport(Entity entity, ResourceKey<Level> destination, Vec3 position) {
        if (!(entity.level() instanceof ServerLevel level) || !LivingOverwriteHandlers.enforcing()) {
            return true;
        }
        var anchor = activeAnchor(entity);
        boolean sameLevel = level.dimension().equals(destination);
        if (anchor != null && (anchor.strict() || (sameLevel && anchor.dimension().equals(destination.location())
                && position.distanceToSqr(anchor.origin()) > anchor.radius() * anchor.radius() + EPSILON))) {
            return sameLevel && position.distanceToSqr(entity.position()) < EPSILON;
        }
        return !returnBlocked(entity, level, destination, position);
    }

    private static boolean returnBlocked(Entity entity, ServerLevel level, ResourceKey<Level> destination,
            @Nullable Vec3 position) {
        if (!entity.getPersistentData().contains(RETURN_BLOCKS)) {
            return false;
        }
        var dimension = destination.location().toString();
        for (Tag tag : returnBlocks(entity, OverwritePosition.now(level))) {
            var blocked = (CompoundTag) tag;
            if (dimension.equals(blocked.getString("dimension"))
                    && (!level.dimension().equals(destination)
                        || position != null && position.distanceToSqr(position(blocked)) <= RETURN_RADIUS_SQUARED
                            && position.distanceToSqr(entity.position()) >= EPSILON)) {
                return true;
            }
        }
        return false;
    }

    public static Vec3 limitMovement(Entity entity, Vec3 movement) {
        var anchor = activeAnchor(entity);
        if (anchor == null || !anchor.dimension().equals(entity.level().dimension().location())) {
            return movement;
        }
        Vec3 offset = entity.position().add(movement).subtract(anchor.origin());
        if (offset.lengthSqr() <= anchor.radius() * anchor.radius()) {
            return movement;
        }
        return anchor.origin().add(offset.normalize().scale(anchor.radius())).subtract(entity.position());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onTeleport(EntityTeleportEvent event) {
        // The command event has no destination dimension. The teleport overloads do.
        if (!(event instanceof EntityTeleportEvent.TeleportCommand)
                && !canTeleport(event.getEntity(), event.getEntity().level().dimension(), event.getTarget())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onTravel(EntityTravelToDimensionEvent event) {
        var entity = event.getEntity();
        if (entity.level() instanceof ServerLevel level && LivingOverwriteHandlers.enforcing()
                && !level.dimension().equals(event.getDimension())) {
            var anchor = activeAnchor(entity);
            if ((anchor != null && anchor.strict()) || returnBlocked(entity, level, event.getDimension(), null)) {
                event.setCanceled(true);
            }
        }
    }

    @SubscribeEvent
    public static void onEntityTick(EntityTickEvent.Post event) {
        var entity = event.getEntity();
        if (!(entity.level() instanceof ServerLevel level) || !entity.isAlive()) {
            return;
        }
        if (entity.getPersistentData().contains(RETURN_BLOCKS)) {
            returnBlocks(entity, OverwritePosition.now(level));
        }
        var anchor = activeAnchor(entity);
        if (anchor == null || !anchor.dimension().equals(level.dimension().location())
                || entity.position().distanceToSqr(anchor.origin()) <= anchor.radius() * anchor.radius() + EPSILON) {
            return;
        }
        var bounds = PositionLanding.bounds(entity);
        Vec3 correction = anchor.origin();
        if (PositionLanding.safety(level, correction, bounds, entity, null, List.of())
                == PositionLanding.Safety.UNSAFE) {
            correction = PositionLanding.find(level, correction, bounds, entity, null, List.of());
        }
        if (correction != null && correction.distanceToSqr(anchor.origin()) <= anchor.radius() * anchor.radius()) {
            entity.stopRiding();
            if (entity instanceof ServerPlayer player) {
                player.connection.teleport(correction.x, correction.y, correction.z, player.getYRot(), player.getXRot());
            } else {
                entity.moveTo(correction.x, correction.y, correction.z, entity.getYRot(), entity.getXRot());
            }
            OverwritePosition.setMomentum(entity, Vec3.ZERO);
        }
    }
}
