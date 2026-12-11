package rotp.addons.scarymonsters.vision;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Whether a block hides a creature from the eyes of a player in the full Dinosaur Form: a sight line to its eyes, its
 * middle and just above its feet, against the blocks' visual shapes (glass and other see-through blocks let it pass,
 * fluids do not stop it). One clear line is enough. The client casts these once a tick for the creatures it may
 * outline; the same code runs on a server level in the game tests.
 */
public final class MotionSight {
    private MotionSight() {}

    public static boolean unobstructed(BlockGetter level, Vec3 eyes, Entity target, Entity viewer) {
        AABB box = target.getBoundingBox();
        return clear(level, eyes, target.getEyePosition(), viewer)
                || clear(level, eyes, box.getCenter(), viewer)
                || clear(level, eyes, new Vec3(box.getCenter().x, box.minY + Math.min(0.2D, box.getYsize() * 0.5D),
                        box.getCenter().z), viewer);
    }

    static boolean clear(BlockGetter level, Vec3 from, Vec3 to, Entity viewer) {
        return level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, viewer))
                .getType() == HitResult.Type.MISS;
    }
}
