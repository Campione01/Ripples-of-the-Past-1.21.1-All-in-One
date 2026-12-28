package rotp.addons.scarymonsters.command;

import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import rotp.core.api.creature.CreatureDisguise;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.stand.StandUserSize;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * What the user aims at for an order: the nearest entity the filter takes before any block, else the block. A Stand,
 * a spectator and a creature hiding in a disguise are never aimed at.
 */
public final class OrderAim {
    /** How far an order's target or place may be aimed at. */
    public static final double REACH = 32.0D;

    private OrderAim() {}

    private static double farthest(ServerPlayer player) {
        return REACH * StandUserSize.stand(player).rangeScale();
    }

    @Nullable
    public static Entity entity(ServerPlayer player, Predicate<Entity> filter) {
        Vec3 eyes = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        double farthest = farthest(player);
        Vec3 end = eyes.add(look.scale(farthest));
        BlockHitResult block = clip(player, eyes, end);
        double reach = block.getType() == HitResult.Type.MISS ? farthest * farthest : block.getLocation().distanceToSqr(eyes);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eyes, end,
                player.getBoundingBox().expandTowards(look.scale(farthest)).inflate(1.0D),
                entity -> entity != player && !entity.isSpectator() && entity.isPickable() && entity.isAlive()
                        && !(entity instanceof StandEntity) && !CreatureDisguise.isDisguised(entity) && filter.test(entity),
                reach);
        return hit != null ? hit.getEntity() : null;
    }

    @Nullable
    public static BlockPos block(ServerPlayer player) {
        Vec3 eyes = player.getEyePosition();
        BlockHitResult block = clip(player, eyes, eyes.add(player.getLookAngle().scale(farthest(player))));
        return block.getType() == HitResult.Type.BLOCK ? block.getBlockPos() : null;
    }

    /** The Disguise order's place: a non-living entity aimed at, else a block. */
    @Nullable
    public static OrderParam hidingPlace(ServerPlayer player) {
        Entity entity = entity(player, CreatureDisguise::canHideIn);
        if (entity != null) return OrderParam.entity(entity);
        BlockPos block = block(player);
        return block != null ? OrderParam.block(player.level().dimension(), block) : null;
    }

    /** Where a place parameter is; null for one that names no place, or an entity no longer there. */
    @Nullable
    public static Vec3 where(ServerLevel level, OrderParam place) {
        if (place.shape() == OrderParam.Shape.ENTITY) {
            Entity entity = place.resolveEntity(level);
            return entity != null ? entity.position() : null;
        }
        return place.shape() == OrderParam.Shape.POSITION ? place.position() : null;
    }

    private static BlockHitResult clip(ServerPlayer player, Vec3 from, Vec3 to) {
        return player.level().clip(new ClipContext(from, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
    }
}
