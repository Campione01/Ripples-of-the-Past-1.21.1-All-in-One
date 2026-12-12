package rotp.addons.spin.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.CommonHooks;
import rotp.addons.spin.item.SteelBallItem;
import rotp.addons.spin.power.SpinData;
import rotp.core.impl.stands.crazydiamond.CrazyDBlockBulletAbility;
import rotp.core.subsystems.ServerBlockDestroyTracker;

public final class SpinShardShooting {
    public static final float MIN_SHARD_COST = 1;
    private static final int NO_MATERIAL_TICKS = 20;
    private static final int MAX_TICKS = 200;
    private static final Direction[] SHARD_SOURCES = {
        Direction.EAST, Direction.WEST, Direction.SOUTH, Direction.NORTH, Direction.UP, Direction.DOWN
    };

    private SpinShardShooting() {}

    /** Returns whether the dropped ball should continue drilling before it returns to the owner. */
    public static boolean tick(ServerLevel level, SteelBallEntity ball, ServerPlayer player, int elapsed) {
        if (elapsed >= MAX_TICKS || SpinData.of(player).isEmpty() || !SpinData.hasEnergy(player, MIN_SHARD_COST)) {
            return false;
        }
        ball.move(MoverType.SELF, new Vec3(0, -Math.min(0.8D, elapsed * 0.05D), 0));
        if (elapsed % 3 != 0) return true;
        for (Direction direction : SHARD_SOURCES) {
            BlockPos pos = ball.blockPosition().relative(direction);
            if (!level.hasChunkAt(pos) || !level.mayInteract(player, pos)
                    || !player.mayUseItemAt(pos, direction.getOpposite(), ItemStack.EMPTY)) {
                continue;
            }
            var state = level.getBlockState(pos);
            float hardness = state.getDestroySpeed(level, pos);
            if (!CrazyDBlockBulletAbility.hardMaterial(state)
                    || !SpinBlock.canSpin(state.isAir(), hardness, state.getFluidState().isEmpty(), state.hasBlockEntity())) {
                continue;
            }

            boolean golden = !SteelBallItem.isChipped(ball.getPickupItemStackOrigin())
                    && SpinData.goldenMultiplier(level, player, false) > 1.0D;
            float cost = golden ? MIN_SHARD_COST : hardness + MIN_SHARD_COST;
            if (!SpinData.hasEnergy(player, cost)) return false;
            SpunBlockEntity shard = SpunBlockEntity.shard(level, player, ball, state);
            if (!level.addFreshEntity(shard)) return false;
            if (level.getBlockState(pos) != state || !SpinData.consumeEnergy(player, cost)) {
                shard.discard();
                return false;
            }
            float progress = ServerBlockDestroyTracker.addBlockDestroyProgress(level, ball, pos, state, 0.4F).progressNew;
            if (progress >= 1.0F) {
                if (!CommonHooks.fireBlockBreak(level, player.gameMode.getGameModeForPlayer(), player, pos, state).isCanceled()
                        && level.getBlockState(pos) == state) {
                    level.destroyBlock(pos, false, ball);
                }
            }
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state).setPos(pos),
                    ball.getX(), ball.getY(), ball.getZ(), 3, 0, 0, 0, 0.15D);
            return true;
        }
        return elapsed < NO_MATERIAL_TICKS;
    }
}
