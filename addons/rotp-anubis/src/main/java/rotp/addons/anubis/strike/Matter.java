package rotp.addons.anubis.strike;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import rotp.core.subsystems.target.HitResultUtil;

/** What stands in the way of the blade. Only what a body cannot walk through counts. */
final class Matter {
    /** So much of it, all together, a stroke gets through that passes matter. */
    static final double PASSED_BLOCKS = 3;
    /** So little is nothing: a line to the skin of a body that touches a wall may end in it, and three whole blocks add up to a bit more. */
    private static final double HAIR_BLOCKS = 0.01;

    private Matter() {}

    /** Whether the blade gets from one place to the other. */
    static boolean lets(LivingEntity body, Vec3 from, Vec3 to, boolean passesMatter) {
        return freeBlocks(body, from, to, passesMatter) >= from.distanceTo(to) - HAIR_BLOCKS;
    }

    /** How far the blade gets on the way from one place to the other; the whole way when nothing ends it. */
    static double freeBlocks(LivingEntity body, Vec3 from, Vec3 to, boolean passesMatter) {
        return passesMatter ? throughMatter(body, from, to) : from.distanceTo(entry(body, from, to, to));
    }

    /** Where a straight line first meets matter, or null when it never does. */
    @Nullable
    static Vec3 firstMet(LivingEntity body, Vec3 from, Vec3 to) {
        return entry(body, from, to, null);
    }

    private static Vec3 entry(LivingEntity body, Vec3 from, Vec3 to, @Nullable Vec3 otherwise) {
        BlockHitResult hit = HitResultUtil.clipBlocks(
                new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, body), body.level());
        return hit.getType() == HitResult.Type.MISS ? otherwise : hit.getLocation();
    }

    private static double throughMatter(LivingEntity body, Vec3 from, Vec3 to) {
        Level level = body.level();
        double length = from.distanceTo(to);
        CollisionContext context = CollisionContext.of(body);
        double[] left = {PASSED_BLOCKS + HAIR_BLOCKS};
        return BlockGetter.<Double, Level>traverseBlocks(from, to, level, (blocks, pos) -> {
            for (Stretch stretch : inside(blocks.getBlockState(pos).getCollisionShape(blocks, pos, context).toAabbs(), pos, from, to)) {
                double thick = (stretch.out() - stretch.in()) * length;
                if (thick > left[0]) {
                    return stretch.in() * length + left[0];
                }
                left[0] -= thick;
            }
            return null;
        }, blocks -> length);
    }

    /** From where to where the line is inside something, as shares of its length. */
    private record Stretch(double in, double out) {}

    private static List<Stretch> inside(List<AABB> boxes, BlockPos at, Vec3 from, Vec3 to) {
        List<Stretch> found = new ArrayList<>();
        for (AABB box : boxes) {
            Stretch stretch = inside(box.move(at), from, to);
            if (stretch != null) {
                found.add(stretch);
            }
        }
        found.sort(Comparator.comparingDouble(Stretch::in));
        return found;
    }

    @Nullable
    private static Stretch inside(AABB box, Vec3 from, Vec3 to) {
        double in = 0;
        double out = 1;
        double[] start = {from.x, from.y, from.z};
        double[] way = {to.x - from.x, to.y - from.y, to.z - from.z};
        double[] low = {box.minX, box.minY, box.minZ};
        double[] high = {box.maxX, box.maxY, box.maxZ};
        for (int axis = 0; axis < start.length; axis++) {
            if (way[axis] == 0) {
                if (start[axis] < low[axis] || start[axis] > high[axis]) {
                    return null;
                }
                continue;
            }
            double one = (low[axis] - start[axis]) / way[axis];
            double other = (high[axis] - start[axis]) / way[axis];
            in = Math.max(in, Math.min(one, other));
            out = Math.min(out, Math.max(one, other));
        }
        return in < out ? new Stretch(in, out) : null;
    }
}
