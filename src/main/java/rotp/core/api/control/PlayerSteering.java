package rotp.core.api.control;

import java.util.Objects;
import java.util.OptionalInt;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import rotp.core.subsystems.playersteering.HeldPlayer;
import rotp.core.subsystems.playersteering.HeldPlayerState;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Another mind moves a player's body: Hierophant Green inside it, a cursed sword in its hand. The power that steers takes
 * a {@link Lease} and says on every server tick what the mind wants ({@link Lease#steer}).
 *
 * <p>The server never moves the body itself: after each tick it puts a player back to the last place their own client
 * reported, so a push from the server would only jerk. The wish goes to that client, which turns and walks by it and
 * goes on reporting where the body is. Blows and item use do not depend on the client: the power makes them on the
 * server.</p>
 *
 * <p>There are two kinds of claim. A full one ({@link Claim#full}) walks the body by itself, runs out and can be fought
 * off. A bending one ({@link Claim#bending}) only turns what its player does anyway; it may last, pauses while the player
 * is busy elsewhere, and gives way to a full one. One claim at a time: of two of the same kind the first stays.</p>
 *
 * <p>Nothing is drawn or played here. What the player gets to see of it is up to the power that steers
 * ({@link #view}).</p>
 *
 * <p>Server thread only, except {@link #view}.</p>
 */
public final class PlayerSteering {
	/** How long a wish counts. Without a newer one the body is its player's again, so a lost connection frees it. */
	public static final int WISH_TICKS = 5;

	private PlayerSteering() {}

	/**
	 * Takes a player's body, or says why not and changes nothing.
	 *
	 * <p>Asks what holds for every power: whether the body can be reached, whether it withstands control, whether something
	 * else has it, and, if the mind is another player, whether they may fight it (PvP, team, friends). What one power wants
	 * besides, such as no Stand of the body's own being out or no active Resolve, that power asks itself, and ends its
	 * lease when it is no longer so.</p>
	 */
	public static Grant take(ServerPlayer body, Claim claim) {
		Objects.requireNonNull(body, "body");
		Objects.requireNonNull(claim, "claim");
		return HeldPlayer.take(body, claim);
	}

	/** What {@link #take} would answer now, without taking anything: the reason why not, null if it would. */
	@Nullable
	public static Refusal ask(ServerPlayer body, Claim claim) {
		Objects.requireNonNull(body, "body");
		Objects.requireNonNull(claim, "claim");
		return HeldPlayer.ask(body, claim);
	}

	/**
	 * What is known of the hold on this player's body, for reading only; null while nobody steers it. On the server of any
	 * player, on a client only of its own.
	 */
	@Nullable
	public static View view(Player body) {
		if (body instanceof ServerPlayer player) {
			return HeldPlayer.view(player);
		}
		HeldPlayerState told = body.isLocalPlayer() ? HeldPlayerState.of(body) : null;
		return told != null ? told.view() : null;
	}

	/**
	 * Ticks since a full claim on this player ended, whoever had it: 0 while one runs, {@link Integer#MAX_VALUE} if there
	 * was none since they came. For powers that leave a player some peace after one another.
	 */
	public static int ticksSinceHeld(ServerPlayer body) {
		return HeldPlayer.ticksSinceHeld(Objects.requireNonNull(body, "body"));
	}

	/**
	 * A power that holds a player's body in a way of its own (walks it along a track, say) tells it here, so that no mind
	 * takes the body meanwhile and a running hold ends. Once per owner, at mod setup.
	 *
	 * @param holds asked on the server, often: cheap, without side effects
	 */
	public static void registerHolder(ResourceLocation owner, Predicate<ServerPlayer> holds) {
		HeldPlayer.registerHolder(Objects.requireNonNull(owner, "owner"), Objects.requireNonNull(holds, "holds"));
	}

	/**
	 * What a power asks for; made by {@link #full} or {@link #bending}.
	 *
	 * @param source        the power that steers; the body's client chooses by it what to show ({@link View#source})
	 * @param mind          the being that steers, asked for PvP, team and friendship when it is a player; null for a thing
	 *                      with a will of its own
	 * @param maxShare      the most a wish of this hold may weigh, above 0 to 1; 1 is a full claim, less a bending one
	 * @param maxTicks      after so many ticks the body is free, whatever the mind still wants; 0 lasts as long as the power
	 *                      wants, for a bending claim only
	 * @param struggleTicks so many ticks of walking against the wish free the body, see {@link Lease#struggleShare}; 0 if it
	 *                      cannot be fought off
	 * @param takesHands    whether the player's own blows, item use, hotbar, drops and menus are refused while a wish is in
	 *                      force; for a full claim only. Those the power makes with the body on the server are not
	 * @param avoidsWater   whether steps into water too deep to stand in are left out as well (see {@link Lease#steer})
	 */
	public record Claim(ResourceLocation source, @Nullable LivingEntity mind, float maxShare, int maxTicks, int struggleTicks,
			boolean takesHands, boolean avoidsWater) {
		public Claim {
			Objects.requireNonNull(source, "source");
			within("maxShare", maxShare, Float.MIN_VALUE, 1);
			boolean full = maxShare == 1;
			within("maxTicks", maxTicks, full ? 1 : 0, Integer.MAX_VALUE);
			within("struggleTicks", struggleTicks, 0, full ? Integer.MAX_VALUE : 0);
			if (takesHands && !full) {
				throw new IllegalArgumentException("takesHands of a bending claim");
			}
		}

		/** The mind walks and turns the body alone, for {@code maxTicks} at the most. */
		public static Claim full(ResourceLocation source, @Nullable LivingEntity mind, int maxTicks, int struggleTicks,
				boolean takesHands, boolean avoidsWater) {
			return new Claim(source, mind, 1, maxTicks, struggleTicks, takesHands, avoidsWater);
		}

		/** The mind only pulls at what the player does anyway, by {@code maxShare} at the most, for as long as it wants. */
		public static Claim bending(ResourceLocation source, @Nullable LivingEntity mind, float maxShare, boolean avoidsWater) {
			if (maxShare == 1) {
				throw new IllegalArgumentException("maxShare 1 is a full claim");
			}
			return new Claim(source, mind, maxShare, 0, 0, false, avoidsWater);
		}

		public boolean isFull() {
			return maxShare == 1;
		}
	}

	/**
	 * Where the body shall look: in a direction, or at a being. The body's own client works out the angles to a being itself,
	 * because those of the server are a few ticks old there; it goes by the angles only while it does not know the being.
	 *
	 * @param yawDegrees   as an entity's yRot
	 * @param pitchDegrees as an entity's xRot: -90 straight up to 90 straight down
	 * @param beingId      the being's network id ({@link Entity#getId}); empty for a direction
	 * @param heightShare  where on the being, 0 its feet to 1 the top of its head
	 */
	public record Aim(float yawDegrees, float pitchDegrees, OptionalInt beingId, float heightShare) {
		public Aim {
			within("yawDegrees", yawDegrees, -Float.MAX_VALUE, Float.MAX_VALUE);
			within("pitchDegrees", pitchDegrees, -90, 90);
			Objects.requireNonNull(beingId, "beingId");
			within("heightShare", heightShare, 0, 1);
		}

		public static Aim direction(float yawDegrees, float pitchDegrees) {
			return new Aim(yawDegrees, pitchDegrees, OptionalInt.empty(), 0);
		}

		/** At this being, with the angles from the body's eyes as they are now. */
		public static Aim at(LivingEntity body, Entity being, float heightShare) {
			return at(body, being, heightShare, 1);
		}

		/** The same as a client sees it between two ticks. */
		public static Aim at(LivingEntity body, Entity being, float heightShare, float partialTick) {
			Vec3 way = being.getPosition(partialTick).add(0, being.getBbHeight() * heightShare, 0)
					.subtract(body.getEyePosition(partialTick));
			float yaw = (float) (Mth.atan2(way.z, way.x) * Mth.RAD_TO_DEG) - 90;
			float pitch = (float) -(Mth.atan2(way.y, way.horizontalDistance()) * Mth.RAD_TO_DEG);
			return new Aim(yaw, Mth.clamp(pitch, -90, 90), OptionalInt.of(being.getId()), heightShare);
		}
	}

	/**
	 * What the mind wants of the body until its next wish. Walking is seen from the aim, not from where the body looks at the
	 * moment, so a body that is still turning already walks the right way.
	 *
	 * @param maxTurnDegreesPerTick how fast the view turns to the aim at a look share of 1
	 * @param lookShare    how much of that turn happens, 0 to 1; the player's mouse keeps the rest
	 * @param forward      1 toward the aim to -1 away from it
	 * @param left         1 left to -1 right
	 * @param walkShare    how much this walk counts, 0 to 1; the player's walking keys keep the rest. Below 1 it counts only
	 *                     as far as they walk themselves, so nobody who stands still is moved
	 * @param stopAtBlocks how near to the aimed being, from box to box, walking toward it ends; 0 goes on until they touch
	 * @param jump         like sneak and sprint only at a walk share of 1
	 */
	public record Wish(Aim aim, float maxTurnDegreesPerTick, float lookShare, float forward, float left, float walkShare,
			float stopAtBlocks, boolean jump, boolean sneak, boolean sprint) {
		public Wish {
			Objects.requireNonNull(aim, "aim");
			within("maxTurnDegreesPerTick", maxTurnDegreesPerTick, 0, 180);
			within("lookShare", lookShare, 0, 1);
			within("forward", forward, -1, 1);
			within("left", left, -1, 1);
			within("walkShare", walkShare, 0, 1);
			within("stopAtBlocks", stopAtBlocks, 0, Float.MAX_VALUE);
		}
	}

	/**
	 * What the body's own player presses. It comes from their client, so a changed one can say anything.
	 *
	 * @param forward               1 forward to -1 back, seen from where the body looks
	 * @param left                  1 left to -1 right
	 * @param attack                also while {@link Claim#takesHands} keeps the key from doing anything
	 * @param ticksSinceAttackPress since the attack key last went down, 0 in that tick; {@link Integer#MAX_VALUE} if it did
	 *                              not since the body was taken
	 */
	public record OwnKeys(float forward, float left, boolean jump, boolean sneak, boolean attack, int ticksSinceAttackPress) {
		public static final OwnKeys NONE = new OwnKeys(0, 0, false, false, false, Integer.MAX_VALUE);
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
		/** Dead, gone, without a client, or in a game mode in which nothing touches them; or the mind itself is gone. */
		OUT_OF_REACH,
		/** The mind would take itself. */
		ITSELF,
		/** The mind's player may not fight this one: PvP is off, they are team mates or friends. */
		PROTECTED,
		/** It withstands powers that take control ({@link rotp.core.api.power.PowerEffectImmunity}). */
		IMMUNE,
		/** Another mind has it, and this claim does not push it aside. */
		STEERED,
		/** Another power holds it: a vessel, a possession, a holder of {@link #registerHolder}. */
		HELD,
		/** It sleeps or rides, or its player steers a Stand or another body by hand. A bending claim waits instead. */
		AWAY
	}

	/** Why a hold is over. */
	public enum EndReason {
		/** The power let go ({@link Lease#end}). */
		LET_GO,
		/** {@link Claim#maxTicks} have passed. */
		TIME,
		/** The player fought it off ({@link Claim#struggleTicks}). */
		STRUGGLE,
		/** A full claim took the place of this bending one. */
		DISPLACED,
		/** The body died, left the server or went to another dimension. */
		GONE,
		/**
		 * {@link #take} would refuse it by now: PvP was switched off, it withstands control, it rides, another power has it, the
		 * mind has left.
		 */
		NOT_ALLOWED
	}

	/**
	 * The hold on one body. The power asks {@link #isOver} in its own tick; an ended lease stays ended, and every call to it
	 * changes nothing more.
	 */
	public interface Lease {
		ServerPlayer body();

		Claim claim();

		/**
		 * What the mind wants from now on, in place of the wish before; it counts for {@link #WISH_TICKS}. A step over a
		 * deadly drop, down onto stalagmites that hurt, into lava, into fire or into a portal is left out, and a body that
		 * glides on wings is left to its player. While the hold is paused the wish waits.
		 *
		 * @return false when the hold is over and nothing was passed on
		 * @throws IllegalArgumentException if a share is above {@link Claim#maxShare}
		 */
		boolean steer(Wish wish);

		OwnKeys ownKeys();

		/**
		 * 0 to 1: how far the player has fought it off; at 1 the body is free. A tick counts when they walk at 90 degrees or
		 * more from where the wish walks, or walk at all while it stands still. It adds up and is not lost by a pause.
		 */
		float struggleShare();

		/** Ticks until the body is free at the latest; {@link Integer#MAX_VALUE} for a hold that does not run out. */
		int ticksLeft();

		/**
		 * Whether it does nothing for now: the player has a screen open (a bending claim only), sleeps, rides, or steers a
		 * Stand or another body by hand. Only a bending claim waits for the latter; a full one ends ({@link EndReason#NOT_ALLOWED}).
		 */
		boolean isPaused();

		boolean isOver();

		/** Null while the hold runs. */
		@Nullable
		EndReason endReason();

		/** Lets go of the body now ({@link EndReason#LET_GO}). */
		void end();
	}

	/**
	 * A running hold, for reading only.
	 *
	 * @param source        the power that steers ({@link Claim#source})
	 * @param maxShare      {@link Claim#maxShare}
	 * @param lookShare     of the wish in force, 0 while there is none
	 * @param walkShare     of the wish in force, 0 while there is none
	 * @param struggleShare {@link Lease#struggleShare}
	 * @param ticksLeft     {@link Lease#ticksLeft}
	 * @param paused        {@link Lease#isPaused}
	 */
	public record View(ResourceLocation source, float maxShare, float lookShare, float walkShare, float struggleShare,
			int ticksLeft, boolean paused) {}

	private static void within(String name, float value, float min, float max) {
		if (!(value >= min && value <= max)) {
			throw new IllegalArgumentException(name + " " + value);
		}
	}
}
