package rotp.core.api.stand;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiFunction;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTarget;

/** A punch can reach a living target through something the strike intersects, such as a fishing line. */
public final class StandPunchTargetRedirects {
	private static final List<BiFunction<StandEntity, ActionTarget, ActionTarget>> REDIRECTS = new CopyOnWriteArrayList<>();

	private StandPunchTargetRedirects() {}

	/** The first provider to establish contact returns the conducted target. Return null for an ordinary strike. */
	public static void register(BiFunction<StandEntity, ActionTarget, ActionTarget> redirect) {
		REDIRECTS.add(Objects.requireNonNull(redirect));
	}

	@ApiStatus.Internal
	@Nullable
	public static ActionTarget find(StandEntity stand, @Nullable ActionTarget current) {
		for (var redirect : REDIRECTS) {
			ActionTarget target = redirect.apply(stand, current);
			if (target != null) {
				return target;
			}
		}
		return null;
	}
}
