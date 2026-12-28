package rotp.addons.twoh.blackhole;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TwohRaycast;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.overwrite.OverwriteReach;
import rotp.core.api.entity.TargetContacts;
import rotp.core.powersystem.standpower.entity.StandEntity;

public final class BlackHoleAim {
    private static final double BLOCK_OFFSET = 1.5;

    private BlackHoleAim() {}

    /** Distance is measured from the view origin to the hit. A missed ray has infinite hit distance. */
    public record Target(Vec3 centre, boolean clamped, float aimedDistance) {}

    /** Computes the server placement or client preview using the same collision and remote-control rules. */
    public static Target compute(Level level, Entity caster, @Nullable Entity stand, float partialTick) {
        Entity eye = stand instanceof StandEntity body && body.isManuallyControlled() ? body : caster;
        Vec3 from = eye.getEyePosition(partialTick);
        Vec3 direction = eye.getViewVector(partialTick).normalize();
        Vec3 end = from.add(direction.scale(TwohConfig.value(TwohConfig.BLACK_HOLE_RANGE)));

        var blocks = TwohRaycast.loadedBlocks(level);
        var block = blocks.clip(new ClipContext(from, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, eye));
        var entity = TwohRaycast.clipEntities(level, eye, from, end,
                candidate -> !OverwriteReach.surroundsParts(candidate) && TargetContacts.owner(candidate) != caster
                        && TargetContacts.owner(candidate) != stand && !candidate.isSpectator(), 0.0F);
        boolean hasBlock = block.getType() == HitResult.Type.BLOCK;
        if (entity != null && (!hasBlock || from.distanceToSqr(entity.getLocation()) <= from.distanceToSqr(block.getLocation()))) {
            return new Target(entity.getLocation(), false, (float) from.distanceTo(entity.getLocation()));
        }
        if (hasBlock) {
            Vec3 hit = block.getLocation();
            return new Target(hit.subtract(direction.scale(BLOCK_OFFSET)), false, (float) from.distanceTo(hit));
        }
        return new Target(end, true, Float.POSITIVE_INFINITY);
    }
}
