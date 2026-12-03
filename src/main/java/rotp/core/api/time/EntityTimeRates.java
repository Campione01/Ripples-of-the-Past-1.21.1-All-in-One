package rotp.core.api.time;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.core.JojoMod;
import rotp.core.customobjects.entity_projectile.DamagingEntity;
import rotp.core.customobjects.entity_projectile.OwnerBoundProjectileEntity;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.time.StandProjectileClock;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;

/**
 * Owner-keyed per-entity time rates, for add-ons that slow an entity's time down or speed it up (Made in Heaven's
 * acceleration, Neo Stand's bullet time), on both sides. A provider answers a rate above 0 for an entity and a
 * {@link Channel} (1 normal, below 1 slower, above 1 faster) or {@link #NO_RATE} (any value that is not a finite
 * positive number) when it has nothing to say. When several providers answer, the slowest rate counts, the earliest
 * registered on a tie: slowdowns and speed-ups from different sources do not multiply (owner rule G4). The core applies
 * the rate of {@link Channel#STAND_ACTIONS}, {@link Channel#MOTION} and {@link Channel#ENTITY_TICK} itself, up to
 * {@link #MAX_RATE}; {@link Channel#BEING} is for add-ons to settle among themselves which of their slowdowns applies
 * ({@link #rateExcluding}, {@link #governs}). Without a provider every rate is 1 and the core keeps no state.
 * A provider that applies a slowdown of its own by other means (skipped ticks, attributes) answers only for the
 * channels it does not already cover, or the entity is slowed twice.
 */
public final class EntityTimeRates {
	public static final float NO_RATE = Float.NaN;
	/** The fastest rate the core applies: a step count per tick above it is capped there. */
	public static final float MAX_RATE = 64.0F;
	/** The most extra entity ticks ({@link Channel#ENTITY_TICK}) a level runs in one server tick; the rest tick once. */
	public static final int MAX_EXTRA_ENTITY_TICKS = 2048;

	public enum Channel {
		/**
		 * The rate an add-on holds an entity's own time to, by whatever means it uses: the core does not apply it. Each
		 * add-on that slows or speeds up beings answers it, and asks {@link #governs} or {@link #rateExcluding} before it
		 * applies its own means, so that only the slowest source acts.
		 */
		BEING,
		/**
		 * A user's actions and power cooldowns: the actions its Stand performs and those it performs itself (for its
		 * Stand power and for its non-Stand power: Hamon, vampirism, the Pillar Man's...), its Stand power's ability and
		 * leap cooldowns, and its non-Stand power's leap cooldown and the ability cooldowns of a power data that counts
		 * them by PlayerPower#getCooldownSteps (the core's Hamon, vampirism and Pillar Man): they advance by this rate,
		 * several steps a tick above 1, with the fraction carried. Asked for the user; a Stand counts as its user.
		 */
		STAND_ACTIONS,
		/**
		 * A living entity's motion as in a film slowed 1/r times, on the paths no attribute scales. The provider scales
		 * the entity's walking and swimming speeds by r and its gravity by r squared itself (Made in Heaven does), and
		 * keeps its plain jump's height under vanilla's drag (its jump strength). The core then: in the air weakens the
		 * per-tick vertical drag so that a fall tends to r times vanilla's terminal speed, gives Levitation, ladders,
		 * vines and powder snow r times vanilla's rise and a jump, Jump Boost's bonus included, the power that reaches
		 * the height it reaches at the entity's base gravity (later, about 1/r times), and scales Slow Falling's gravity
		 * cap by r squared; in water and lava runs vanilla's sinking on the velocity divided by r, so that sinking,
		 * bubble columns (their pushes and caps times r) and swimming keep r times vanilla's speeds; scales the firework
		 * rocket's elytra boost, the climb out of water, the boost out of a fluid and the threshold under which
		 * LivingEntity.aiStep stops a slow velocity by r.
		 */
		MOTION,
		/**
		 * Whole entity ticks. The core excludes players, linked Stands, and vehicles carrying a passenger. A
		 * Stand-authored projectile advances by its user's action clock. A part with its own owner-time steps still
		 * accepts explicit ENTITY_TICK rates for the part itself. Above 1 eligible entities tick again within the level budget,
		 * below 1 they wait. Stopped time takes priority.
		 */
		ENTITY_TICK
	}

	@FunctionalInterface
	public interface Provider {
		float rate(Entity entity, Channel channel);
	}

	private static final Map<ResourceLocation, Provider> PROVIDERS = new LinkedHashMap<>();
	private static volatile ResourceLocation[] owners = new ResourceLocation[0];
	private static volatile Provider[] providers = new Provider[0];

