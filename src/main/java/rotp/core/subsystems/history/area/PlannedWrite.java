package rotp.core.subsystems.history.area;

import java.util.Objects;
import java.util.OptionalLong;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.api.history.AreaCounts;
import rotp.core.api.history.AreaLabel;
import rotp.core.api.history.AreaPlan;
import rotp.core.api.history.AreaRefusal;
import rotp.core.api.history.AreaShape;
import rotp.core.api.history.AreaWritten;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/** A plan as an add-on holds it. It is made anew when it is written; of the first look only the answer is kept. */
final class PlannedWrite implements AreaPlan {
	/** @param change null exactly if the plan is refused */
	record Planned(AreaRefusal refusal, @Nullable AreaChange change) {
		static Planned refused(AreaRefusal refusal) {
			return new Planned(refusal, null);
		}

		static Planned of(AreaChange change) {
			return change.isEmpty() ? refused(AreaRefusal.NOTHING_TO_CHANGE) : new Planned(AreaRefusal.NONE, change);
		}
	}

	@FunctionalInterface
	interface Planner {
		/**
		 * @param without  what an earlier try of the same write was refused
		 * @param forWrite whether the plan is written right afterwards; otherwise only its counts are needed
		 */
		Planned plan(NotTaken without, boolean forWrite);

		/** What would change now, for somebody who only wants to know. */
		default Planned look() {
			return plan(new NotTaken(), false);
		}
	}

	/** A plan that never came to be. */
	record Refused(AreaRefusal refusal) implements AreaPlan {
		@Override
		public AreaCounts counts() {
			return AreaCounts.NONE;
		}

		@Override
		public AreaRefusal visitBlocks(BlockVisitor visitor) {
			return refusal;
		}

		@Override
		public AreaWritten write(AreaLabel label) {
			return AreaWritten.refused(refusal);
		}
	}

	final ResourceKey<Level> dimension;
	final AreaShape shape;
	/** The write this undoes; null for any other plan. */
	@Nullable final UUID undoes;
	/** When the place was noted, in game time; empty for any plan that writes no note. */
	final OptionalLong notedAt;
	final Planner planner;
	private final AreaRuntime areas;
	private final int ticksAgo;
	private final AreaRefusal refusal;
	private final AreaCounts counts;
	private boolean written;

	/** @param ticksAgo as {@link #ticksAgo()} answers */
	PlannedWrite(AreaRuntime areas, ResourceKey<Level> dimension, AreaShape shape, @Nullable UUID undoes,
			OptionalLong notedAt, int ticksAgo, Planner planner) {
		this.areas = areas;
		this.dimension = dimension;
		this.shape = shape;
		this.undoes = undoes;
		this.notedAt = notedAt;
		this.ticksAgo = ticksAgo;
		this.planner = planner;
		Planned first = planner.look();
		this.refusal = first.refusal();
		this.counts = first.change() != null ? first.change().counts() : AreaCounts.NONE;
	}

	@Override
	public AreaRefusal refusal() {
		return refusal;
	}

	@Override
	public AreaCounts counts() {
		return counts;
	}

	@Override
	public int ticksAgo() {
		return ticksAgo;
	}

	@Override
	public AreaRefusal visitBlocks(BlockVisitor visitor) {
		Objects.requireNonNull(visitor, "visitor");
		if (refusal != AreaRefusal.NONE) {
			return refusal;
		}
		Planned now = planner.look();
		if (now.change() != null) {
			for (ChunkDelta chunk : now.change().delta().cells()) {
				for (int index = 0; index < chunk.size(); index++) {
					visitor.visit(chunk.pos(index), chunk.before(index), chunk.after(index));
				}
			}
		}
		return now.refusal();
	}

	@Override
	public AreaWritten write(AreaLabel label) {
		Objects.requireNonNull(label, "label");
		if (refusal != AreaRefusal.NONE) {
			return AreaWritten.refused(refusal);
		}
		if (written) {
			return AreaWritten.refused(AreaRefusal.ALREADY_WRITTEN);
		}
		AreaWritten result = areas.write(this, label);
		written = result.written();
		return result;
	}
}
