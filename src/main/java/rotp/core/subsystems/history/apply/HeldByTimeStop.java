package rotp.core.subsystems.history.apply;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.subsystems.timestop.TimeStopState;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;

/**
 * The time stops of a level that a rewind to a point leaves running (rule G1 ends the others). What such a stop
 * holds frozen stays as it is, and so does the entity that keeps it up. The rule is the core's own
 * {@link TimeStopState#endsOnRewind}, the one applied when the rewind's event is posted.
 */
public final class HeldByTimeStop {
	private static final HeldByTimeStop NONE = new HeldByTimeStop(null, List.of());

	@Nullable private final TimeStopState state;
	private final List<TimeStopState.Instance> continuing;

	private HeldByTimeStop(@Nullable TimeStopState state, List<TimeStopState.Instance> continuing) {
		this.state = state;
		this.continuing = continuing;
	}

	public static HeldByTimeStop of(ServerLevel level, long point, AABB region) {
		return of(level, point, region, stopper -> false);
	}

	/** @param spared the users of time whom the rewind does not reach: their stops go on, whenever they began */
	public static HeldByTimeStop of(ServerLevel level, long point, AABB region, Predicate<Entity> spared) {
		if (!level.hasData(ModDataAttachmentTypes.TIME_STOP.get())) {
			return NONE;
		}
		TimeStopState state = level.getData(ModDataAttachmentTypes.TIME_STOP.get());
		List<TimeStopState.Instance> continuing = new ArrayList<>();
		for (TimeStopState.Instance instance : state.getInstances()) {
			if (instance.isActive() && !state.endsOnRewind(instance, point, region, spared)) {
				continuing.add(instance);
			}
		}
		return continuing.isEmpty() ? NONE : new HeldByTimeStop(state, continuing);
	}

	public boolean none() {
		return continuing.isEmpty();
	}

	/** Frozen by a stop that goes on. */
	public boolean holds(Entity entity) {
		if (state == null) {
			return false;
		}
		ChunkPos chunk = new ChunkPos(entity.blockPosition());
		for (TimeStopState.Instance instance : continuing) {
			if (instance.covers(chunk)) {
				return state.shouldFreeze(entity);
			}
		}
		return false;
	}

	/** Keeps up a stop that goes on: the stop knows it by its network id, which a new entity object would not have. */
	public boolean keptUpBy(Entity entity) {
		for (TimeStopState.Instance instance : continuing) {
			if (instance.userId() == entity.getId()) {
				return true;
			}
		}
		return false;
	}
}
