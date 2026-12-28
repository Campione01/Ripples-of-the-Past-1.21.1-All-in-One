package rotp.core.config.editor.client;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import javax.annotation.Nullable;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

import rotp.core.config.editor.ConfigEntry;
import rotp.core.config.editor.ConfigEntry.Bounds;
import rotp.core.config.editor.ConfigEntry.Kind;

/**
 * Numbers a setting keeps in game ticks, which the screen shows in seconds: a time as seconds (ticks / 20), a rate per tick
 * as a rate per second (x 20), an acceleration per tick squared as one per second squared (x 400), an amount per block per
 * tick of speed as one per block per second (/ 20). The files keep their ticks; only what the player reads and types is
 * converted. A time a file keeps in seconds keeps its number and reads with the same word.
 */
public final class ConfigUnits {
	public enum Unit {
		NONE, TICKS_AS_SECONDS, PER_TICK_AS_PER_SECOND, PER_TICK_SQUARED_AS_PER_SECOND_SQUARED, PER_SPEED_PER_TICK_AS_PER_SPEED_PER_SECOND,
		/** A time its file keeps in seconds already: the number as it is, with the seconds' word. */
		SECONDS
	}

	public static final String TEXT = "jojo_ripples.config.screen.unit.";
	private static final BigDecimal TICKS_PER_SECOND = BigDecimal.valueOf(20);
	private static final BigDecimal TICKS_PER_SECOND_SQUARED = BigDecimal.valueOf(400);
	private static final char SQUARED = 0xB2;

