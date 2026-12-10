package rotp.core.api.creature;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.creature.CoreBondProviders;
import rotp.core.subsystems.creature.CreatureMarks;
import rotp.core.subsystems.creature.CreatureOrderState;
import rotp.core.subsystems.creature.CreatureOwnerNames;
import rotp.core.subsystems.mobcontrol.MobControlState;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.scores.PlayerTeam;

/**
 * Friend and foe of creatures that belong to someone: a Gold Experience lifeform, a tamed animal, a Hungry Zombie, an
 * add-on's creature. A bonded creature never picks its owner, his Stand, his other creatures or the players he may not
 * harm as a target (TargetingConditions), never hurts them (Stand hits, its projectiles, its explosions), and is allied
 * to them (Entity#isAlliedTo). Its species' instincts stay otherwise (stance NATURAL); the Stance order narrows or widens
 * them. Server side only: on a client every creature is unbonded.
 */
public final class CreatureBonds {
	private static final Logger LOGGER = LogUtils.getLogger();
	/** How long a creature's bond is kept before its providers are asked again. */
	public static final int CACHE_TICKS = 40;
	/** How far back a hit counts toward HOSTILE ({@link OwnerCombatMemory}). */
	public static final int OWN_ATTACKER_TICKS = 100;

	private static final List<Entry> PROVIDERS = new CopyOnWriteArrayList<>();

	static {
		CoreBondProviders.registerAll(CreatureBonds::registerProvider);
	}

	private CreatureBonds() {}

	private record Entry(ResourceLocation id, BondProvider provider, boolean override) {}

	/**
	 * Adds a provider; the providers are asked in the order they were registered (the core's Gold Experience, tamed
	 * animal and Hungry Zombie providers first), the first bond found wins.
	 *
	 * @throws IllegalStateException for an id already registered
	 */
	public static synchronized void registerProvider(ResourceLocation id, BondProvider provider) {
		registerProvider(id, provider, false);
	}

	/**
	 * Adds a provider for a temporary or reversible change of bond. Override providers are asked before the
	 * ordinary providers, in their registration order. A null answer preserves the ordinary bond.
	 */
	public static synchronized void registerOverrideProvider(ResourceLocation id, BondProvider provider) {
		registerProvider(id, provider, true);
	}

	private static void registerProvider(ResourceLocation id, BondProvider provider, boolean override) {
		Objects.requireNonNull(id, "id");
		Objects.requireNonNull(provider, "provider");
		for (Entry entry : PROVIDERS) {
			if (entry.id().equals(id)) {
				throw new IllegalStateException("Duplicate creature bond provider: " + id);
			}
		}
		if (override) {
			int index = 0;
			while (index < PROVIDERS.size() && PROVIDERS.get(index).override()) {
				index++;
			}
			PROVIDERS.add(index, new Entry(id, provider, true));
		}
		else {
			PROVIDERS.add(new Entry(id, provider, false));
		}
	}

	public static List<ResourceLocation> providerIds() {
		return PROVIDERS.stream().map(Entry::id).toList();
	}

	/** The creature's bond, or null (also for anything but a mob on the server). */
	@Nullable
	public static Bond bondOf(@Nullable Entity entity) {
		if (!(entity instanceof Mob mob) || !(mob.level() instanceof ServerLevel level)) {
			return null;
		}
		MobControlState state = MobControlState.get(mob);
		long now = level.getGameTime();
		if (state.bondDirty || state.bondCheckedAt == Long.MIN_VALUE || now - state.bondCheckedAt >= CACHE_TICKS || now < state.bondCheckedAt
				|| state.bond != null && !state.bond.holdsAt(now)) {
			Bond previous = state.bond;
			state.bond = findBond(mob, now);
			state.bondCheckedAt = now;
			state.bondDirty = false;
			if (!Objects.equals(previous, state.bond)) {
				CreatureMarks.requestRefresh(mob);
			}
		}
		return state.bond;
	}

	@Nullable
	public static UUID ownerOf(@Nullable Entity entity) {
		Bond bond = bondOf(entity);
		return bond != null ? bond.owner() : null;
	}

	public static boolean isBonded(@Nullable Entity entity) {
		return bondOf(entity) != null;
	}

