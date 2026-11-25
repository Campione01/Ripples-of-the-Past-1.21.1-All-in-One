package rotp.core.api.creature;

import java.lang.ref.WeakReference;
import java.util.Objects;

import javax.annotation.Nullable;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Where a mob goes. TO: to a point, then holds within {@code near} of it (pushed away, it walks back). FOLLOW: an entity,
 * setting off when farther than {@code far} and stopping within {@code near}. With an engage radius above 0 the mob
 * leaves its post to its own fighting goals while its target is within that radius of the point (or of the followed
 * entity), and comes back after.
 */
public final class MoveDirective implements Directive {
	public enum Kind {
		TO,
		FOLLOW
	}

	private final Kind kind;
	@Nullable private final Vec3 position;
	@Nullable private final WeakReference<Entity> entity;
	private final double speed;
	private final double near;
	private final double far;
	private final double engageRadius;

	private MoveDirective(Kind kind, @Nullable Vec3 position, @Nullable Entity entity, double speed, double near,
			double far, double engageRadius) {
		this.kind = kind;
		this.position = position;
		this.entity = entity != null ? new WeakReference<>(entity) : null;
		this.speed = speed;
		this.near = near;
		this.far = Math.max(far, near);
		this.engageRadius = engageRadius;
	}

	public static MoveDirective to(Vec3 position, double speed, double radius) {
		return new MoveDirective(Kind.TO, Objects.requireNonNull(position, "position"), null, speed, radius, radius, 0.0D);
	}

	public static MoveDirective follow(Entity entity, double speed, double near, double far) {
		return new MoveDirective(Kind.FOLLOW, null, Objects.requireNonNull(entity, "entity"), speed, near, far, 0.0D);
	}

	public MoveDirective withEngageRadius(double radius) {
		return new MoveDirective(kind, position, entity(), speed, near, far, radius);
	}

	@Override
	public ControlSlot slot() {
		return ControlSlot.MOVE;
	}

	public Kind kind() {
		return kind;
	}

	/** The followed entity, null for TO or once it is gone. */
	@Nullable
	public Entity entity() {
		Entity followed = entity != null ? entity.get() : null;
		return followed != null && !followed.isRemoved() ? followed : null;
	}

	/** The point it goes to, or the followed entity's position; null when the followed entity is gone. */
	@Nullable
	public Vec3 anchor() {
		if (kind == Kind.TO) {
			return position;
		}
		Entity followed = entity();
		return followed != null ? followed.position() : null;
	}

	public double speed() {
		return speed;
	}

	public double near() {
		return near;
	}

	public double far() {
		return far;
	}

	public double engageRadius() {
		return engageRadius;
	}
}