	// times their files keep in ticks, though their names do not say so (each checked against its spec's code)
	private static final Set<String> TICKS = Set.of("Stand settings.vampirismCuringDuration",
			"rotp_cream/combat.chopCooldown", "rotp_cream/combat.chompCooldown", "rotp_cream/combat.eatItemCooldown",
			"rotp_cream/combat.eatItemStackCooldown", "rotp_cream/void.voidDamageCooldown", "rotp_cream/voidBall.duration",
			"rotp_cream/voidBall.cooldown", "rotp_cream/voidBall.dynamicMinimum", "rotp_cream/voidDash.cooldown",
			"rotp_cream/semiVoid.duration", "rotp_cream/semiVoid.cooldown", "rotp_cream/semiVoid.dynamicMinimum",
			"rotp_cream/progression.voidBallVampireCooldown", "rotp_cream/progression.voidBallVampireMinimum",
			"rotp_cream/progression.semiVoidVampireCooldown", "rotp_cream/progression.semiVoidVampireMinimum",
			"rotp_kingcrimson/King Crimson Chop Config.chopCooldown",
			"rotp_kingcrimson/King Crimson Desperate Eyejab Config.desperateEyejabCooldown",
			"rotp_kingcrimson/King Crimson Epitaph Config.epitaphCooldown", "rotp_kingcrimson/King Crimson Impale Config.impaleCooldown",
			"rotp_kingcrimson/King Crimson Projectile Throw Config.projectileThrowCooldown",
			"rotp_kingcrimson/King Crimson Time Erase Config.timeEraseCooldown",
			"rotp_kingcrimson/King Crimson Time Erase Config.timeEraseDynamicMinimumCooldown",
			"rotp_kingcrimson/King Crimson Time Skip Config.timeSkipCooldown", "rotp_kingcrimson/King Crimson Time Skip Config.timeSkipDuration",
			"rotp_lonesomeme/bind.bindDuration", "rotp_spin/wrecking_ball.satelliteLifetime", "rotp_spin/cholla_cactus.needle.needleLifespan",
			"rotp_spin/cholla_cactus.hand_throw.needleLifetimePerLesson", "survivor/survivor.attackCooldown", "survivor/survivor.stuckTime",
			"survivor/survivor.wetDuration", "survivor/survivor.warmupDuration", "survivor/survivor.angerDuration",
			"rotp_tomboftheboom/magnetism.itemHitInterval", "rotp_yellowtemperance/erosion.resetDuration",
			"rotp_yellowtemperance/erosion.fireResetDuration", "darkbluemoon/darkbluemoon.barnacleBindDuration",
			"darkbluemoon/darkbluemoon.scaleShotWaterLifespan", "darkbluemoon/darkbluemoon.scaleShotLandLifespan",
			"darkbluemoon/darkbluemoon.scaleShotRegenInterval", "darkbluemoon/darkbluemoon.whirlpoolChargeTime",
			"darkbluemoon/darkbluemoon.whirlpoolLifespan", "rotp_sw/goBeyondCooldown");
	// every Tomb of the Boom cooldown is in ticks
	private static final String TICKS_PREFIX = "rotp_tomboftheboom/cooldowns.";
	// rates their files keep per tick, shown per second: speeds in blocks per tick, Cream's stamina per tick by Resolve and
	// the Stand experience a Tomb of the Boom pair gives each tick
	private static final Set<String> PER_TICK = Set.of("Stand settings.Time Stop.timeStopWindupPush", "rotp_d4c/loveTrain.tetherPull",
			"rotp_cream/progression.resolve2", "rotp_cream/progression.resolve3", "rotp_cream/progression.resolve4",
			"rotp_cream/progression.resolve2Vampire", "rotp_cream/progression.resolve3Vampire", "rotp_cream/progression.resolve4Vampire",
			"darkbluemoon/darkbluemoon.whirlpoolPullSpeed", "rotp_tomboftheboom/magnetism.pairExperience",
			"rotp_lonesomeme/bodyTravel.bodyTravelSpeed", "rotp_lonesomeme/rope.reelSpeed", "rotp_lonesomeme/rope.throwVelocity",
			"rotp_kingcrimson/King Crimson Epitaph Config.advanced.epitaphChaseReturnMin",
			"rotp_spin/ball_steer.minSpeed", "rotp_spin/ball_strike.lift", "rotp_spin/item_spin.velocity", "rotp_spin/block_spin.velocity",
			"rotp_spin/steel_ball.spinVelocity", "rotp_spin/steel_ball.plainVelocity", "rotp_spin/steel_ball.ricochetMinSpeed",
			"rotp_spin/steel_ball.friction.barkMinSpeed", "rotp_spin/steel_ball.friction.bulletMinSpeed", "rotp_spin/steel_ball.rope.maxSpeed",
			"rotp_spin/cloak_sail.maxFallSpeed", "rotp_spin/cloak_sail.maxHorizontalSpeed", "rotp_spin/golden_spin.horseGallopSpeed",
			"rotp_spin/wrecking_ball.satelliteSpeed", "rotp_spin/cholla_cactus.needle.needleSpeed",
			"rotp_spin/cholla_cactus.hand_throw.needleThrowSpeed", "rotp_spin/cholla_cactus.hand_throw.needleSpeedPerLesson",
			"rotp_spin/cholla_cactus.behavior.fastSpeedThreshold", "rotp_spin/cholla_cactus.behavior.movementThreshold",
			"rotp_spin/cholla_cactus.behavior.gustSpeedThreshold", "rotp_spin/cholla_cactus.harvest.contactMinSpeed",
			"rotp_the_fool/abilities.glideFallSpeed", "rotp_the_fool/abilities.glideFallSpeedImproved", "rotp_the_fool/abilities.glideSpeed",
			"rotp_the_fool/abilities.glideSpeedImproved", "rotp_tomboftheboom/magnetism.maxEntitySpeed",
			"rotp_tomboftheboom/magnetism.maxMetalSpeed", "rotp_tomboftheboom/magnetism.minimumImpactSpeed",
			"rotp_tomboftheboom/ironSandVolley.speed");
	// velocity in blocks per tick added each tick, a pull or a gravity: shown in blocks per second squared, as x 20 would
	// show a speed. The lesson's reduction is taken off the throw's gravity, so it is one too.
	private static final Set<String> PER_TICK_SQUARED = Set.of("rotp_spin/steel_ball.returnAcceleration",
			"rotp_spin/steel_ball.rope.pullStrength", "rotp_spin/cloak_sail.forwardPush", "rotp_spin/cholla_cactus.needle.needleGravity",
			"rotp_spin/cholla_cactus.hand_throw.needleThrowGravity", "rotp_spin/cholla_cactus.hand_throw.needleGravityReductionPerLesson",
			"rotp_tomboftheboom/magnetism.itemAcceleration", "rotp_tomboftheboom/magnetism.projectileAcceleration");
	// an amount for each block per tick of speed (damage = speed x value): shown for each block per second, beside the speeds
	private static final Set<String> PER_SPEED_PER_TICK = Set.of("rotp_spin/cholla_cactus.harvest.contactDamagePerSpeed");