	private EntityTimeRates() {}

	public static synchronized void register(ResourceLocation owner, Provider provider) {
		Objects.requireNonNull(owner, "owner");
		Objects.requireNonNull(provider, "provider");
		if (PROVIDERS.putIfAbsent(owner, provider) != null) {
			throw new IllegalStateException("Duplicate entity time rate provider: " + owner);
		}
		owners = PROVIDERS.keySet().toArray(new ResourceLocation[0]);
		providers = PROVIDERS.values().toArray(new Provider[0]);
	}

	/** Whether any provider is registered; every rate is 1 while none is. */
	public static boolean hasProviders() {
		return providers.length > 0 || TimeFlowFields.hasAnyFields();
	}

	/** The slowest rate the providers answer for the entity on this channel, 1 when none does. */
	public static float rate(Channel channel, Entity entity) {
		return rateExcluding(channel, entity, null);
	}

	/**
	 * How slow (or fast) the other providers make the entity on this channel: the slowest rate any provider but this
	 * owner answers, 1 when none does.
	 */
	public static float rateExcluding(Channel channel, Entity entity, @Nullable ResourceLocation owner) {
		if (!hasProviders()) {
			return 1.0F;
		}
		Entity subject = timeSubject(entity);
		if (inheritsProjectileTicks(channel, entity, subject)) {
			if (entity instanceof OwnerBoundProjectileEntity part && part.usesOwnerTimeSteps()) {
				return orNormal(legacyRate(channel, entity, owner, providers, owners));
			}
			channel = projectileTickChannel(subject, owner);
			return Math.min(orNormal(effectiveRate(channel, subject, owner)), MAX_RATE);
		}
		return orNormal(effectiveRate(channel, subject, owner));
	}

	/** A linked Stand and a Stand-authored projectile are evaluated at their live user's position. */
	public static Entity timeSubject(Entity entity) {
		if (entity instanceof StandEntity stand) {
			LivingEntity user = stand.getUser();
			if (user != stand && isLive(user)) {
				return user;
			}
		}
		else if (entity instanceof Projectile projectile) {
			LivingEntity user = projectileUser(projectile);
			if (user != null) {
				return user;
			}
		}
		return entity;
	}

	@Nullable
	private static LivingEntity projectileUser(Projectile projectile) {
		boolean standAbility = projectile instanceof DamagingEntity damaging && damaging.hasStandAbilitySource();
		Entity owner = projectile.getOwner();
		UUID savedUser = projectile instanceof StandProjectileClock clock ? clock.jojo_ripples$standTimeUser() : null;
		if (owner instanceof StandEntity stand && timeSubject(stand) instanceof LivingEntity user && user != stand) {
			return user;
		}
		if (owner instanceof LivingEntity living && !(living instanceof StandEntity) && isLive(living)
				&& (living.getUUID().equals(savedUser) || standAbility)) {
			return living;
		}
		if (savedUser != null && projectile.level() instanceof ServerLevel level) {
			LivingEntity player = level.getServer().getPlayerList().getPlayer(savedUser);
			if (isLive(player)) {
				return player;
			}
			if (level.getEntity(savedUser) instanceof LivingEntity living && isLive(living)) {
				return living;
			}
		}
		return null;
	}

	private static boolean isLive(@Nullable LivingEntity entity) {
		return entity != null && entity.isAlive() && !entity.isRemoved();
	}

	/**
	 * An action or motion rate for a Stand, or for its user's Stand cooldown.
	 * The slowest valid answer of the channel and the user's general clock applies.
	 * An orphan Stand already runs in its own entity ticks.
	 */
	public static float standRate(Channel channel, Entity entity) {
		if (!hasProviders()) {
			return 1.0F;
		}
		Entity subject = timeSubject(entity);
		float rate = effectiveRate(channel, subject, null);
		if (!(entity instanceof StandEntity) || subject != entity) {
			rate = Math.min(rate, effectiveRate(Channel.BEING, subject, null));
		}
		return Math.min(orNormal(rate), MAX_RATE);
	}

	private static float effectiveRate(Channel channel, Entity entity, @Nullable ResourceLocation owner) {
		float legacy = legacyRate(channel, entity, owner, providers, owners);
		float field = eligibleFieldRate(channel, entity, owner);
		return Math.min(legacy, field);
	}

	private static float orNormal(float rate) {
		return rate == Float.POSITIVE_INFINITY ? 1.0F : rate;
	}

	private static boolean inheritsProjectileTicks(Channel channel, Entity entity, Entity subject) {
		return channel == Channel.ENTITY_TICK && entity instanceof Projectile && subject != entity;
	}

