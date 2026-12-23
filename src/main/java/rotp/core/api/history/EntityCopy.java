package rotp.core.api.history;

import java.util.Objects;
import java.util.function.ObjIntConsumer;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.subsystems.history.copy.EntityCopies;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;

/**
 * An entity as it was when {@link WorldCopies#takeEntity} took it. {@link #data()} is all of it that can be stored. It does
 * not change. Kept in memory it may hold on to its level: let go of it when the level closes.
 */
public final class EntityCopy {
	private final CompoundTag data;
	@Nullable private final Entity object;

	private EntityCopy(CompoundTag data, @Nullable Entity object) {
		this.data = Objects.requireNonNull(data, "data");
		this.object = EntityCopies.needsObject(data) ? object : null;
	}

	/**
	 * @param data   what {@link #data()} gave, stored or changed since
	 * @param object the entity it was taken of if it is still at hand, else null: see {@link CopyWay#OBJECT}
	 */
	public static EntityCopy of(CompoundTag data, @Nullable Entity object) {
		return new EntityCopy(data, object);
	}

	/**
	 * What the game would save of the entity, with its type id and without its passengers, and beside it what was seen from
	 * outside if that is not enough. Read only: copy it before a change.
	 */
	public CompoundTag data() {
		return data;
	}

	/** The same entity with other data. */
	public EntityCopy withData(CompoundTag changed) {
		return new EntityCopy(changed, object);
	}

	public CopyWay way() {
		return !EntityCopies.inParts(data) ? CopyWay.WHOLE : object != null ? CopyWay.OBJECT : CopyWay.PARTS;
	}

	/**
	 * Names everything it holds without reading it, as {@link BlockCopy#forEachStack} does. A trader's offer and the bow an
	 * arrow came from are not held.
	 */
	public void forEachStack(ObjIntConsumer<CompoundTag> visit) {
		EntityCopies.forEachStack(data, visit);
	}

	@ApiStatus.Internal
	@Nullable
	public Entity object() {
		return object;
	}
}
