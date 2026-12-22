package rotp.core.subsystems.entity_puppetcontrol.mob;

import javax.annotation.Nullable;

import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.entity_possessionv2.LivingComponentPossession;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.PartEntity;

/** What a steered creature has right before its eyes, by the look the server knows. Server thread. */
final class MobCrosshair {
	private final SteeredMob steered;
	private final Mob mob;

	MobCrosshair(SteeredMob steered) {
		this.steered = steered;
		this.mob = steered.mob();
	}

	Vec3 look() {
		return Vec3.directionFromRotation(steered.xRot(), steered.yRot());
	}

	/** The nearest being or block; where neither is, a miss at the end of the reach. */
	HitResult pick(double reachBlocks, float marginBlocks, ClipContext.Block blocks) {
		Vec3 eyes = mob.getEyePosition();
		Vec3 end = eyes.add(look().scale(reachBlocks));
		BlockHitResult block = mob.level().clip(new ClipContext(eyes, end, blocks, ClipContext.Fluid.NONE, mob));
		if (block.getType() != HitResult.Type.MISS) {
			end = block.getLocation();
		}
		EntityHitResult found = ProjectileUtil.getEntityHitResult(mob.level(), mob, eyes, end,
				new AABB(eyes, end).inflate(1.0D), this::canBeAimedAt, marginBlocks);
		if (found == null) {
			return block;
		}
		Entity entity = found.getEntity();
		return new EntityHitResult(entity,
				entity.getBoundingBox().inflate(marginBlocks).clip(eyes, end).orElse(eyes));
	}

	HitResult nothing(double reachBlocks) {
		Vec3 end = mob.getEyePosition().add(look().scale(reachBlocks));
		return BlockHitResult.miss(end, Direction.getNearest(look()), BlockPos.containing(end));
	}

	/** A Stand feels nothing of a creature, and whoever hides inside a body is not there to be hit. */
	boolean canBeAimedAt(Entity entity) {
		return entity.isPickable() && !entity.isSpectator() && !(entity instanceof StandEntity)
				&& !entity.isPassengerOfSameVehicle(mob) && !LivingComponentPossession.isPossessingSomeone(entity);
	}

	/** Who is hit, the whole being for a part of one; null for anything that does not live. */
	@Nullable
	static LivingEntity beingIn(@Nullable HitResult hit) {
		if (!(hit instanceof EntityHitResult found)) {
			return null;
		}
		Entity entity = found.getEntity() instanceof PartEntity<?> part ? part.getParent() : found.getEntity();
		return entity instanceof LivingEntity being && being.isAlive() && !(being instanceof StandEntity) ? being : null;
	}
}