	/** Whether the entity is a creature of this owner. */
	public static boolean isBondedTo(@Nullable Entity entity, UUID owner) {
		Bond bond = bondOf(entity);
		return bond != null && bond.owner().equals(owner);
	}

	/** The creature's bond is asked of its providers again at its next use; call it when an answer changes. */
	public static void invalidate(@Nullable Entity entity) {
		if (entity instanceof Mob mob && !mob.level().isClientSide()) {
			MobControlState state = MobControlState.existing(mob);
			if (state != null) {
				state.bondDirty = true;
			}
			CreatureMarks.requestRefresh(mob);
		}
	}

	/** The creature's stance: NATURAL unless a Stance order says otherwise. */
	public static Stance stanceOf(Mob creature) {
		CreatureOrderState orders = CreatureOrderState.existing(creature);
		return orders != null ? orders.stance() : Stance.NATURAL;
	}

	/** What {@code other} is to the creature (§3.2 of the creature design, rules 1 to 11). */
	public static Relation relation(Mob creature, LivingEntity other) {
		if (other == creature) {
			return Relation.SELF;
		}
		Bond bond = bondOf(creature);
		return bond != null ? relationUnder(bond, creature, other) : Relation.NEUTRAL;
	}

	/** What {@code other} is to a creature of this bond. */
	public static Relation relationUnder(Bond bond, Mob creature, LivingEntity other) {
		if (other == creature) {
			return Relation.SELF;
		}
		if (!(creature.level() instanceof ServerLevel level)) {
			return Relation.NEUTRAL;
		}
		UUID owner = bond.owner();
		LivingEntity otherUser = standUser(other);
		if (owner.equals(otherUser.getUUID())) {
			return Relation.OWNER;
		}
		Bond otherBond = otherUser instanceof Mob ? bondOf(otherUser) : null;
		if (otherBond != null && owner.equals(otherBond.owner())) {
			return Relation.FRIEND;
		}
		LivingEntity ownerEntity = ownerEntity(level, owner);
		if (otherUser instanceof Player otherPlayer && (ownerEntity instanceof Player ownerPlayer
				? !ownerPlayer.canHarmPlayer(otherPlayer)
				: ownerEntity == null && offlineOwnerCannotHarm(level, owner, otherPlayer))) {
			return Relation.FRIEND;
		}
		if (ownerEntity != null) {
			if (ownerEntity.isAlliedTo(otherUser)) {
				return Relation.FRIEND;
			}
			if (otherBond != null) {
				LivingEntity otherOwner = ownerEntity(level, otherBond.owner());
				PlayerTeam team = otherOwner == null ? ownerEntity.getTeam() : null;
				if (otherOwner != null ? ownerEntity.isAlliedTo(otherOwner)
						: team != null && team.isAlliedTo(awayTeam(level, otherBond.owner()))) {
					return Relation.FRIEND;
				}
			}
		}
		long now = level.getGameTime();
		if (OwnerCombatMemory.attackedRecently(owner, otherUser.getUUID(), now)) {
			return Relation.HOSTILE;
		}
		if (OwnerCombatMemory.isFight(owner, otherUser.getUUID(), now)) {
			return Relation.HOSTILE;
		}
		if (otherUser instanceof Enemy && otherUser instanceof Mob monster && targetsOwnerOrFriend(monster, owner)) {
			return Relation.HOSTILE;
		}
		if (otherUser instanceof Enemy && stanceOf(creature) == Stance.AGGRESSIVE) {
			return Relation.HOSTILE;
		}
		return Relation.NEUTRAL;
	}

