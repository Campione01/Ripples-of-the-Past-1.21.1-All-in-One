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
import net.minecraft.world.level.ChunkPos;
import rotp.core.core.JojoMod;
import rotp.core.util.mod.LogOnce;

/**
 * Owner-keyed rules for add-ons that share a time acceleration or leave a target out of a slowdown or rewind.
 * The add-on applying the time effect asks before it changes the target. Rules answer independently, and any yes
 * counts. A rule that throws a runtime exception counts as no. Acceleration and slowdown rules can be asked on both
 * sides. Rewind points use the affected level's game time, not day time.
 *
 * <p>Whoever rewinds says who that is with a {@link Rewinder}. A rule that does not answer every power alike is
 * registered in the form that gets it.</p>
 */
public final class TimeImmunities {
	public enum Question {
		SHARES_ACCELERATION,
		EXEMPT_FROM_SLOW,
		EXEMPT_FROM_REWIND
	}

	/**
	 * Who rewinds.
	 *
	 * @param source the ability, as its {@link rotp.core.api.time.event.RewindAppliedEvent} names it
	 * @param user   whose ability it is; null for nobody's
	 */
	public record Rewinder(ResourceLocation source, @Nullable UUID user) {
		/** Of a caller that does not say who it is: the power of somebody else for every rule. */
		public static final Rewinder UNNAMED = new Rewinder(JojoMod.resLoc("unnamed"), null);

		public Rewinder {
			Objects.requireNonNull(source, "source");
		}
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

	/** {@link Rule} with who rewinds; {@link Rewinder#UNNAMED} for the questions that are not about a rewind. */
	@FunctionalInterface
	public interface RuleByRewinder {
		boolean answers(Entity entity, Question question, long rewindPoint, Rewinder rewinder);
	}

	/** {@link RewindEntityRule} with who rewinds. */
	@FunctionalInterface
	public interface RewindEntityRuleByRewinder {
		boolean exempts(ServerLevel level, UUID entityId, long rewindPoint, Rewinder rewinder);
	}

	/** {@link RewindBlockRule} with who rewinds. */
	@FunctionalInterface
	public interface RewindBlockRuleByRewinder {
		boolean exempts(ServerLevel level, BlockPos pos, long rewindPoint, Rewinder rewinder);

		/**
		 * Whether {@link #exempts} says no for every block of this chunk, whatever its height, for the rest of the running
		 * step. Whoever looks at a whole place asks this first and then leaves the rule out for the chunk, so an answer that
		 * is quick to give is worth it. A rule that is not sure says false and is asked for each block. Server thread.
		 */
		default boolean exemptsNoneIn(ServerLevel level, ChunkPos chunk, long rewindPoint, Rewinder rewinder) {
			return false;
		}
	}

	private record Entry<T>(ResourceLocation owner, T rule) {}

	private static volatile List<Entry<RuleByRewinder>> entityRules = List.of();
	private static volatile List<Entry<RewindEntityRuleByRewinder>> rewindEntityRules = List.of();
	private static volatile List<Entry<RewindBlockRuleByRewinder>> rewindBlockRules = List.of();

	private TimeImmunities() {}

	/** An owner has one rule of each kind, in either form. */
	public static void register(ResourceLocation owner, Rule rule) {
		Objects.requireNonNull(rule, "rule");
		register(owner, (entity, question, rewindPoint, rewinder) -> rule.answers(entity, question, rewindPoint));
	}

	public static synchronized void register(ResourceLocation owner, RuleByRewinder rule) {
		entityRules = append(entityRules, owner, rule);
	}

	public static void registerRewindEntities(ResourceLocation owner, RewindEntityRule rule) {
		Objects.requireNonNull(rule, "rule");
		registerRewindEntities(owner, (level, entityId, rewindPoint, rewinder) -> rule.exempts(level, entityId, rewindPoint));
	}

	public static synchronized void registerRewindEntities(ResourceLocation owner, RewindEntityRuleByRewinder rule) {
		rewindEntityRules = append(rewindEntityRules, owner, rule);
	}

	public static void registerRewindBlocks(ResourceLocation owner, RewindBlockRule rule) {
		Objects.requireNonNull(rule, "rule");
		registerRewindBlocks(owner, (level, pos, rewindPoint, rewinder) -> rule.exempts(level, pos, rewindPoint));
	}

	public static synchronized void registerRewindBlocks(ResourceLocation owner, RewindBlockRuleByRewinder rule) {
		rewindBlockRules = append(rewindBlockRules, owner, rule);
	}

