package rotp.core.api.hamon;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiFunction;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.subsystems.target.ActionTarget;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/** Conduct Hamon to a living endpoint through a medium the user is aiming at. */
public final class HamonTargetRedirects {
	private static final List<BiFunction<LivingEntity, Entity, ActionTarget>> REDIRECTS = new CopyOnWriteArrayList<>();

	private HamonTargetRedirects() {}

	/** A provider receives the current entity, or null for an empty aim. Return null when there is no contact. */
	public static void register(BiFunction<LivingEntity, Entity, ActionTarget> redirect) {
		REDIRECTS.add(Objects.requireNonNull(redirect));
	}

	@ApiStatus.Internal
	@Nullable
	public static LivingEntity find(LivingEntity user, @Nullable Entity current) {
		for (var redirect : REDIRECTS) {
			ActionTarget target = redirect.apply(user, current);
			if (target != null && target.getEntity() instanceof LivingEntity living && living != user
					&& living.level() == user.level() && living.isAlive() && (current == null || current == living)) {
				return living;
			}
		}
		return null;
	}

	@ApiStatus.Internal
	public static ActionTarget aim(LivingEntity user, ActionTarget current) {
		if (REDIRECTS.isEmpty() || current.getType() != ActionTarget.TargetType.EMPTY) {
			return current;
		}
		LivingEntity target = find(user, null);
		return target != null ? new ActionTarget(target) : current;
	}

	/** A distant entity only counts as reachable while the user is aiming at its conductor. */
	@ApiStatus.Internal
	public static boolean isReachable(LivingEntity user, Entity target) {
		return target instanceof LivingEntity && find(user, target) == target;
	}
}
