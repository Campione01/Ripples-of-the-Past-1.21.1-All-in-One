package rotp.core.subsystems.creature.orders;

import javax.annotation.Nullable;

import rotp.core.api.creature.CommanderProfile;
import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.OrderBehaviour;
import rotp.core.api.creature.OrderContext;
import rotp.core.api.creature.OrderLimits;
import rotp.core.api.creature.OrderParam;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** 召回: a Go to its issuer, with the profile's Go to numbers (a minute when the profile offers no Go to). */
public final class RecallOrder implements OrderBehaviour {
	static final int DEFAULT_TICKS = 60 * 20;
	private static final int LANDING_RADIUS = 4;

	@Override
	public void start(OrderContext order, boolean resumed) {
		Mob creature = order.creature();
		ServerPlayer issuer = order.issuerPlayer();
		if (issuer == null || issuer.level() != creature.level()) {
			return;
		}
		CommanderProfile profile = CreatureOrders.profile(order.profile());
		if (profile != null && creature.distanceToSqr(issuer) > profile.recallTeleport() * profile.recallTeleport()
				&& !creature.isVehicle() && !creature.isPassenger() && !creature.isLeashed()) {
			Vec3 landing = nearestLanding(issuer.serverLevel(), creature, issuer.position());
			if (landing != null) {
				creature.teleportTo(landing.x, landing.y, landing.z);
				if (creature.position().equals(landing)) {
					creature.getNavigation().stop();
					creature.setDeltaMovement(Vec3.ZERO);
					return;
				}
			}
		}
		OrderLimits limits = profile != null ? profile.limits(CoreOrders.GO_TO.getId(), issuer) : null;
		// a profile's Go to of no time limit gives one: it ends on arrival anyway
		int ticks = limits != null ? limits.maxTicks() : DEFAULT_TICKS;
		CreatureOrders.impose(creature, CoreOrders.GO_TO.get(),
				OrderParam.position(issuer.level().dimension(), issuer.position()), order.issuer(), order.profile(), ticks,
				false, order.isImplicit());
	}

	@Nullable
	private static Vec3 nearestLanding(ServerLevel level, Mob creature, Vec3 issuer) {
		AABB original = creature.getBoundingBox();
		Vec3 start = creature.position();
		if (safe(level, creature, original.move(issuer.subtract(start)))) {
			return issuer;
		}
		BlockPos centre = BlockPos.containing(issuer);
		int radius = LANDING_RADIUS;
		Vec3 nearest = null;
		double bestDistance = Double.POSITIVE_INFINITY;
		for (BlockPos pos : BlockPos.betweenClosed(centre.offset(-radius, -radius, -radius), centre.offset(radius, radius, radius))) {
			Vec3 candidate = Vec3.atBottomCenterOf(pos);
			double distance = candidate.distanceToSqr(issuer);
			if (distance <= radius * radius && distance < bestDistance
					&& safe(level, creature, original.move(candidate.subtract(start)))) {
				nearest = candidate;
				bestDistance = distance;
			}
		}
		return nearest;
	}

	private static boolean safe(ServerLevel level, Mob creature, AABB box) {
		WorldBorder border = level.getWorldBorder();
		if (box.minX < border.getMinX() || box.maxX > border.getMaxX()
				|| box.minZ < border.getMinZ() || box.maxZ > border.getMaxZ()) {
			return false;
		}
		BlockPos min = BlockPos.containing(box.minX, Math.nextDown(box.minY), box.minZ);
		BlockPos max = BlockPos.containing(Math.nextDown(box.maxX), Math.nextDown(box.maxY), Math.nextDown(box.maxZ));
		if (level.isOutsideBuildHeight(min) || level.isOutsideBuildHeight(max)) {
			return false;
		}
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int x = min.getX(); x <= max.getX(); x++) {
			for (int z = min.getZ(); z <= max.getZ(); z++) {
				var chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
				if (chunk == null) {
					return false;
				}
				for (int y = min.getY(); y <= max.getY(); y++) {
					pos.set(x, y, z);
					BlockState state = chunk.getBlockState(pos);
					if (hazardous(state) || y == min.getY() && !state.isFaceSturdy(level, pos, Direction.UP)) {
						return false;
					}
				}
			}
		}
		return level.noCollision(creature, box);
	}

	private static boolean hazardous(BlockState state) {
		return state.getFluidState().is(FluidTags.LAVA) || state.is(BlockTags.FIRE)
				|| state.is(Blocks.POWDER_SNOW) || state.is(Blocks.MAGMA_BLOCK) || state.is(Blocks.CACTUS);
	}
}
