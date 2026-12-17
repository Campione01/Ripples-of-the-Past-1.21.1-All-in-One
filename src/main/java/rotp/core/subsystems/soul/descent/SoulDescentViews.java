package rotp.core.subsystems.soul.descent;

import java.util.HashMap;
import java.util.Map;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.subsystems.soul.SoulDescentLook;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;

/**
 * A client's view of the descents the server told it of (SoulDescentPayload), by entity id, timed on the client's own
 * ticks from where the server said the descent was; what it heard counts from the client's next tick. A view stays after
 * the landing until its clouds and light are gone ({@link SoulDescentLook#AFTER_TICKS}). Client thread only; free of
 * client classes so that common code may ask it.
 */
@ApiStatus.Internal
public final class SoulDescentViews {
	/** One descent as this client sees it; {@code start} is the client tick its descent began at. */
	public record View(ResourceLocation source, int ticks, long start) {
		public float tick(long now, float partialTick) {
			return now - start + partialTick;
		}
	}

	private static final Map<Integer, View> VIEWS = new HashMap<>();
	private static long clock;

	private SoulDescentViews() {}

	/** What the server said of a body's descent: {@code elapsed} ticks into it, landed at {@code ticks}. */
	public static void receive(int entityId, ResourceLocation source, int ticks, int elapsed) {
		long start = clock + 1 - elapsed;
		View known = VIEWS.get(entityId);
		if (elapsed >= ticks && known != null && known.ticks() == ticks) {
			// a landing this client reached on its own clock already keeps its look where it is
			start = Math.min(known.start(), start);
		}
		VIEWS.put(entityId, new View(source, ticks, start));
	}

	public static boolean isDescending(Entity entity) {
		return isDescending(entity.getId());
	}

	public static boolean isDescending(int entityId) {
		View view = VIEWS.get(entityId);
		return view != null && !SoulDescentLook.landed(clock - view.start(), view.ticks());
	}

	@Nullable
	public static View view(int entityId) {
		return VIEWS.get(entityId);
	}

	public static Map<Integer, View> views() {
		return VIEWS;
	}

	public static long clock() {
		return clock;
	}

	/** A client tick of the running game: views whose look is over are dropped. */
	public static void tick() {
		clock++;
		VIEWS.values().removeIf(view -> SoulDescentLook.over(clock - view.start(), view.ticks()));
	}

	public static void forget(int entityId) {
		VIEWS.remove(entityId);
	}

	public static void clear() {
		VIEWS.clear();
	}
}
