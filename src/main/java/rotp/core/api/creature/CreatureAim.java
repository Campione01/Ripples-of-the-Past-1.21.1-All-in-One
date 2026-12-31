package rotp.core.api.creature;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.api.world.FinishedChunks;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.target.ActionTargetRange;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Shared aim for the Order ability and the Followers panel. */
public final class CreatureAim {
    private static final int AIM_NONE = 0;
    private static final int AIM_ENTITY = 1;
    private static final int AIM_BLOCK = 2;
    private static final double CHECK_REACH = CreatureSquads.REACH + 4.0;

    private CreatureAim() {}

    /**
     * The first pickable entity before a block along the look line, otherwise the block or a miss: the user's look, or
     * that of the Stand they steer ({@link ActionTargetRange#standLooker(LivingEntity)}), here and in the checks below.
     */
    public static HitResult aim(LivingEntity user) {
        LivingEntity looker = ActionTargetRange.standLooker(user);
        Vec3 eye = looker.getEyePosition(1.0F);
        Vec3 look = looker.getLookAngle();
        Vec3 end = eye.add(look.scale(CreatureSquads.REACH));
        BlockHitResult block = user.level().clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, looker));
        Vec3 until = block.getType() == HitResult.Type.MISS ? end : block.getLocation();
        EntityHitResult entity = ProjectileUtil.getEntityHitResult(looker, eye, until,
                looker.getBoundingBox().expandTowards(look.scale(CreatureSquads.REACH)).inflate(1.0),
                other -> other != user && !other.isSpectator() && other.isPickable(), eye.distanceToSqr(until));
        return entity != null ? entity : block;
    }

    public static void writeAim(FriendlyByteBuf buf, HitResult hit) {
        if (hit instanceof EntityHitResult entity) {
            buf.writeByte(AIM_ENTITY);
            buf.writeVarInt(entity.getEntity().getId());
        }
        else if (hit instanceof BlockHitResult block && block.getType() == HitResult.Type.BLOCK) {
            buf.writeByte(AIM_BLOCK);
            buf.writeBlockPos(block.getBlockPos());
            buf.writeEnum(block.getDirection());
        }
        else {
            buf.writeByte(AIM_NONE);
        }
    }

    /** The encoded aim, limited to an entity or a loaded block of the user's level within reach. */
    public static HitResult readAim(FriendlyByteBuf buf, LivingEntity user) {
        Vec3 eye = ActionTargetRange.standLooker(user).getEyePosition(1.0F);
        double reach = CHECK_REACH;
        try {
            int kind = buf != null && buf.readableBytes() > 0 ? buf.readByte() : AIM_NONE;
            if (kind == AIM_ENTITY) {
                Entity entity = user.level().getEntity(buf.readVarInt());
                if (entity != null && entity != user && !entity.isRemoved() && withinReach(entity, eye)) {
                    return new EntityHitResult(entity);
                }
            }
            else if (kind == AIM_BLOCK) {
                BlockPos pos = buf.readBlockPos();
                Direction face = buf.readEnum(Direction.class);
                if (FinishedChunks.isReady(user.level(), pos) &&Vec3.atCenterOf(pos).distanceToSqr(eye) <= reach * reach) {
                    return new BlockHitResult(Vec3.atCenterOf(pos), face, pos, false);
                }
            }
        }
        catch (RuntimeException malformed) {
            JojoMod.getLogger().warn("Ignoring malformed creature aim from {}.", user.getName().getString());
        }
        return BlockHitResult.miss(eye, Direction.UP, user.blockPosition());
    }

    /** Whether the panel may offer this entity on the server. */
    public static boolean isPanelTarget(LivingEntity user, @Nullable Entity target) {
        LivingEntity looker = ActionTargetRange.standLooker(user);
        return isNearbyTarget(user, target) && withinReach(target, looker.getEyePosition(1.0F)) && looker.hasLineOfSight(target);
    }

    /** Whether the target is within reach of the user or of the Stand they steer. */
    @ApiStatus.Internal
    public static boolean isNearbyTarget(LivingEntity user, @Nullable Entity target) {
        return target != null && target != user && target.isAlive() && !target.isSpectator()
                && target.level() == user.level() && (withinReach(target, user.getEyePosition(1.0F))
                        || withinReach(target, ActionTargetRange.standLooker(user).getEyePosition(1.0F)));
    }

    /** Recheck the surface captured when the panel opened, even if the player has since turned. */
    @ApiStatus.Internal
    @Nullable
    public static BlockHitResult panelBlock(LivingEntity user, @Nullable BlockHitResult claimed) {
        if (claimed == null || claimed.getType() != HitResult.Type.BLOCK) {
            return null;
        }
        BlockPos pos = claimed.getBlockPos();
        LivingEntity looker = ActionTargetRange.standLooker(user);
        Vec3 eye = looker.getEyePosition(1.0F);
        Vec3 sight = claimed.getLocation().subtract(eye);
        if (!(sight.lengthSqr() <= CHECK_REACH * CHECK_REACH) || !FinishedChunks.isReady(user.level(), pos)
                || !user.level().getWorldBorder().isWithinBounds(pos)) {
            return null;
        }
        // Trace slightly past the reported surface so a hit at a block boundary is included.
        Vec3 end = claimed.getLocation().add(sight.normalize().scale(0.001D));
        BlockHitResult actual = user.level().clip(
                new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, looker));
        return actual.getType() == HitResult.Type.BLOCK && pos.equals(actual.getBlockPos())
                && claimed.getDirection() == actual.getDirection() ? actual : null;
    }

    private static boolean withinReach(Entity entity, Vec3 eye) {
        return entity.getBoundingBox().distanceToSqr(eye) <= CHECK_REACH * CHECK_REACH;
    }
}
