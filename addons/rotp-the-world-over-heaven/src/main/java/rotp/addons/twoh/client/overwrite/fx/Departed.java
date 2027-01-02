package rotp.addons.twoh.client.overwrite.fx;

import java.lang.ref.WeakReference;

import rotp.addons.twoh.overwrite.OverwriteReach;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * What has just left the client's level, as far as a picture needs it: a write that takes its target away is told to the
 * client only after the target is gone. {@code body} is empty for what never was a living being, {@code entity} never at first.
 */
record Departed(Vec3 feet, float height, float width, boolean living, long at, WeakReference<LivingEntity> body,
        WeakReference<Entity> entity) {
    private static final int KEPT_TICKS = 10;

    static Departed of(Entity entity, long now) {
        // the box, because an item frame's own position is its middle
        AABB box = entity.getBoundingBox();
        return new Departed(new Vec3((box.minX + box.maxX) / 2, box.minY, (box.minZ + box.maxZ) / 2), (float) box.getYsize(),
                (float) Math.max(box.getXsize(), box.getZsize()), !OverwriteReach.isObject(entity), now,
                new WeakReference<>(entity instanceof LivingEntity living ? living : null), new WeakReference<>(entity));
    }

    boolean stale(long now) {
        return now - at > KEPT_TICKS || now < at;
    }
}
