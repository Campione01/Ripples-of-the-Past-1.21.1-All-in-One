package rotp.core.api.control;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * Another mind moves a player's body: Hierophant Green inside it, a cursed sword in its hand. One mind at a time. The
 * power that steers takes a {@link Lease} and says on every server tick what the mind wants ({@link Lease#steer}).
 *
 * <p>The server never moves the body itself: after each tick it puts a player back to the last place their own client
 * reported, so a push from the server would only jerk. The wish goes to that client, which turns and walks by it and
 * goes on reporting where the body is. Blows and item use do not depend on the client: the power makes them on the
 * server.</p>
 *
 * <p>The player keeps their own eyes. Steering against the wish counts as struggling and frees the body in the end
 * ({@link Claim#struggleTicks}); time always does ({@link Claim#maxTicks}).</p>
 *
 * <p>Server thread only, except {@link #view}.</p>
 */
public final class PlayerSteering {
	/** How long a wish counts. Without a newer one the body is its player's again, so a lost connection frees it. */
	public static final int WISH_TICKS = 5;

	private static final Map<ResourceLocation, Predicate<ServerPlayer>> HOLDERS = new LinkedHashMap<>();

	private PlayerSteering() {}

	/**
	 * Takes a player's body, or says why not and changes nothing. Asks everything itself: whether the body can be
	 * reached, whether the mind's player may fight it, whether it withstands control, whether something else has it.
	 */
	public static Grant take(ServerPlayer body, Claim claim) {
		Objects.requireNonNull(body, "body");
		Objects.requireNonNull(claim, "claim");
		return Grant.refused(Refusal.NOT_YET);
	}

	/** The hold on this player's body, null while nobody steers it. */
	@Nullable
	public static Lease of(ServerPlayer body) {
		Objects.requireNonNull(body, "body");
		return null;
	}

	/**
	 * What is known of the hold on this player's body, for what its player gets to see; null while nobody steers it.
	 * On the server of any player, on a client only of its own.
	 */
	@Nullable
	public static View view(Player body) {
		Objects.requireNonNull(body, "body");
		return null;
	}

	/**
	 * A power that holds a player's body in a way of its own (walks it along a track, say) tells it here, so that no mind
	 * takes the body meanwhile and a running hold ends. Once per owner, at mod setup.
	 *
	 * @param holds asked on the server, often: cheap, without side effects
	 */
	public static synchronized void registerHolder(ResourceLocation owner, Predicate<ServerPlayer> holds) {
		Objects.requireNonNull(owner, "owner");
		Objects.requireNonNull(holds, "holds");
		if (HOLDERS.putIfAbsent(owner, holds) != null) {
			throw new IllegalStateException("Duplicate holder of players: " + owner);
		}
	}

	/**
	 * What a power asks for.
	 *
	 * @param source        the power that steers; the body's client chooses by it what to show ({@link View#source})
	 * @param mind          the being that steers, asked for PvP, team and friendship; null for a thing with a will of its own
	 * @param maxTicks      after so many ticks the body is free, whatever the mind still wants; at least 1
	 * @param struggleTicks so many ticks of steering against the wish, in all, free the body; 0 if it cannot be fought off
	 * @param takesHands    whether the player's own blows, item use, hotbar, drops and menus are refused meanwhile
	 */
	public record Claim(ResourceLocation source, @Nullable LivingEntity mind, int maxTicks, int struggleTicks,
			boolean takesHands) {
		public Claim {
			Objects.requireNonNull(source, "source");
			if (maxTicks < 1) {
				throw new IllegalArgumentException("maxTicks " + maxTicks);
			}
			if (struggleTicks < 0) {
				throw new IllegalArgumentException("struggleTicks " + struggleTicks);
			}
		}
	}

	/**
	 * What the mind wants of the body until its next wish. Directions are seen from {@code yawDegrees}, not from where
	 * the body looks at the moment, so a body that is still turning already walks the right way.
	 *
	 * @param yawDegrees            where it shall look, as an entity's yRot
	 * @param pitchDegrees          as an entity's xRot: -90 straight up to 90 straight down
	 * @param maxTurnDegreesPerTick how fast the view turns there at a share of 1; 0 leaves the view alone
	 * @param forward               1 forward to -1 back
	 * @param left                  1 left to -1 right
	 * @param share                 how much the wish weighs against the player's own keys and mouse: 0 nothing to 1 alone
	 */
	public record Wish(float yawDegrees, float pitchDegrees, float maxTurnDegreesPerTick, float forward, float left,
			boolean jump, boolean sneak, boolean sprint, float share) {
		public Wish {
			within("yawDegrees", yawDegrees, -Float.MAX_VALUE, Float.MAX_VALUE);
			within("pitchDegrees", pitchDegrees, -90, 90);
			within("maxTurnDegreesPerTick", maxTurnDegreesPerTick, 0, 180);
			within("forward", forward, -1, 1);
			within("left", left, -1, 1);
			within("share", share, 0, 1);
		}

		private static void within(String name, float value, float min, float max) {
			if (!(value >= min && value <= max)) {
				throw new IllegalArgumentException(name + " " + value);
			}
		}
	}

	/** The answer to {@link #take}: a lease, or the reason why there is none. Never both, never neither. */
	public record Grant(@Nullable Lease lease, @Nullable Refusal refusal) {
		public Grant {
			if ((lease == null) == (refusal == null)) {
				throw new IllegalArgumentException("A grant is a lease or a refusal");
			}
		}

		public static Grant granted(Lease lease) {
			return new Grant(Objects.requireNonNull(lease, "lease"), null);
		}

		public static Grant refused(Refusal refusal) {
			return new Grant(null, Objects.requireNonNull(refusal, "refusal"));
		}
	}

	/** Why a body cannot be taken now. The power says it to its user in words of its own. */
	public enum Refusal {
		/** Dead, gone, without a client, or in a game mode in which nothing touches them. */
		OUT_OF_REACH,
		/** The mind would take itself. */
		ITSELF,
		/** The mind's player may not fight this one: PvP is off, they are team mates or friends. */
		PROTECTED,
		/** It withstands powers that take control ({@link rotp.core.api.power.PowerEffectImmunity}). */
		IMMUNE,
		/** Another mind has it. */
		STEERED,
		/** Another power holds it: a vessel, a possession, a holder of {@link #registerHolder}. */
		HELD,
		/** Its player steers a Stand or another body by hand at the moment, and their client can only do one. */
		AWAY,
		/** The core cannot steer players yet; goes when it can. */
		NOT_YET
	}

	/** Why a hold is over. */
	public enum EndReason {
		/** The power let go ({@link Lease#end}). */
		LET_GO,
		/** {@link Claim#maxTicks} have passed. */
		TIME,
		/** The player fought it off ({@link Claim#struggleTicks}). */
		STRUGGLE,
		/** The body died, left the server or went to another dimension. */
		GONE,
		/** What {@link #take} asks is no longer so: PvP was switched off, it withstands control, another power took it. */
		NOT_ALLOWED
	}

	/**
	 * The hold on one body. The power asks {@link #isOver} in its own tick; an ended lease stays ended and every call to it
	 * does nothing more.
	 */
	public interface Lease {
		ServerPlayer body();

		Claim claim();

		/**
		 * What the mind wants from now on, in place of the wish before; it counts for {@link #WISH_TICKS}. A step over a
		 * deadly drop, into lava or into fire is left out.
		 *
		 * @return false when the lease is over and nothing was passed on
		 */
		boolean steer(Wish wish);

		/** 0 to 1: how far the player has fought it off, for good; at 1 the body is free. */
		float struggle();

		/** Ticks until the body is free at the latest. */
		int ticksLeft();

		boolean isOver();

		/** Null while the lease runs. */
		@Nullable
		EndReason endReason();

		/** Lets go of the body now ({@link EndReason#LET_GO}). */
		void end();
	}

	/**
	 * A running hold as the body's player gets to see it.
	 *
	 * @param source    the power that steers ({@link Claim#source})
	 * @param share     the weight of the wish in force, 0 while there is none
	 * @param struggle  as {@link Lease#struggle}
	 * @param ticksLeft as {@link Lease#ticksLeft}
	 */
	public record View(ResourceLocation source, float share, float struggle, int ticksLeft) {}
}
