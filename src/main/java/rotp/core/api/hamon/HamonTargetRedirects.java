package rotp.core.api.hamon;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiFunction;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.subsystems.target.ActionTarget;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/** Conduct Hamon to a living endpoint through a medium the user is aiming at. */
public final class HamonTargetRedirects {
	private static final List<BiFunction<LivingEntity, Entity, ActionTarget>> REDIRECTS = new CopyOnWriteArrayList<>();
	private static final List<ClearanceRedirect> CLEARANCE_REDIRECTS = new CopyOnWriteArrayList<>();
	// farther than any block a user can aim at
	private static final double BLOCK_AIM_RAY = 64.0D;

	/**
	 * A provider that is also asked while the user aims at a block. {@code clearance} is how far from the user's eyes
	 * the aim runs before it meets that block, infinite for an empty aim; a medium beyond it lies behind the block.
	 */
	@FunctionalInterface
	public interface ClearanceRedirect {
		@Nullable
		ActionTarget redirect(LivingEntity user, @Nullable Entity current, double clearance);
	}

	private HamonTargetRedirects() {}

	/**
	 * A provider receives the current entity, or null for an empty aim. Return null when there is no contact. It is
	 * never asked while the user aims at a block, as it cannot tell a medium behind it; see
	 * {@link #registerWithClearance}.
	 */
	public static void register(BiFunction<LivingEntity, Entity, ActionTarget> redirect) {
		REDIRECTS.add(Objects.requireNonNull(redirect));
	}

	/** As {@link #register}, and also asked while the user aims at a block, with the aim's clearance. */
	public static void registerWithClearance(ClearanceRedirect redirect) {
		CLEARANCE_REDIRECTS.add(Objects.requireNonNull(redirect));
	}

	@ApiStatus.Internal
	@Nullable
	public static LivingEntity find(LivingEntity user, @Nullable Entity current) {
		return find(user, current, Double.POSITIVE_INFINITY, true);
	}

	@Nullable
	private static LivingEntity find(LivingEntity user, @Nullable Entity current, double clearance, boolean emptyAim) {
		if (emptyAim) {
			for (var redirect : REDIRECTS) {
				LivingEntity endpoint = endpoint(user, current, redirect.apply(user, current));
				if (endpoint != null) {
					return endpoint;
				}
			}
		}
		for (var redirect : CLEARANCE_REDIRECTS) {
			LivingEntity endpoint = endpoint(user, current, redirect.redirect(user, current, clearance));
			if (endpoint != null) {
				return endpoint;
			}
		}
		return null;
	}

	@Nullable
	private static LivingEntity endpoint(LivingEntity user, @Nullable Entity current, @Nullable ActionTarget target) {
		return target != null && target.getEntity() instanceof LivingEntity living && living != user
				&& living.level() == user.level() && living.isAlive() && (current == null || current == living) ? living : null;
	}

	@ApiStatus.Internal
	public static ActionTarget aim(LivingEntity user, ActionTarget current) {
		LivingEntity target = switch (current.getType()) {
			case EMPTY -> REDIRECTS.isEmpty() && CLEARANCE_REDIRECTS.isEmpty() ? null
					: find(user, null, Double.POSITIVE_INFINITY, true);
			// a conductor lying over the ground is aimed at with the ground right behind it
			case BLOCK -> CLEARANCE_REDIRECTS.isEmpty() ? null : find(user, null, clearance(user, current.getBlockPos()), false);
			default -> null;
		};
		return target != null ? new ActionTarget(target) : current;
	}

	/** How far the user's look runs before it meets the block; 0 when it does not meet it. */
	@ApiStatus.Internal
	public static double clearance(LivingEntity user, BlockPos pos) {
		Level level = user.level();
		Vec3 eye = user.getEyePosition();
		// the head's view, as the client's pick that found the block
		BlockHitResult hit = level.getBlockState(pos).getShape(level, pos, CollisionContext.of(user))
				.clip(eye, eye.add(user.getViewVector(1.0F).scale(BLOCK_AIM_RAY)), pos);
		return hit != null ? eye.distanceTo(hit.getLocation()) : 0.0D;
	}

	/** A distant entity only counts as reachable while the user is aiming at its conductor. */
	@ApiStatus.Internal
	public static boolean isReachable(LivingEntity user, Entity target) {
		return target instanceof LivingEntity && find(user, target) == target;
	}
}
