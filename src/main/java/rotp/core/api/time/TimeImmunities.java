package rotp.core.api.time;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import rotp.core.core.JojoMod;
import rotp.core.util.mod.LogOnce;

/**
 * Owner-keyed rules for add-ons that share a time acceleration or leave a target out of a slowdown or rewind.
 * The add-on applying the time effect asks before it changes the target. Rules answer independently, and any yes
 * counts. A rule that throws a runtime exception counts as no. Acceleration and slowdown rules can be asked on both
 * sides. Rewind points use the affected level's game time, not day time.
 */
public final class TimeImmunities {
	public enum Question {
		SHARES_ACCELERATION,
		EXEMPT_FROM_SLOW,
		EXEMPT_FROM_REWIND
	}

	@FunctionalInterface
	public interface Rule {
		/** The rewind point is meaningful only for {@link Question#EXEMPT_FROM_REWIND}. */
		boolean answers(Entity entity, Question question, long rewindPoint);
	}

	@FunctionalInterface
	public interface RewindEntityRule {
		/** Whether the entity should be left out of the rewind, even if it has disappeared. */
		boolean exempts(ServerLevel level, UUID entityId, long rewindPoint);
	}

	@FunctionalInterface
	public interface RewindBlockRule {
		/** Whether the block at the position should be left out of the rewind. */
		boolean exempts(ServerLevel level, BlockPos pos, long rewindPoint);
	}

	private record Entry<T>(ResourceLocation owner, T rule) {}

	private static volatile List<Entry<Rule>> entityRules = List.of();
	private static volatile List<Entry<RewindEntityRule>> rewindEntityRules = List.of();
	private static volatile List<Entry<RewindBlockRule>> rewindBlockRules = List.of();

	private TimeImmunities() {}

	public static synchronized void register(ResourceLocation owner, Rule rule) {
		entityRules = append(entityRules, owner, rule);
	}

	public static synchronized void registerRewindEntities(ResourceLocation owner, RewindEntityRule rule) {
		rewindEntityRules = append(rewindEntityRules, owner, rule);
	}

	public static synchronized void registerRewindBlocks(ResourceLocation owner, RewindBlockRule rule) {
		rewindBlockRules = append(rewindBlockRules, owner, rule);
	}

	/** Whether this entity shares the accelerator's rates and buffs. */
	public static boolean sharesAcceleration(Entity entity) {
		return answers(entity, Question.SHARES_ACCELERATION, 0L);
	}

	/** Whether to leave this entity out of a slowdown. */
	public static boolean exemptFromSlow(Entity entity) {
		return answers(entity, Question.EXEMPT_FROM_SLOW, 0L);
	}

	/** Whether a rewind should leave this live entity's state alone. */
	public static boolean exemptFromRewind(Entity entity, long rewindPoint) {
		return entity != null && entity.level() instanceof ServerLevel level
				&& (answers(entity, Question.EXEMPT_FROM_REWIND, rewindPoint)
						|| exemptEntityId(level, entity.getUUID(), rewindPoint));
	}

	/** Whether a rewind should leave a recorded entity untouched, including when that entity is absent. */
	public static boolean exemptFromRewind(ServerLevel level, UUID entityId, long rewindPoint) {
		if (level == null || entityId == null) {
			return false;
		}
		Entity present = entityRules.isEmpty() ? null : level.getEntity(entityId);
		return answers(present, Question.EXEMPT_FROM_REWIND, rewindPoint)
				|| exemptEntityId(level, entityId, rewindPoint);
	}

	/** Whether a rewind should leave the block at this position untouched. */
	public static boolean exemptFromRewind(ServerLevel level, BlockPos pos, long rewindPoint) {
		return level != null && pos != null
				&& anyYes(rewindBlockRules, rule -> rule.exempts(level, pos, rewindPoint));
	}

	private static boolean answers(@Nullable Entity entity, Question question, long rewindPoint) {
		return entity != null && anyYes(entityRules, rule -> rule.answers(entity, question, rewindPoint));
	}

	private static boolean exemptEntityId(ServerLevel level, UUID entityId, long rewindPoint) {
		return anyYes(rewindEntityRules, rule -> rule.exempts(level, entityId, rewindPoint));
	}

	private static <T> List<Entry<T>> append(List<Entry<T>> entries, ResourceLocation owner, T rule) {
		Objects.requireNonNull(owner, "owner");
		Objects.requireNonNull(rule, "rule");
		if (entries.stream().anyMatch(entry -> entry.owner().equals(owner))) {
			throw new IllegalStateException("Duplicate time immunity rule: " + owner);
		}
		var updated = new ArrayList<>(entries);
		updated.add(new Entry<>(owner, rule));
		return List.copyOf(updated);
	}

	private static <T> boolean anyYes(List<Entry<T>> entries, Predicate<T> question) {
		for (Entry<T> entry : entries) {
			try {
				if (question.test(entry.rule())) {
					return true;
				}
			}
			catch (RuntimeException failure) {
				// a rewind asks for every block and creature
				LogOnce.error(JojoMod.getLogger(), entry.rule().getClass(),
						"Time immunity rule {} failed; this is logged once", entry.owner(), failure);
			}
		}
		return false;
	}
}
