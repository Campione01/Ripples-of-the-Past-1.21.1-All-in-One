package rotp.core.api.interplay;

import java.util.EnumSet;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import rotp.core.api.world.FinishedChunks;
import rotp.core.core.JojoMod;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** Sheer Heart Attack's heat override. A block or a Stand body is a diversion, never a synthetic combat target. */
public final class HeatSeekingGoal extends Goal {
	private static final ResourceLocation RULE = JojoMod.resLoc("sheer_heart_heat");
	private final Mob mob;
	private final BooleanSupplier idle;
	@Nullable private Source focus;
	private int nextScan;
	private int slice;

	public HeatSeekingGoal(Mob mob, BooleanSupplier idle) {
		this.mob = mob;
		this.idle = idle;
		// The owner's retaliation goal claims MOVE on the target selector, independently of TARGET.
		setFlags(EnumSet.of(Flag.TARGET, Flag.MOVE));
	}

	@Override
	public boolean canUse() {
		if (idle.getAsBoolean() || mob.level().isClientSide()) {
			return false;
		}
		boolean keep = focus != null && valid(focus);
		if (mob.tickCount < nextScan || !InterplayConfig.enabled(RULE)) {
			return keep;
		}
		nextScan = mob.tickCount + 4;
		Search search = new Search();
		if (keep) {
			search.offer(focus);
		}
		Source best = search.hottest();
		if (best == null || best.equals(focus)) {
			return keep;
		}
		return InterplayRules.trigger(RULE, Element.FIRE, mob, best.entity(), best.pos(), () -> focus = best) || keep;
	}

	@Override
	public boolean canContinueToUse() {
		return canUse();
	}

	@Override
	public void tick() {
		LivingEntity target = focus.target();
		if (mob.getTarget() != target) {
			mob.setTarget(target);
		}
	}

	@Override
	public void stop() {
		if (focus != null && focus.target() != null && mob.getTarget() == focus.target()) {
			mob.setTarget(null);
		}
		focus = null;
	}

	private record Source(@Nullable Entity entity, @Nullable BlockPos block) {
		BlockPos pos() {
			return entity != null ? entity.blockPosition() : block;
		}

		Vec3 position() {
			return entity != null ? entity.position() : Vec3.atBottomCenterOf(block);
		}

		@Nullable LivingEntity target() {
			return entity instanceof LivingEntity living && !(living instanceof StandEntity) ? living : null;
		}
	}

	private int blockHeat(BlockPos pos) {
		LevelChunk chunk = mob.level().getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
		return chunk == null ? 0 : HeatSources.heatOf(chunk.getBlockState(pos));
	}

	private boolean visible(Source source) {
		BlockPos from = mob.blockPosition();
		BlockPos to = source.pos();
		if (Math.max(from.getY(), to.getY()) < mob.level().getMinBuildHeight()
				|| Math.min(from.getY(), to.getY()) >= mob.level().getMaxBuildHeight()
				|| !FinishedChunks.areReady(mob.level(), BlockPos.min(from, to).offset(-1, 0, -1),
						BlockPos.max(from, to).offset(1, 0, 1))) {
			return false;
		}
		if (source.entity() != null) {
			return mob.getSensing().hasLineOfSight(source.entity());
		}
		BlockHitResult hit = mob.level().clip(new ClipContext(mob.getEyePosition(), Vec3.atCenterOf(to),
				ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mob));
		return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(to);
	}

	private boolean eligible(Entity entity) {
		if (!entity.isAlive() || entity.level() != mob.level() || entity.isSpectator() || mob.isAlliedTo(entity)) {
			return false;
		}
		if (entity instanceof StandEntity stand) {
			LivingEntity user = stand.getUser();
			return user != null && mob.canAttack(user) && !mob.isAlliedTo(user);
		}
		if (entity instanceof Projectile projectile && projectile.getOwner() != null && mob.isAlliedTo(projectile.getOwner())) {
			return false;
		}
		return !(entity instanceof LivingEntity living) || mob.canAttack(living);
	}

	private boolean valid(Source source) {
		double range = mob.getAttributeValue(Attributes.FOLLOW_RANGE);
		Entity entity = source.entity();
		return mob.distanceToSqr(source.position()) <= range * range
				&& (entity != null ? eligible(entity) && Interplay.heatOf(entity) > 0 : blockHeat(source.pos()) > 0)
				&& visible(source);
	}

	private final class Search {
		private final double range = mob.getAttributeValue(Attributes.FOLLOW_RANGE);
		private Source best;
		private int highest;
		private double nearest;

		@Nullable Source hottest() {
			for (Entity entity : mob.level().getEntities(mob, mob.getBoundingBox().inflate(range))) {
				int heat = Interplay.heatOf(entity);
				if (heat > 0 && eligible(entity)) {
					offer(new Source(entity, null), heat);
				}
			}
			// Always sample the immediate surroundings. Sweep one farther horizontal layer per scan,
			// keeping a previously discovered hot block even on scans of a different layer.
			BlockPos origin = mob.blockPosition();
			int radius = Math.min(16, (int) Math.ceil(range));
			int height = slice++ % 9 - 4;
			sample(origin.offset(-3, -2, -3), origin.offset(3, 2, 3));
			sample(origin.offset(-radius, height, -radius), origin.offset(radius, height, radius));
			return best;
		}

		private void sample(BlockPos from, BlockPos to) {
			for (BlockPos pos : BlockPos.betweenClosed(from, to)) {
				int heat = blockHeat(pos);
				if (heat > 0 && heat >= highest) {
					offer(new Source(null, pos.immutable()), heat);
				}
			}
		}

		private void offer(Source source) {
			offer(source, source.entity() != null ? Interplay.heatOf(source.entity()) : blockHeat(source.pos()));
		}

		private void offer(Source source, int heat) {
			double distance = mob.distanceToSqr(source.position());
			if (distance <= range * range && (heat > highest || heat == highest && distance < nearest) && visible(source)) {
				best = source;
				highest = heat;
				nearest = distance;
			}
		}
	}

	/** Register on the movement selector ahead of the ordinary swell and melee goals. The bomb still owns
	 * its fuse, detonation, griefing policy, summon link and post-blast idle. */
	public Goal approach(double startSquared, double keepSquared, IntConsumer swellDirection) {
		return new Goal() {
			private Source previous;
			private boolean swelling;
			private int nextPath;

			{
				setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
			}

			@Override
			public boolean canUse() {
				return focus != null && !idle.getAsBoolean();
			}

			@Override
			public boolean requiresUpdateEveryTick() {
				return true;
			}

			@Override
			public void tick() {
				if (!canUse() || !valid(focus) || mob.getTarget() != focus.target()) {
					stop();
					return;
				}
				if (!focus.equals(previous)) {
					previous = focus;
					swelling = false;
					nextPath = 0;
				}
				Vec3 position = focus.position();
				mob.getLookControl().setLookAt(position.x, position.y, position.z);
				double distance = mob.distanceToSqr(position);
				swelling = swelling ? distance <= keepSquared : distance < startSquared;
				swellDirection.accept(swelling ? 1 : -1);
				if (swelling) {
					mob.getNavigation().stop();
				}
				else if (mob.tickCount >= nextPath) {
					// Reach an adjacent node even when the source itself is unsafe to stand on.
					mob.getNavigation().moveTo(mob.getNavigation().createPath(focus.pos(), 1), 1.0D);
					nextPath = mob.tickCount + 5;
				}
			}

			@Override
			public void stop() {
				previous = null;
				swelling = false;
				swellDirection.accept(-1);
				mob.getNavigation().stop();
			}
		};
	}
}
