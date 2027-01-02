package rotp.addons.kingcrimson.state;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import rotp.core.api.world.StandingPlaces;

/**
 * Stop 36: an erase ended by a logout, or read back from a save at a login (a quit, a lost connection, a crash), no
 * longer keeps its user from the world. Where he stands may then kill him at once: in or over lava or fire, over the
 * void, over a fall he would not survive, inside a block, under a liquid with no air above. He is put back where the
 * erase began, if that is still safe, else on the nearest safe place to stand within a bounded search; with none, he
 * stays. A live erase that ends in play never moves him: there he chose where to stand.
 */
public final class KingCrimsonSafeRejoin {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** How far the search goes from where he is, or from where the erase began: blocks across and up or down. */
    static final int REACH = 8;
    // Under a liquid, so many blocks straight up to some air he can swim to.
    private static final int SWIM_UP = 6;
    private static final double EPSILON = 1.0E-6D;
    private static final List<BlockPos> OFFSETS = offsets();

    private KingCrimsonSafeRejoin() {}

    /**
     * Moves him off a place that would kill him; returns where to, or null when he stays.
     *
     * @param tell whether his client is told (a login); a logout only changes what is saved
     */
    @Nullable
    static Vec3 settle(ServerPlayer player, @Nullable Vec3 start, @Nullable ResourceLocation startLevel, boolean tell) {
        if (player.isSpectator() || player.getAbilities().invulnerable || player.getAbilities().mayfly) {
            return null;
        }
        ServerLevel level = player.serverLevel();
        Vec3 at = player.position();
        if (isSafe(level, player, at, player.getDimensions(player.getPose()))) {
            return null;
        }
        boolean sameLevel = start != null && level.dimension().location().equals(startLevel);
        EntityDimensions standing = player.getDimensions(Pose.STANDING);
        Vec3 to = sameLevel && isSafe(level, player, start, standing) ? start : nearestSafe(level, player, at);
        if (to == null && sameLevel) {
            to = nearestSafe(level, player, start);
        }
        if (to == null) {
            LOGGER.warn("Time Erase of {} ended at {}, where he may not live, and no safe place was found near it",
                    player.getGameProfile().getName(), at);
            return null;
        }
        LOGGER.info("Time Erase of {} ended at {}, where he may not live: put at {}", player.getGameProfile().getName(),
                at, to);
        player.resetFallDistance();
        player.setDeltaMovement(Vec3.ZERO);
        if (tell && player.connection != null) {
            player.connection.teleport(to.x, to.y, to.z, player.getYRot(), player.getXRot());
        } else {
            player.moveTo(to.x, to.y, to.z, player.getYRot(), player.getXRot());
        }
        return to;
    }

    /** Whether a body of this size can be here a moment, its feet at this place, without the world killing it. */
    public static boolean isSafe(ServerLevel level, ServerPlayer player, Vec3 at, EntityDimensions size) {
        AABB box = size.makeBoundingBox(at);
        if (!StandingPlaces.withinBounds(level, box, player.getY())) {
            return false;
        }
        box = box.deflate(EPSILON);
        if (!level.noBlockCollision(player, box)) {
            return false;
        }
        if (level.getBlockStates(box).anyMatch(KingCrimsonSafeRejoin::burns)) {
            return false;
        }
        if (drowns(level, player, at, size)) {
            return false;
        }
        return survivesFall(level, player, at);
    }

    // As Entity.baseTick tells fire: the fire blocks and lava.
    private static boolean burns(BlockState state) {
        return state.is(BlockTags.FIRE) || state.is(Blocks.LAVA) || state.getFluidState().is(FluidTags.LAVA);
    }

    // His eyes under a liquid, and no air straight above within reach of a swim.
    private static boolean drowns(ServerLevel level, ServerPlayer player, Vec3 at, EntityDimensions size) {
        if (player.canBreatheUnderwater()) {
            return false;
        }
        double eyeY = at.y + size.eyeHeight();
        BlockPos eye = BlockPos.containing(at.x, eyeY, at.z);
        FluidState fluid = level.getFluidState(eye);
        if (fluid.isEmpty() || eyeY >= eye.getY() + fluid.getHeight(level, eye)) {
            return false;
        }
        for (int up = 1; up <= SWIM_UP; up++) {
            BlockPos above = eye.above(up);
            BlockState state = level.getBlockState(above);
            if (!state.getCollisionShape(level, above, CollisionContext.of(player)).isEmpty()) {
                return true;
            }
            if (state.getFluidState().isEmpty()) {
                return false;
            }
        }
        return true;
    }

    // Down from his feet to what he would land on: nothing down to the bottom of the world is the void, lava or fire
    // burns him, a liquid takes the fall, and ground is a fall that hurts as LivingEntity.calculateFallDamage says. What
    // the landing block or his gear would take off the fall is not counted: a doubtful fall is taken to kill.
    private static boolean survivesFall(ServerLevel level, ServerPlayer player, Vec3 at) {
        CollisionContext context = CollisionContext.of(player);
        int top = Math.min(Mth.floor(at.y), level.getMaxBuildHeight() - 1);
        for (int y = top; y >= level.getMinBuildHeight(); y--) {
            BlockPos pos = BlockPos.containing(at.x, y, at.z);
            BlockState state = level.getBlockState(pos);
            if (burns(state)) {
                return false;
            }
            if (!state.getFluidState().isEmpty()) {
                return true;
            }
            VoxelShape shape = state.getCollisionShape(level, pos, context);
            if (!shape.isEmpty()) {
                double fall = Math.max(0.0D, at.y - (y + shape.max(Direction.Axis.Y)));
                if (player.hasEffect(MobEffects.SLOW_FALLING)) {
                    return true;
                }
                double hurt = Math.ceil((fall - player.getAttributeValue(Attributes.SAFE_FALL_DISTANCE))
                        * player.getAttributeValue(Attributes.FALL_DAMAGE_MULTIPLIER));
                return hurt < player.getHealth() + player.getAbsorptionAmount();
            }
        }
        return false;
    }

    /** The nearest place within the search where he can stand: firm ground under his feet and safe around him. */
    @Nullable
    static Vec3 nearestSafe(ServerLevel level, ServerPlayer player, Vec3 around) {
        EntityDimensions standing = player.getDimensions(Pose.STANDING);
        BlockPos from = BlockPos.containing(around);
        for (BlockPos offset : OFFSETS) {
            BlockPos feet = from.offset(offset);
            Vec3 place = Vec3.atBottomCenterOf(feet);
            if (!StandingPlaces.canStand(level, player, standing, place, player.getY())) {
                continue;
            }
            BlockPos ground = feet.below();
            if (level.getBlockState(ground).isFaceSturdy(level, ground, Direction.UP)) {
                return place;
            }
        }
        return null;
    }

    // Every offset of the search, nearest first; at one distance the higher first, then by x and z.
    private static List<BlockPos> offsets() {
        List<BlockPos> all = new ArrayList<>();
        for (int x = -REACH; x <= REACH; x++) {
            for (int y = -REACH; y <= REACH; y++) {
                for (int z = -REACH; z <= REACH; z++) {
                    all.add(new BlockPos(x, y, z));
                }
            }
        }
        all.sort(Comparator.<BlockPos>comparingInt(p -> p.getX() * p.getX() + p.getY() * p.getY() + p.getZ() * p.getZ())
                .thenComparingInt(p -> -p.getY())
                .thenComparingInt(BlockPos::getX)
                .thenComparingInt(BlockPos::getZ));
        return List.copyOf(all);
    }
}
