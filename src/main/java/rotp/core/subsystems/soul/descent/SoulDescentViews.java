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
 * ticks from where the server said the descent was; what it heard counts from the client's next tick. The body is held,
 * and its look kept short of the landing, until the server lands it, however far the client's clock runs ahead of a
 * server that lags; should that word never come, the client lands it itself {@link #HOLD_GRACE_TICKS} after its length.
 * A view stays after the landing until its clouds and light are gone ({@link SoulDescentLook#AFTER_TICKS}). Client
 * thread only; free of client classes so that common code may ask it.
 */
@ApiStatus.Internal
public final class SoulDescentViews {
	/** How long past its length a descent the server has not landed is held at most. */
	public static final int HOLD_GRACE_TICKS = 600;

	/**
	 * One descent as this client sees it; {@code start} is the client tick its descent began at, {@code landed} whether
	 * it has landed (the server said so).
	 */
	public record View(ResourceLocation source, int ticks, long start, boolean landed) {
		/** Ticks into the descent: held a tick short of the landing until it has landed. */
		public float tick(long now, float partialTick) {
			float tick = now - start + partialTick;
			return landed ? tick : Math.min(tick, ticks - 1);
		}
	}

	private static final Map<Integer, View> VIEWS = new HashMap<>();
	private static long clock;

	private SoulDescentViews() {}

	/** What the server said of a body's descent: {@code elapsed} ticks into it, landed at {@code ticks}. */
	public static void receive(int entityId, ResourceLocation source, int ticks, int elapsed) {
		boolean landing = elapsed >= ticks;
		View known = VIEWS.get(entityId);
		if (landing && known != null && known.landed() && known.ticks() == ticks) {
			// a landing heard twice plays once
			return;
		}
		VIEWS.put(entityId, new View(source, ticks, clock + 1 - elapsed, landing));
	}

	public static boolean isDescending(Entity entity) {
		return isDescending(entity.getId());
	}

	public static boolean isDescending(int entityId) {
		View view = VIEWS.get(entityId);
		return view != null && !view.landed();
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

	/**
	 * A client tick of the running game: a descent held {@link #HOLD_GRACE_TICKS} past its length lands now, and views
	 * whose look is over are dropped.
	 */
	public static void tick() {
		clock++;
		VIEWS.replaceAll((id, view) -> !view.landed() && clock - view.start() >= view.ticks() + HOLD_GRACE_TICKS
				? new View(view.source(), view.ticks(), clock - view.ticks(), true) : view);
		VIEWS.values().removeIf(view -> view.landed() && SoulDescentLook.over(clock - view.start(), view.ticks()));
	}

	public static void forget(int entityId) {
		VIEWS.remove(entityId);
	}

	public static void clear() {
		VIEWS.clear();
	}
}