	private ConfigUnits() {}

	/**
	 * A number's unit by its name's words: "millis" or "ms" is a time of the real clock; "ticks" a time in ticks; "seconds" a
	 * time in seconds, but for one per something ("secondsPerHeart"); "tick" a rate per tick ("staminaPerTick",
	 * "bloodTickDown"). The lists above hold the ones whose names do not say.
	 */
	public static Unit of(ConfigEntry entry) {
		Kind kind = entry.kind() == Kind.LIST ? entry.elementKind() : entry.kind();
		if (kind != Kind.INTEGER && kind != Kind.DECIMAL || ConfigWidgetRules.isPercent(entry) || ConfigWidgetRules.isColor(entry)) {
			return Unit.NONE;
		}
		String key = entry.key();
		if (TICKS.contains(key) || key.startsWith(TICKS_PREFIX)) {
			return Unit.TICKS_AS_SECONDS;
		}
		if (PER_TICK.contains(key)) {
			return Unit.PER_TICK_AS_PER_SECOND;
		}
		if (PER_TICK_SQUARED.contains(key)) {
			return Unit.PER_TICK_SQUARED_AS_PER_SECOND_SQUARED;
		}
		if (PER_SPEED_PER_TICK.contains(key)) {
			return Unit.PER_SPEED_PER_TICK_AS_PER_SPEED_PER_SECOND;
		}
		List<String> words = words(ConfigWidgetRules.leaf(key));
		if (words.contains("millis") || words.contains("ms")) {
			return Unit.NONE;
		}
		if (words.contains("ticks")) {
			return Unit.TICKS_AS_SECONDS;
		}
		if (words.contains("seconds") && !words.contains("per")) {
			return Unit.SECONDS;
		}
		return words.contains("tick") ? Unit.PER_TICK_AS_PER_SECOND : Unit.NONE;
	}

	/** "staminaPerTickVampire" reads stamina, per, tick, vampire. */
	static List<String> words(String name) {
		List<String> words = new ArrayList<>();
		for (String word : name.split("(?<=[a-z0-9])(?=[A-Z])|[^A-Za-z0-9]+")) {
			if (!word.isEmpty()) {
				words.add(word.toLowerCase(Locale.ROOT));
			}
		}
		return words;
	}

	/** The translation of a number with its unit: "%s s", "%s/s", "%s/s^2", "%s per block/s". */
	public static @Nullable String textKey(Unit unit) {
		return switch (unit) {
			case NONE -> null;
			case TICKS_AS_SECONDS, SECONDS -> TEXT + "seconds";
			case PER_TICK_AS_PER_SECOND -> TEXT + "per_second";
			case PER_TICK_SQUARED_AS_PER_SECOND_SQUARED -> TEXT + "per_second_squared";
			case PER_SPEED_PER_TICK_AS_PER_SPEED_PER_SECOND -> TEXT + "per_block_per_second";
		};
	}

	/** The English of {@link #textKey}, for a language that has no text for it yet. */
	public static String fallback(Unit unit) {
		return switch (unit) {
			case NONE -> "%s";
			case TICKS_AS_SECONDS, SECONDS -> "%s s";
			case PER_TICK_AS_PER_SECOND -> "%s/s";
			case PER_TICK_SQUARED_AS_PER_SECOND_SQUARED -> "%s/s" + SQUARED;
			case PER_SPEED_PER_TICK_AS_PER_SPEED_PER_SECOND -> "%s per block/s";
		};
	}

