package rotp.addons.softandwet.entity;

import javax.annotation.Nullable;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.addons.tusk.compat.TuskSpinApi;
import rotp.addons.tusk.entity.HoleBodyEntity;
import rotp.addons.tusk.entity.NailEntity;
import rotp.addons.tusk.entity.NailHoleEntity;

final class GoBeyondTusk {
    /** More than a nail flies in a tick, which is 3.3 blocks at most. */
    private static final double NAIL_STEP_BLOCKS = 4;

    private GoBeyondTusk() {}

    static void cross(GoBeyondEntity bubble, Vec3 before, Vec3 after, @Nullable Entity contact) {
        double radius = bubble.getBbWidth() * 0.5;
        if (contact != null) {
            AABB target = contact.getBoundingBox().inflate(radius);
            after = target.contains(before) ? before : target.clip(before, after).orElse(after);
        }
        AABB path = new AABB(before, after).inflate(radius + NAIL_STEP_BLOCKS);
        for (Entity carrier : bubble.level().getEntities(bubble, path, GoBeyondTusk::carriesSpin)) {
            AABB bounds = carrier.getBoundingBox().inflate(radius);
            // Both have moved: as the nail sees it, the bubble has also come the way the nail has flown.
            Vec3 from = carrier.tickCount == 0 ? before
                    : before.add(carrier.position()).subtract(carrier.xo, carrier.yo, carrier.zo);
            if (bounds.contains(from) || bounds.clip(from, after).isPresent()) {
                carrier.discard();
            }
        }
    }

    private static boolean carriesSpin(Entity entity) {
        return entity instanceof NailEntity nail && nail.isInfiniteNail()
                || entity instanceof NailHoleEntity hole && hole.isInfiniteHole();
    }

    static void clear(LivingEntity target) {
        LivingEntity victim = target instanceof HoleBodyEntity body ? body.owner() : target;
        if (victim != null) {
            TuskSpinApi.clearInfiniteSpin(victim);
        }
    }
}
