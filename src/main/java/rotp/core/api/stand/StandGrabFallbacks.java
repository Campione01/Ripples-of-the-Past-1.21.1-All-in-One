package rotp.core.api.stand;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiFunction;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import net.minecraft.world.entity.LivingEntity;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** What a Stand's grab reaches for when there is neither a being nor a block before the Stand. */
public final class StandGrabFallbacks {
	private static final List<BiFunction<StandEntity, LivingEntity, LivingEntity>> FALLBACKS = new CopyOnWriteArrayList<>();

	private StandGrabFallbacks() {}

	/**
	 * @param fallback asked on both sides with the Stand and its user, never for a Stand its user steers from afar: who is to
	 *                 be taken hold of, or null for nobody. The first who names somebody is followed.
	 */
	public static void register(BiFunction<StandEntity, LivingEntity, LivingEntity> fallback) {
		FALLBACKS.add(Objects.requireNonNull(fallback));
	}

	@ApiStatus.Internal
	@Nullable
	public static LivingEntity find(StandEntity stand, LivingEntity user) {
		for (var fallback : FALLBACKS) {
			LivingEntity target = fallback.apply(stand, user);
			if (target != null) {
				return target;
			}
		}
		return null;
	}
}