	private static Channel projectileTickChannel(Entity subject, @Nullable ResourceLocation excluded) {
		return effectiveRate(Channel.STAND_ACTIONS, subject, excluded) <= effectiveRate(Channel.BEING, subject, excluded)
				? Channel.STAND_ACTIONS : Channel.BEING;
	}

	/** The field rate when its implementation owns this channel, or NO_RATE if an earlier provider prevails. */
	public static float fieldRate(Channel channel, Entity entity) {
		if (!TimeFlowFields.hasAnyFields()) {
			return NO_RATE;
		}
		Entity subject = timeSubject(entity);
		if (inheritsProjectileTicks(channel, entity, subject)) {
			if (entity instanceof OwnerBoundProjectileEntity part && part.usesOwnerTimeSteps()) {
				return NO_RATE;
			}
			channel = projectileTickChannel(subject, null);
		}
		float field = eligibleFieldRate(channel, subject, null);
		return field != Float.POSITIVE_INFINITY && field < legacyRate(channel, subject, null, providers, owners)
				? field : NO_RATE;
	}

	/** The owner whose rate counts for the entity on this channel (the slowest; the earliest on a tie), null if none answers. */
	@Nullable
	public static ResourceLocation governing(Channel channel, Entity entity) {
		if (!hasProviders()) {
			return null;
		}
		Entity subject = timeSubject(entity);
		boolean directPartTicks = false;
		if (inheritsProjectileTicks(channel, entity, subject)) {
			directPartTicks = entity instanceof OwnerBoundProjectileEntity part && part.usesOwnerTimeSteps();
			if (directPartTicks) {
				subject = entity;
			}
			else {
				channel = projectileTickChannel(subject, null);
			}
		}
		Provider[] all = providers;
		ResourceLocation[] keys = owners;
		float slowest = Float.POSITIVE_INFINITY;
		ResourceLocation governing = null;
		for (int i = 0; i < all.length && i < keys.length; i++) {
			float rate = ask(all[i], keys[i], subject, channel);
			if (rate < slowest) {
				slowest = rate;
				governing = keys[i];
			}
		}
		return !directPartTicks && eligibleFieldRate(channel, subject, null) < slowest ? TimeFlowFields.OWNER : governing;
	}

	/** Whether this owner's answer is the one that counts for the entity on this channel. */
	public static boolean governs(Channel channel, Entity entity, ResourceLocation owner) {
		return owner.equals(governing(channel, entity));
	}

	private static float eligibleFieldRate(Channel channel, Entity entity, @Nullable ResourceLocation excluded) {
		if (TimeFlowFields.OWNER.equals(excluded)
				|| ((channel == Channel.MOTION || channel == Channel.STAND_ACTIONS) && !(entity instanceof Player))) {
			return Float.POSITIVE_INFINITY;
		}
		if (rotp.core.subsystems.time.TimeFlowPlayerActions.usesSyncedRates(entity)) {
			// A client's player: the server weighed its field against the other providers before it sent this rate.
			float synced = rotp.core.subsystems.time.TimeFlowPlayerActions.syncedFieldRate(channel, entity);
			return Float.isNaN(synced) ? Float.POSITIVE_INFINITY : synced;
		}
		float field = TimeFlowFields.entityRate(entity);
		if (Float.isNaN(field)) {
			return Float.POSITIVE_INFINITY;
		}
		if (channel != Channel.BEING && entity instanceof LivingEntity
				&& field >= legacyRate(Channel.BEING, entity, excluded, providers, owners)) {
			return Float.POSITIVE_INFINITY;
		}
		return field;
	}

	private static float legacyRate(Channel channel, Entity entity, @Nullable ResourceLocation excluded,
			Provider[] all, ResourceLocation[] keys) {
		float slowest = Float.POSITIVE_INFINITY;
		for (int i = 0; i < all.length && i < keys.length; i++) {
			if (excluded != null && excluded.equals(keys[i])) {
				continue;
			}
			slowest = Math.min(slowest, ask(all[i], keys[i], entity, channel));
		}
		return slowest;
	}

	// POSITIVE_INFINITY for no answer
	private static float ask(Provider provider, ResourceLocation owner, Entity entity, Channel channel) {
		try {
			float rate = provider.rate(entity, channel);
			return Float.isFinite(rate) && rate > 0.0F ? rate : Float.POSITIVE_INFINITY;
		}
		catch (RuntimeException error) {
			JojoMod.getLogger().error("Entity time rate provider {} failed.", owner, error);
			return Float.POSITIVE_INFINITY;
		}
	}
}