	/**
	 * How pressing a HOSTILE being is to a creature of this bond, for the Defensive and Aggressive stances' choice of a
	 * target: 0 hurt the owner lately, 1 hurt the creature, 2 hurt a friend, 3 the owner's fight, 4 a monster after the
	 * owner or a friend, 5 (Aggressive) any monster; -1 not a threat.
	 */
	public static int threatClass(Bond bond, Mob creature, LivingEntity other) {
		if (!(creature.level() instanceof ServerLevel level)) {
			return -1;
		}
		Relation relation = relationUnder(bond, creature, other);
		if (relation != Relation.HOSTILE) {
			return -1;
		}
		UUID owner = bond.owner();
		LivingEntity otherUser = standUser(other);
		UUID otherId = otherUser.getUUID();
		long now = level.getGameTime();
		if (OwnerCombatMemory.attackedVictim(owner, otherId, owner, now)) {
			return 0;
		}
		if (creature.getLastHurtByMob() == otherUser
				&& creature.tickCount - creature.getLastHurtByMobTimestamp() <= OWN_ATTACKER_TICKS
				|| OwnerCombatMemory.attackedVictim(owner, otherId, creature.getUUID(), now)) {
			return 1;
		}
		if (OwnerCombatMemory.attackedRecently(owner, otherId, now)) {
			return 2;
		}
		if (OwnerCombatMemory.isFight(owner, otherId, now)) {
			return 3;
		}
		if (otherUser instanceof Mob monster && otherUser instanceof Enemy && targetsOwnerOrFriend(monster, owner)) {
			return 4;
		}
		return 5;
	}

	/**
	 * Whether a bonded attacker must leave this target alone as a target: OWNER and FRIEND always, NEUTRAL under the
	 * Defensive stance, all but its own attacker under the Passive stance. The core's TargetingConditions hook.
	 */
	public static boolean refusesTarget(Mob attacker, LivingEntity target) {
		Bond bond = bondOf(attacker);
		if (bond == null) {
			return false;
		}
		Relation relation = relationUnder(bond, attacker, target);
		if (relation.isFriendly()) {
			return true;
		}
		return switch (stanceOf(attacker)) {
			case DEFENSIVE -> relation != Relation.HOSTILE;
			case PASSIVE -> !isOwnAttacker(attacker, target);
			default -> false;
		};
	}

	/** Whether the attacker is a bonded creature and the target its OWNER or a FRIEND: a hit to be left out or cancelled. */
	public static boolean isFriendlyFire(@Nullable LivingEntity attacker, LivingEntity target) {
		if (!(attacker instanceof Mob creature) || attacker == target) {
			return false;
		}
		Bond bond = bondOf(creature);
		return bond != null && relationUnder(bond, creature, target).isFriendly();
	}

	/**
	 * Whether {@code other} (a Stand: its user) is a creature of a player the creature's owner may not harm (PvP off,
	 * his team), as that player himself is its FRIEND; of such a player away too (logged out, dead on his death screen),
	 * whose team the scoreboard knows by his name. With PvP off on the server, not one whose blow hurt the owner's side
	 * lately ({@link OwnerCombatMemory#landedAttackRecently}: the owner or a creature of his; a blow the damage pipeline
	 * turned away does not count): his creatures fight it back. With PvP on, a team mate's creature stays protected
	 * whatever it did. A creature is one by the bond providers (an OwnableEntity, a Hungry Zombie, a Gold Experience
	 * lifeform, an add-on's); a modded pet no provider answers for has no owner here. False for an unbonded creature, and
	 * on a client.
	 */
	public static boolean isProtectedCreature(Mob creature, LivingEntity other) {
		if (!(creature.level() instanceof ServerLevel level)) {
			return false;
		}
		Bond bond = bondOf(creature);
		LivingEntity otherUser = standUser(other);
		Bond otherBond = bond != null && otherUser instanceof Mob ? bondOf(otherUser) : null;
		if (otherBond == null || otherBond.owner().equals(bond.owner())) {
			return false;
		}
		var server = level.getServer();
		if (!server.isPvpAllowed()
				&& OwnerCombatMemory.landedAttackRecently(bond.owner(), otherUser.getUUID(), level.getGameTime())) {
			return false;
		}
		LivingEntity otherOwnerEntity = ownerEntity(level, otherBond.owner());
		if (!(otherOwnerEntity instanceof Player otherOwner)) {
			if (otherOwnerEntity != null || CreatureOwnerNames.nameOf(server, otherBond.owner()) == null) {
				return false;
			}
			if (!server.isPvpAllowed()) {
				return true;
			}
			// the owner's team (his, or by his name while he is away too) is the away player's and has no friendly fire
			LivingEntity ownerEntity = ownerEntity(level, bond.owner());
			PlayerTeam team = ownerEntity instanceof Player ownerPlayer ? ownerPlayer.getTeam()
					: ownerEntity == null ? awayTeam(level, bond.owner()) : null;
			return team != null && !team.isAllowFriendlyFire() && team.isAlliedTo(awayTeam(level, otherBond.owner()));
		}
		LivingEntity ownerEntity = ownerEntity(level, bond.owner());
		return ownerEntity instanceof Player ownerPlayer ? !ownerPlayer.canHarmPlayer(otherOwner)
				: ownerEntity == null && offlineOwnerCannotHarm(level, bond.owner(), otherOwner);
	}

