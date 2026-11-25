package rotp.core.api.creature;

import java.lang.ref.WeakReference;
import java.util.Objects;

import javax.annotation.Nullable;

import net.minecraft.world.entity.LivingEntity;

/** The target a mob holds: its own fighting goals then go for it, and no other target goal replaces it. */
public final class TargetDirective implements Directive {
	private final WeakReference<LivingEntity> target;

	private TargetDirective(LivingEntity target) {
		this.target = new WeakReference<>(target);
	}

	public static TargetDirective of(LivingEntity target) {
		return new TargetDirective(Objects.requireNonNull(target, "target"));
	}

	@Override
	public ControlSlot slot() {
		return ControlSlot.TARGET;
	}

	/** The target while it is alive and in the world. */
	@Nullable
	public LivingEntity target() {
		LivingEntity held = target.get();
		return held != null && held.isAlive() && !held.isRemoved() ? held : null;
	}
}
