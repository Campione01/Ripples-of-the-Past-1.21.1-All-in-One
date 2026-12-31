package rotp.core.api.timestop;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ChunkPos;

import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.subsystems.timestop.TimeStopState;

/**
 * What rests in stopped time beyond the ticks it takes away (owner, 2026-12-31). Server side: every question is false on
 * the client, and costs one look at the level's data while nobody stops time in it.
 */
public final class StoppedTime {
	private StoppedTime() {}

	/**
	 * Whether the body moves while time stands still around it. Fire, lava and powder snow rest for it then; its lungs, the
	 * sunlight that stands there and all that is in the body already go on.
	 */
	public static boolean movesIn(Entity body) {
		TimeStopState state = running(body);
		return state != null && state.isTimeStopped(body) && !state.shouldFreeze(body);
	}

	/**
	 * Whether time stands still where the entity is, whoever it may be. What spreads by the air rests then: a Stand's
	 * field asks this of its user before it spreads and of each one it would reach.
	 */
	public static boolean isStillAround(Entity entity) {
		TimeStopState state = running(entity);
		return state != null && state.isTimeStopped(entity);
	}

	/** The same of a place, for blocks that act out of a tick of the whole level. */
	public static boolean isStillAt(ServerLevel level, ChunkPos chunk) {
		TimeStopState state = running(level);
		return state != null && state.isTimeStopped(chunk);
	}

	/**
	 * Whether a stop holds this user. What their power does by itself as something happens to them or to a trap of theirs
	 * (an answer to a blow, harm passed on, a trap sprung) rests until time resumes; false for no user.
	 */
	public static boolean holds(@Nullable LivingEntity user) {
		TimeStopState state = user != null ? running(user) : null;
		return state != null && state.shouldFreeze(user);
	}

	@Nullable
	private static TimeStopState running(Entity entity) {
		return entity.level() instanceof ServerLevel level ? running(level) : null;
	}

	@Nullable
	private static TimeStopState running(ServerLevel level) {
		var key = ModDataAttachmentTypes.TIME_STOP.get();
		if (!level.hasData(key)) {
			return null;
		}
		TimeStopState state = level.getData(key);
		return state.getInstances().isEmpty() ? null : state;
	}
}