	/**
	 * Entity#isAlliedTo by bond: a bonded creature and its owner (or his Stand) or another creature of his, both ways.
	 */
	public static boolean alliedByBond(Entity self, Entity other) {
		if (self == other || other == null || !(self.level() instanceof ServerLevel)) {
			return false;
		}
		Entity otherUser = other instanceof StandEntity stand && stand.getUser() != null ? stand.getUser() : other;
		Bond selfBond = bondOf(self);
		if (selfBond != null) {
			if (selfBond.owner().equals(otherUser.getUUID())) {
				return true;
			}
			Bond otherBond = bondOf(otherUser);
			return otherBond != null && otherBond.owner().equals(selfBond.owner());
		}
		Bond otherBond = bondOf(otherUser);
		return otherBond != null && otherBond.owner().equals(self.getUUID());
	}

	/** The being behind a hit: the shooter of a projectile, the user of a Stand. */
	@Nullable
	public static LivingEntity attackOrigin(DamageSource source) {
		Entity entity = source.getEntity() != null ? source.getEntity() : source.getDirectEntity();
		for (int depth = 0; depth < 4 && entity instanceof Projectile projectile; depth++) {
			Entity owner = projectile.getOwner();
			if (owner == null || owner == entity) {
				break;
			}
			entity = owner;
		}
		return entity instanceof LivingEntity living ? standUser(living) : null;
	}

	@Nullable
	public static LivingEntity ownerEntity(ServerLevel level, UUID owner) {
		Entity entity = level.getEntity(owner);
		if (entity instanceof LivingEntity living && living.isAlive()) {
			return living;
		}
		Player player = level.getServer().getPlayerList().getPlayer(owner);
		return player != null && player.isAlive() ? player : null;
	}

	private static boolean offlineOwnerCannotHarm(ServerLevel level, UUID owner, Player other) {
		var server = level.getServer();
		if (!server.isPvpAllowed()) {
			return true;
		}
		String name = CreatureOwnerNames.nameOf(server, owner);
		PlayerTeam team = name != null ? level.getScoreboard().getPlayersTeam(name) : null;
		return team != null && !team.isAllowFriendlyFire() && team.isAlliedTo(other.getTeam());
	}

	/** The team of a player away (logged out, dead on his death screen), by the name the server keeps of him. */
	@Nullable
	private static PlayerTeam awayTeam(ServerLevel level, UUID player) {
		String name = CreatureOwnerNames.nameOf(level.getServer(), player);
		return name != null ? level.getScoreboard().getPlayersTeam(name) : null;
	}

	private static boolean isOwnAttacker(Mob creature, LivingEntity target) {
		LivingEntity attacker = creature.getLastHurtByMob();
		return attacker != null && attacker == standUser(target)
				&& creature.tickCount - creature.getLastHurtByMobTimestamp() <= OWN_ATTACKER_TICKS;
	}

	private static boolean targetsOwnerOrFriend(Mob monster, UUID owner) {
		LivingEntity target = monster.getTarget();
		if (target == null) {
			return false;
		}
		LivingEntity targetUser = standUser(target);
		return owner.equals(targetUser.getUUID()) || targetUser != monster && isBondedTo(targetUser, owner);
	}

	private static LivingEntity standUser(LivingEntity entity) {
		if (entity instanceof StandEntity stand) {
			LivingEntity user = stand.getUser();
			if (user != null) {
				return user;
			}
		}
		return entity;
	}

	@Nullable
	private static Bond findBond(Mob mob, long now) {
		for (Entry entry : PROVIDERS) {
			Bond bond;
			try {
				bond = entry.provider().bondOf(mob);
			}
			catch (RuntimeException error) {
				LOGGER.error("Creature bond provider {} failed for {}", entry.id(), mob, error);
				continue;
			}
			if (bond != null && bond.holdsAt(now)) {
				return bond;
			}
		}
		return null;
	}
}
