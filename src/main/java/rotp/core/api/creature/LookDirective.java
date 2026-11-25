package rotp.core.api.creature;

import java.lang.ref.WeakReference;
import java.util.Objects;

import javax.annotation.Nullable;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Where a mob looks: at an entity's eyes, or at a point. */
public final class LookDirective implements Directive {
	@Nullable private final Vec3 position;
	@Nullable private final WeakReference<Entity> entity;

	private LookDirective(@Nullable Vec3 position, @Nullable Entity entity) {
		this.position = position;
		this.entity = entity != null ? new WeakReference<>(entity) : null;
	}

	public static LookDirective at(Entity entity) {
		return new LookDirective(null, Objects.requireNonNull(entity, "entity"));
	}

	public static LookDirective at(Vec3 position) {
		return new LookDirective(Objects.requireNonNull(position, "position"), null);
	}

	@Override
	public ControlSlot slot() {
		return ControlSlot.LOOK;
	}

	@Nullable
	public Entity entity() {
		Entity looked = entity != null ? entity.get() : null;
		return looked != null && !looked.isRemoved() ? looked : null;
	}

	/** The point to look at, null once the entity looked at is gone. */
	@Nullable
	public Vec3 point() {
		if (entity == null) {
			return position;
		}
		Entity looked = entity();
		return looked != null ? looked.getEyePosition() : null;
	}
}
