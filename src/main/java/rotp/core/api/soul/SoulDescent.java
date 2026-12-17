package rotp.core.api.soul;

import java.util.Objects;

import rotp.core.subsystems.soul.descent.SoulDescents;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * A living entity, player or mob, coming back as its soul: the golden ascension played backward. From {@link #begin}
 * until it lands, its body is held where it stands, off whatever it rode (invulnerable to all but what bypasses
 * invulnerability, never taken as a target, without AI, motion or gravity; a player can neither attack, use items nor
 * interact) and the clients that track it draw, instead of the body, its soul coming down through opening gold clouds
 * and warm light onto it, then the body taking its place under a warm flash.
 *
 * <p>The state is held by the logical server only and never saved: it ends on landing, on {@link #end}, and whenever the
 * body dies or leaves its level (chunk unload, logout, change of dimension) or the server stops, so a body never stays
 * held. Nothing of the body's own saved state is changed. Clients pick the look of a source's descents through
 * rotp.core.api.client.soul.SoulDescentStyles. Server thread only, except {@link #isDescending}.</p>
 */
public final class SoulDescent {
	/** A descent's length by default: about two and a half seconds, landing included. */
	public static final int DEFAULT_TICKS = 50;
	public static final int MIN_TICKS = 10;
	public static final int MAX_TICKS = 200;

	private SoulDescent() {}

	/** {@link #begin(LivingEntity, ResourceLocation, int)} over {@link #DEFAULT_TICKS}. */
	public static boolean begin(LivingEntity body, ResourceLocation source) {
		return begin(body, source, DEFAULT_TICKS);
	}

	/**
	 * Starts the descent of {@code body}'s soul, landing after {@code ticks} (kept within {@link #MIN_TICKS} and
	 * {@link #MAX_TICKS}).
	 *
	 * @param source who brings the body back (an add-on's id); its clients' registered style picks the look
	 * @return whether it began: false on a client, for a dead or removed body, or one already descending
	 */
	public static boolean begin(LivingEntity body, ResourceLocation source, int ticks) {
		Objects.requireNonNull(body, "body");
		Objects.requireNonNull(source, "source");
		return SoulDescents.begin(body, source, ticks);
	}

	/** Whether the entity's soul is coming down: on the server its state, on a client what the server told it. */
	public static boolean isDescending(Entity entity) {
		return entity != null && SoulDescents.isDescending(entity);
	}

	/** Ticks left before the body lands, 0 when it is not descending. Server only. */
	public static int ticksLeft(Entity entity) {
		return entity != null ? SoulDescents.ticksLeft(entity) : 0;
	}

	/**
	 * Lands the body at once: it is released, and its clients show it under the landing's flash.
	 *
	 * @return whether it was descending
	 */
	public static boolean end(LivingEntity body) {
		return body != null && SoulDescents.land(body);
	}
}
