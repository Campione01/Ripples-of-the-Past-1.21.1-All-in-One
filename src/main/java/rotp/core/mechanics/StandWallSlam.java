package rotp.core.mechanics;

import java.util.EnumSet;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import rotp.core.api.interplay.InterplayRules;
import rotp.core.api.interplay.StandRedstoneUtil;
import rotp.core.api.simulation.EntitySimulations;
import rotp.core.api.stand.StandBlockBreaking;
import rotp.core.api.world.FinishedChunks;
import rotp.core.core.JojoMod;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.JojoModUtil;

/** One reaction of each kind per Stand launch, including contact with passable blocks. */
final class StandWallSlam {
	private static final ResourceLocation RULE = JojoMod.resLoc("wall_slam");
	private static final double EPSILON = 1.0E-7;
	private enum Reaction { BURN, IMPALE, PRICK, CHILL, RING, PLAY, COLLAPSE }
	private static final Map<Block, Reaction> REACTIONS = Map.of(
			Blocks.MAGMA_BLOCK, Reaction.BURN,
			Blocks.POINTED_DRIPSTONE, Reaction.IMPALE,
			Blocks.SWEET_BERRY_BUSH, Reaction.PRICK,
			Blocks.POWDER_SNOW, Reaction.CHILL,
			Blocks.BELL, Reaction.RING,
			Blocks.NOTE_BLOCK, Reaction.PLAY,
			Blocks.SCAFFOLDING, Reaction.COLLAPSE);
	private final EnumSet<Reaction> fired = EnumSet.noneOf(Reaction.class);

	void check(KnockbackCollisionImpact impact, ServerLevel level, StandEntity stand, Vec3 requested, Vec3 clipped) {
		if (EntitySimulations.isSimulated(impact.entity) || EntitySimulations.isSimulated(stand)) return;
		// Vanilla resolves Y first, then the larger horizontal component. Only sweep the distance it allowed.
		// The 1.16 wall-damage scan inflates the body and omits a lone contact. Leave that scan intact.
		AABB box = impact.entity.getBoundingBox().move(0, clipped.y, 0);
		if (Math.abs(requested.x) < Math.abs(requested.z)) {
			sweep(impact, level, stand, box, Axis.Z, requested.z, clipped.z);
			sweep(impact, level, stand, box.move(0, 0, clipped.z), Axis.X, requested.x, clipped.x);
		}
		else {
			sweep(impact, level, stand, box, Axis.X, requested.x, clipped.x);
			sweep(impact, level, stand, box.move(clipped.x, 0, 0), Axis.Z, requested.z, clipped.z);
		}
	}

	private void sweep(KnockbackCollisionImpact impact, ServerLevel level, StandEntity stand, AABB start,
			Axis axis, double requested, double clipped) {
		if (Math.abs(requested) < EPSILON) return;
		LivingEntity target = impact.asLiving;
		double reach = clipped + Math.copySign(EPSILON, requested);
		AABB swept = axis == Axis.X ? start.expandTowards(reach, 0, 0) : start.expandTowards(0, 0, reach);
		Direction face = axis == Axis.X ? (requested > 0 ? Direction.WEST : Direction.EAST)
				: (requested > 0 ? Direction.NORTH : Direction.SOUTH);
		BlockPos.betweenClosedStream(swept).forEach(cursor -> {
			if (!target.isAlive() || !FinishedChunks.isReady(level, cursor)) return;
			BlockState state = level.getBlockState(cursor);
			Reaction reaction = REACTIONS.get(state.getBlock());
			if (reaction == null || fired.contains(reaction)) return;
			BlockPos pos = cursor.immutable();
			// Bushes, snow and scaffolding react as the body enters their cell even without a solid face.
			VoxelShape shape = switch (reaction) {
			case PRICK, CHILL, COLLAPSE -> Shapes.block();
			default -> state.getCollisionShape(level, pos, CollisionContext.of(target));
			};
			double contact = shape.collide(axis, start.move(-pos.getX(), -pos.getY(), -pos.getZ()), requested);
			if (contact == requested || Math.abs(contact) > Math.abs(clipped) + EPSILON) return;
			if (reaction == Reaction.COLLAPSE && !(StandBlockBreaking.handsMayBreak(stand, pos)
					&& JojoModUtil.canEntityDestroy(level, pos, state, stand))) return;
			if (reaction == Reaction.CHILL && (!target.canFreeze()
					|| target.getTicksFrozen() >= target.getTicksRequiredToFreeze() - 1)) return;
			if (reaction == Reaction.BURN && target.fireImmune()) return;
			InterplayRules.trigger(RULE, null, stand, target, pos, () -> {
				fired.add(reaction);
				switch (reaction) {
				case BURN -> target.igniteForTicks(60);
				case IMPALE -> impact.hurtTarget(target, level.damageSources().stalagmite(), 2);
				case PRICK -> impact.hurtTarget(target, level.damageSources().sweetBerryBush(), 1);
				case CHILL -> target.setTicksFrozen(Math.min(target.getTicksRequiredToFreeze() - 1, target.getTicksFrozen() + 40));
				case RING, PLAY -> StandRedstoneUtil.ringOrPlay(level, pos, target, face);
				case COLLAPSE -> {
					if (level.getBlockState(pos).is(Blocks.SCAFFOLDING) && StandBlockBreaking.hit(level, pos, stand)) {
						LivingEntity user = stand.getUser();
						level.destroyBlock(pos, user == null || JojoModUtil.dropBrokenBlock(user), stand);
					}
				}
				}
			});
		});
	}
}
