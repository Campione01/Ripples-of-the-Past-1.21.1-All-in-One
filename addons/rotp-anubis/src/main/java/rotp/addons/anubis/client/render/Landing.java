package rotp.addons.anubis.client.render;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import rotp.addons.anubis.flight.FlyingBlade;
import rotp.addons.anubis.ground.LooseBlade;

/**
 * When a sword that falls will be down, on the ground or in a fluid: it goes on here as it will in the world itself. Everything in
 * ticks after this one, {@link Tumble#NEVER} for one whose end nobody can see yet.
 */
final class Landing {
    private static final int LOOKS_AHEAD_TICKS = 100;
    /** As the game's own projectiles have it. */
    private static final double FLYING_KEEPS_IN_THE_AIR = 0.99;
    private static final double SEES_THE_BOTTOM_BLOCKS = 1;

    private Landing() {}

    static int inTicks(LooseBlade blade) {
        return isAfloat(blade) ? onTheBottom(blade) : inTicks(blade, box(blade), blade.getDeltaMovement());
    }

    /** Of one that hits a wall nobody can say it: it falls from there. */
    static int inTicks(FlyingBlade blade) {
        if (isAfloat(blade)) {
            return onTheBottom(blade);
        }
        Level level = blade.level();
        Vec3 at = blade.position();
        Vec3 way = blade.getDeltaMovement();
        for (int ticks = 1; ticks <= LOOKS_AHEAD_TICKS; ticks++) {
            Vec3 next = at.add(way);
            BlockHitResult hit = level.clip(new ClipContext(at, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, blade));
            if (hit.getType() != HitResult.Type.MISS) {
                return hit.getDirection() == Direction.UP ? ticks : Tumble.NEVER;
            }
            if (isFluid(level, next)) {
                return ticks;
            }
            at = next;
            way = way.scale(FLYING_KEEPS_IN_THE_AIR).add(0, -blade.getGravity(), 0);
        }
        return Tumble.NEVER;
    }

    /** Whether water or lava carries it. */
    static boolean isAfloat(Entity sword) {
        return sword.isInWater() || sword.isInLava();
    }

    private static int inTicks(LooseBlade blade, AABB box, Vec3 way) {
        Level level = blade.level();
        for (int ticks = 1; ticks <= LOOKS_AHEAD_TICKS; ticks++) {
            way = way.add(0, -blade.getGravity(), 0);
            Vec3 goes = Entity.collideBoundingBox(blade, way, box, level, List.of());
            if (way.y < 0 && goes.y > way.y) {
                return ticks;
            }
            box = box.move(goes);
            if (isFluid(level, box.getCenter())) {
                return ticks;
            }
            way = new Vec3(goes.x == way.x ? way.x : 0, goes.y == way.y ? way.y : 0, goes.z == way.z ? way.z : 0)
                    .scale(LooseBlade.KEEPS_IN_THE_AIR);
        }
        return Tumble.NEVER;
    }

    private static int onTheBottom(Entity sword) {
        double sinks = -sword.getDeltaMovement().y;
        double deep = -Entity.collideBoundingBox(sword, new Vec3(0, -SEES_THE_BOTTOM_BLOCKS, 0), box(sword), sword.level(), List.of()).y;
        return sinks <= 0 || deep >= SEES_THE_BOTTOM_BLOCKS ? Tumble.NEVER : Math.max(1, Mth.ceil(deep / sinks));
    }

    /** The room it takes, not the larger one in which somebody can grasp it. */
    private static AABB box(Entity sword) {
        return sword.getDimensions(sword.getPose()).makeBoundingBox(sword.position());
    }

    private static boolean isFluid(Level level, Vec3 at) {
        return !level.getFluidState(BlockPos.containing(at)).isEmpty();
    }
}
