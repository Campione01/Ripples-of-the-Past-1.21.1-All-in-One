package rotp.core.subsystems.entity_puppetcontrol;

import java.util.function.Supplier;

import javax.annotation.Nullable;

import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.entity_possessionv2.LivingComponentPossession;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.PartEntity;

/** What a steered body has right before its eyes, by the look its guide has on the server. Server thread. */
public final class BodyCrosshair {
	private final LivingEntity body;
	private final Supplier<Vec3> look;

	/** @param look the direction its guide looks in, of length 1 */
	public BodyCrosshair(LivingEntity body, Supplier<Vec3> look) {
		this.body = body;
		this.look = look;
	}

	public Vec3 look() {
		return look.get();
	}

	/** The nearest being or block; where neither is, a miss at the end of the reach. */
	public HitResult pick(double reachBlocks, float marginBlocks, ClipContext.Block blocks) {
		Vec3 eyes = body.getEyePosition();
		Vec3 end = eyes.add(look().scale(reachBlocks));
		BlockHitResult block = body.level().clip(new ClipContext(eyes, end, blocks, ClipContext.Fluid.NONE, body));
		if (block.getType() != HitResult.Type.MISS) {
			end = block.getLocation();
		}
		EntityHitResult found = ProjectileUtil.getEntityHitResult(body.level(), body, eyes, end,
				new AABB(eyes, end).inflate(1.0D), this::canBeAimedAt, marginBlocks);
		if (found == null) {
			return block;
		}
		Entity entity = found.getEntity();
		return new EntityHitResult(entity,
				entity.getBoundingBox().inflate(marginBlocks).clip(eyes, end).orElse(eyes));
	}

	public HitResult nothing(double reachBlocks) {
		Vec3 end = body.getEyePosition().add(look().scale(reachBlocks));
		return BlockHitResult.miss(end, Direction.getNearest(look()), BlockPos.containing(end));
	}

	/** A Stand feels nothing of a body like this, and whoever hides inside one is not there to be hit. */
	public boolean canBeAimedAt(Entity entity) {
		return entity.isPickable() && !entity.isSpectator() && !(entity instanceof StandEntity)
				&& !entity.isPassengerOfSameVehicle(body) && !LivingComponentPossession.isPossessingSomeone(entity);
	}

	/** Who is hit, the whole being for a part of one; null for anything that does not live. Either side. */
	@Nullable
	public static LivingEntity beingIn(@Nullable HitResult hit) {
		return hit instanceof EntityHitResult found ? beingOf(found.getEntity()) : null;
	}

	/** Likewise for what a client said it saw. */
	@Nullable
	public static LivingEntity beingOf(@Nullable Entity seen) {
		Entity entity = seen instanceof PartEntity<?> part ? part.getParent() : seen;
		return entity instanceof LivingEntity being && being.isAlive() && !(being instanceof StandEntity) ? being : null;
	}
}