	/** The number the player reads for a stored one. */
	public static BigDecimal shown(Unit unit, double stored) {
		BigDecimal value = new BigDecimal(Double.toString(stored));
		return switch (unit) {
			case NONE, SECONDS -> value;
			case TICKS_AS_SECONDS, PER_SPEED_PER_TICK_AS_PER_SPEED_PER_SECOND -> value.divide(TICKS_PER_SECOND, MathContext.DECIMAL64);
			case PER_TICK_AS_PER_SECOND -> value.multiply(TICKS_PER_SECOND);
			case PER_TICK_SQUARED_AS_PER_SECOND_SQUARED -> value.multiply(TICKS_PER_SECOND_SQUARED);
		};
	}

	/** The stored amount a shown one stands for, unrounded. */
	static BigDecimal stored(Unit unit, BigDecimal shown) {
		return switch (unit) {
			case NONE, SECONDS -> shown;
			case TICKS_AS_SECONDS, PER_SPEED_PER_TICK_AS_PER_SPEED_PER_SECOND -> shown.multiply(TICKS_PER_SECOND);
			case PER_TICK_AS_PER_SECOND -> shown.divide(TICKS_PER_SECOND, MathContext.DECIMAL64);
			case PER_TICK_SQUARED_AS_PER_SECOND_SQUARED -> shown.divide(TICKS_PER_SECOND_SQUARED, MathContext.DECIMAL64);
		};
	}

	public static BigDecimal shown(Unit unit, JsonElement stored) {
		return shown(unit, new BigDecimal(stored.getAsString()).doubleValue());
	}

	/** A shown number as it reads: 15, 1.5, 0.05, never 15.0 nor 1.5E+1. */
	public static String format(BigDecimal shown) {
		BigDecimal rounded = shown.round(new MathContext(12, RoundingMode.HALF_UP)).stripTrailingZeros();
		return (rounded.scale() < 0 ? rounded.setScale(0) : rounded).toPlainString();
	}

	public static String format(Unit unit, JsonElement stored) {
		return format(shown(unit, stored));
	}

	// no setting holds a number with more places than this either side of the point (a double's own reach is about 324)
	private static final int MAX_PLACES = 400;

	/**
	 * A typed number, or null when it is none or lies past any number a setting holds: 1e999999999 parses, but rounding it to
	 * a whole tick throws, and 1e99999999 takes the game minutes.
	 */
	public static @Nullable BigDecimal number(String typed) {
		try {
			BigDecimal number = new BigDecimal(typed.trim());
			return Math.abs((long) number.scale()) <= MAX_PLACES ? number : null;
		}
		catch (NumberFormatException notANumber) {
			return null;
		}
	}

	/**
	 * The stored value a typed number stands for, or null when it is not a number or the setting cannot take it. A whole
	 * number of ticks takes the nearest tick: 1.33 s is 27 ticks, which reads 1.35 s.
	 */
	public static @Nullable JsonElement parse(Unit unit, Kind kind, @Nullable Bounds bounds, String typed) {
		BigDecimal shown = number(typed);
		if (shown == null) {
			return null;
		}
		BigDecimal stored = stored(unit, shown);
		if (kind == Kind.INTEGER) {
			BigDecimal whole = stored.setScale(0, RoundingMode.HALF_UP);
			if (whole.compareTo(BigDecimal.valueOf(Integer.MAX_VALUE)) > 0 || whole.compareTo(BigDecimal.valueOf(Integer.MIN_VALUE)) < 0) {
				return null;
			}
			int value = whole.intValue();
			return bounds == null || bounds.contains(value) ? new JsonPrimitive(value) : null;
		}
		double value = stored.doubleValue();
		// past a double's reach is infinite, which no setting holds and the server refuses
		return Double.isFinite(value) && (bounds == null || bounds.contains(value)) ? new JsonPrimitive(value) : null;
	}
}
