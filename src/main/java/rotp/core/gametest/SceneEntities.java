package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;

/**
 * What one scene of a GameTest put into the level. The cells of the "empty" template stand 6 blocks apart and are not cleared, so
 * what a scene leaves behind lies in the searches of its neighbours. The tests take turns within a tick, and each new entity has a
 * higher id than the one before: all that came since the turn began is this scene's.
 */
final class SceneEntities {
	private final ServerLevel level;
	private int lastBefore;
	private int tick;

	SceneEntities(ServerLevel level) {
		this.level = level;
		beginTurn();
	}

	private void beginTurn() {
		lastBefore = EntityType.MARKER.create(level).getId();
		tick = level.getServer().getTickCount();
	}

	/** For a scene that goes on in a later tick, before it makes anything there: other tests had their turns in between. */
	void resume() {
		if (tick != level.getServer().getTickCount()) {
			beginTurn();
		}
	}

	<T extends Entity> List<T> made(Class<T> type) {
		if (tick != level.getServer().getTickCount()) {
			throw new IllegalStateException("Fixture: the scene went on in a later tick without resume(), so it cannot tell its entities from other tests'");
		}
		List<T> made = new ArrayList<>();
		for (Entity entity : level.getAllEntities()) {
			if (entity.getId() > lastBefore && type.isInstance(entity)) {
				made.add(type.cast(entity));
			}
		}
		return made;
	}

	/** Twice: a Stand taken away drops what it holds. */
	void discard() {
		made(Entity.class).forEach(Entity::discard);
		made(Entity.class).forEach(Entity::discard);
	}
}