	/** Whether this entity shares the accelerator's rates and buffs. */
	public static boolean sharesAcceleration(Entity entity) {
		return answers(entity, Question.SHARES_ACCELERATION, 0L, Rewinder.UNNAMED);
	}

	/** Whether to leave this entity out of a slowdown. */
	public static boolean exemptFromSlow(Entity entity) {
		return answers(entity, Question.EXEMPT_FROM_SLOW, 0L, Rewinder.UNNAMED);
	}

	/** {@link #exemptFromRewind(Entity, long, Rewinder)} for a rewind that does not say who it is. */
	public static boolean exemptFromRewind(Entity entity, long rewindPoint) {
		return exemptFromRewind(entity, rewindPoint, Rewinder.UNNAMED);
	}

	/** {@link #exemptFromRewind(ServerLevel, UUID, long, Rewinder)} for a rewind that does not say who it is. */
	public static boolean exemptFromRewind(ServerLevel level, UUID entityId, long rewindPoint) {
		return exemptFromRewind(level, entityId, rewindPoint, Rewinder.UNNAMED);
	}

	/** {@link #exemptFromRewind(ServerLevel, BlockPos, long, Rewinder)} for a rewind that does not say who it is. */
	public static boolean exemptFromRewind(ServerLevel level, BlockPos pos, long rewindPoint) {
		return exemptFromRewind(level, pos, rewindPoint, Rewinder.UNNAMED);
	}

	/** Whether this rewind should leave the live entity's state alone. */
	public static boolean exemptFromRewind(Entity entity, long rewindPoint, Rewinder rewinder) {
		return entity != null && entity.level() instanceof ServerLevel level
				&& (answers(entity, Question.EXEMPT_FROM_REWIND, rewindPoint, rewinder)
						|| exemptEntityId(level, entity.getUUID(), rewindPoint, rewinder));
	}

	/** Whether this rewind should leave a recorded entity untouched, including when that entity is absent. */
	public static boolean exemptFromRewind(ServerLevel level, UUID entityId, long rewindPoint, Rewinder rewinder) {
		if (level == null || entityId == null) {
			return false;
		}
		Entity present = entityRules.isEmpty() ? null : level.getEntity(entityId);
		return answers(present, Question.EXEMPT_FROM_REWIND, rewindPoint, rewinder)
				|| exemptEntityId(level, entityId, rewindPoint, rewinder);
	}

	/** Whether this rewind should leave the block at the position untouched. */
	public static boolean exemptFromRewind(ServerLevel level, BlockPos pos, long rewindPoint, Rewinder rewinder) {
		return level != null && pos != null
				&& anyYes(rewindBlockRules, rule -> rule.exempts(level, pos, rewindPoint, rewinder));
	}

	/**
	 * {@link #exemptFromRewind(ServerLevel, BlockPos, long, Rewinder)} for somebody who goes through many blocks of a chunk
	 * within one step; it gives the same answers. Not to be kept for later. Server thread.
	 *
	 * @return tells for a block of this chunk whether to leave it untouched; null if no block of the chunk is
	 */
	@Nullable
	public static Predicate<BlockPos> blocksExemptFromRewind(ServerLevel level, ChunkPos chunk, long rewindPoint,
			Rewinder rewinder) {
		List<Entry<RewindBlockRuleByRewinder>> asked = new ArrayList<>();
		for (Entry<RewindBlockRuleByRewinder> entry : rewindBlockRules) {
			// a failure is no answer for the chunk, and the rule is asked for each block
			if (!anyYes(List.of(entry), rule -> rule.exemptsNoneIn(level, chunk, rewindPoint, rewinder))) {
				asked.add(entry);
			}
		}
		return asked.isEmpty() ? null : pos -> anyYes(asked, rule -> rule.exempts(level, pos, rewindPoint, rewinder));
	}

	private static boolean answers(@Nullable Entity entity, Question question, long rewindPoint, Rewinder rewinder) {
		return entity != null && anyYes(entityRules, rule -> rule.answers(entity, question, rewindPoint, rewinder));
	}

	private static boolean exemptEntityId(ServerLevel level, UUID entityId, long rewindPoint, Rewinder rewinder) {
		return anyYes(rewindEntityRules, rule -> rule.exempts(level, entityId, rewindPoint, rewinder));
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
				LogOnce.error(JojoMod.getLogger(), entry,
						"Time immunity rule {} failed; this is logged once", entry.owner(), failure);
			}
		}
		return false;
	}
}
