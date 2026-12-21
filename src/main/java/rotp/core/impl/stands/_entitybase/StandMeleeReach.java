package rotp.core.impl.stands._entitybase;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.annotation.Nullable;

import rotp.core.JojoModConfig;
import rotp.core.api.entity.TargetContacts;
import rotp.core.api.stand.MeleeReachProfile;
import rotp.core.api.stand.MeleeReachProfile.Group;
import rotp.core.api.stand.StandUserSize;
import rotp.core.powersystem.ability.AbilityUsageGroup;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.entity.StandControlType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandStatFormulas;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.target.HitResultUtil;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The reach of a melee Stand's attacks (owner, 2026-10-30 and 2026-11-01). Its punches, heavy punches (the
 * charged one too), barrages and the add-on melee specials that opt in (EntityActionType#isReachingMeleeAttack) strike an
 * entity as far as its base reach, the larger of its user's reach (1.16 StandEntity.getAimDistance)
 * and its max range (at normal size, The World 10, Star Platinum its user's 5), plus a margin past it, a quarter of
 * the base reach and at least one scaled block. An entity the Stand cannot reach from where it stands must be
 * on its user's look and in its user's sight ({@link #reachable}). The Stand flies out to it ({@link #flyOutOffset}) at
 * its own speed ({@link #flightSpeed}). Full strength up to the base reach; through the margin the damage and knockback
 * fall to a quarter ({@link #strikeFactor}). Under remote control the Stand goes as far as its base reach plus half of it
 * (two scaled blocks at least) and weakens through that margin (StandEntity#updateStrengthMultipliers). A Stand away from its
 * user to strike cannot guard ({@link #isAwayToStrike}). What its Stand reaches from where it is stays as in 1.16.
 *
 * <p>Owner, 2026-12-17: which rule a Stand follows is its {@link MeleeReachProfile}: the Stand entity's own, else the row
 * below for its type, else its control type (CLOSE_RANGE_DIRECT and HYBRID_FORM are melee, whatever their range). Full
 * strength reaches as far as its full-strength range F (its max range unless a row says otherwise); a Stand whose F is
 * short of its user's reach keeps 85% from there to that reach, then weakens to a quarter at its farthest reach. With
 * the server's strict melee distance a Stand of the first two groups is at full strength only within F, loses half of its
 * strength a block past it, keeps a tenth at least and reaches no further than two blocks past F. With the server's melee
 * reach limit no melee reach, remote movement included, goes past eight blocks. With either, the farthest reach holds a
 * strike wherever the Stand stands ({@link #withinMeleeLimits}). Neither touches a Stand while its profile is not melee,
 * nor a skill with its own range, nor the Stand's weakening under remote control for what else it does.</p>
 */
public final class StandMeleeReach {
	/**
	 * Original close-range classification limit, now only for a Stand whose type the game does not know.
	 * @deprecated Melee follows the control type and the explicit rows, not the range.
	 */
	@Deprecated
	public static final double CLOSE_RANGE_MAX = 10;
	/** How far from its user a Stand counts as away, past its offsets of 1.16 (at most two blocks in front). */
	public static final double AWAY_DISTANCE = 3;
	/** The server's melee reach limit, in blocks at normal size. */
	public static final double LIMITED_REACH = 8;
	/** How far past its full-strength range a Stand reaches under the strict melee distance, in blocks at normal size. */
	public static final double STRICT_REACH_PAST_FULL = 2;
	// a Stand held at its farthest reach stands there up to rounding
	private static final double LIMIT_TOLERANCE = 1.0E-6D;

	private static final Map<ResourceLocation, MeleeReachProfile> CORE_ROWS = rows(
			// group 2: the max range is an attack distance, not only where the Stand goes
			row("kiss:kiss", MeleeReachProfile.attackDistance()),
			row("rotp_hd:heavens_door", MeleeReachProfile.attackDistance()),
			row("darkbluemoon:dark_blue_moon", MeleeReachProfile.attackDistance()),
			row("geraddon:ger_stand", MeleeReachProfile.attackDistance(10, 15)),
			row("rotp_twoh:the_world_over_heaven", MeleeReachProfile.attackDistance(12, 20)),
			row("rotp_the_fool:the_fool", MeleeReachProfile.attackDistance(20)),
			row("rotp_pw:pw", MeleeReachProfile.attackDistance(18)),
			// group 3: their stated range belongs to control or an ability, not to a punch from the holder
			row("rotp_zgd:green_day", MeleeReachProfile.HOLDER_REACH_ONLY),
			row("highwaystar:highway_star", MeleeReachProfile.HOLDER_REACH_ONLY),
			row("rotp_cm:cmoon", MeleeReachProfile.HOLDER_REACH_ONLY),
			row("cmoon_rm:cmoon", MeleeReachProfile.HOLDER_REACH_ONLY),
			row("jumping_jack_flash:jumping_jack_flash", MeleeReachProfile.HOLDER_REACH_ONLY),
			row("rotp_whitesnake:whitesnake", MeleeReachProfile.HOLDER_REACH_ONLY),
			row("rotp_echoes:echoes_act1", MeleeReachProfile.HOLDER_REACH_ONLY),
			row("rotp_echoes:echoes_act2", MeleeReachProfile.HOLDER_REACH_ONLY),
			row("rotp_rhcp:rhcp", MeleeReachProfile.HOLDER_REACH_ONLY),
			row("rotp_nextalbum:silver_chariot_requiem", MeleeReachProfile.HOLDER_REACH_ONLY),
			// not melee (owner, 2026-12-17): 1.16's rules, untouched by the melee settings
			row("rotp_justice:justice", MeleeReachProfile.NOT_MELEE),
			row("rotp_tog:tower_of_gray", MeleeReachProfile.NOT_MELEE));

	private StandMeleeReach() {}

	@SafeVarargs
	private static Map<ResourceLocation, MeleeReachProfile> rows(Map.Entry<ResourceLocation, MeleeReachProfile>... rows) {
		Map<ResourceLocation, MeleeReachProfile> map = new LinkedHashMap<>();
		for (Map.Entry<ResourceLocation, MeleeReachProfile> row : rows) {
			if (map.put(row.getKey(), row.getValue()) != null) {
				throw new IllegalStateException("Two melee reach rows for " + row.getKey());
			}
		}
		return Collections.unmodifiableMap(map);
	}

	private static Map.Entry<ResourceLocation, MeleeReachProfile> row(String standId, MeleeReachProfile profile) {
		return Map.entry(ResourceLocation.parse(standId), profile);
	}

	/** The core's rows by Stand type id, in their order. */
	public static Map<ResourceLocation, MeleeReachProfile> coreRows() {
		return CORE_ROWS;
	}

	/** The profile in force: the Stand entity's own, else the row for its type, else its control type's. */
	public static MeleeReachProfile profile(StandEntity stand) {
		MeleeReachProfile own = stand.getMeleeReachProfile();
		if (own != null) {
			return own;
		}
		ResourceLocation id = stand.getStandType();
		MeleeReachProfile row = id != null ? CORE_ROWS.get(id) : null;
		if (row != null) {
			return row;
		}
		StandType type = id != null ? StandType.fromId(id) : null;
		StandControlType control = type != null ? type.getStandControlType() : stand.getStandTypeControl();
		if (control == null) {
			return stand.getUnscaledMaxRange() <= CLOSE_RANGE_MAX ? MeleeReachProfile.CLOSE_RANGE : MeleeReachProfile.NOT_MELEE;
		}
		return control == StandControlType.CLOSE_RANGE_DIRECT || control == StandControlType.HYBRID_FORM
				? MeleeReachProfile.CLOSE_RANGE : MeleeReachProfile.NOT_MELEE;
	}

	public static Group group(StandEntity stand) {
		return profile(stand).group();
	}

	/**
	 * Whether the Stand's remote movement and remote weakening follow the melee rule too (groups 1 and 2), not only its
	 * strikes.
	 */
	public static boolean isCloseRange(StandEntity stand) {
		return group(stand).usesStandRange();
	}

	public static boolean usesMeleeReach(StandEntity stand) {
		return group(stand).isMelee();
	}

	public static double baseReach(StandEntity stand, LivingEntity user) {
		return distances(stand, user, false, StandUserSize.of(stand).reachScale()).reachedBase();
	}

	public static double maxReach(StandEntity stand, LivingEntity user, boolean remoteControl) {
		return maxReach(stand, user, remoteControl, StandUserSize.of(stand).reachScale());
	}

	private static double maxReach(StandEntity stand, LivingEntity user, boolean remoteControl, double reachScale) {
		return distances(stand, user, remoteControl, reachScale).reachedMax();
	}

	/** How far the Stand strikes at full strength now: its F at its size, within the server's melee reach limit. */
	public static double fullStrengthRange(StandEntity stand, LivingEntity user) {
		Distances distances = distances(stand, user, false, StandUserSize.of(stand).reachScale());
		return Math.min(distances.full(), distances.limit());
	}

	/**
	 * A Stand's melee distances now, in blocks: where its strength starts to fall (full), where it reaches at that rate
	 * (base), where it ends (max), and the limit no reach goes past.
	 */
	private record Distances(double full, double base, double max, double limit, double scale, boolean strict) {
		double reachedBase() {
			return Math.min(base, limit);
		}

		double reachedMax() {
			return Math.min(max, limit);
		}

		// The limit cuts the reach short; within it the strength is what it would be without the limit.
		float strength(double distance) {
			return strict ? StandStatFormulas.strictMeleeStrengthFactor(distance, full, scale)
					: StandStatFormulas.meleeReachStrengthFactor(distance, full, base, max);
		}

		// with either setting the farthest reach is a wall: nothing melee past it, wherever the Stand stands
		boolean bounded() {
			return strict || limit < Double.POSITIVE_INFINITY;
		}
	}

	private static Distances distances(StandEntity stand, LivingEntity user, boolean remoteControl, double scale) {
		return distances(stand, user, remoteControl, scale, true);
	}

	private static Distances distances(StandEntity stand, LivingEntity user, boolean remoteControl, double scale,
			boolean strictApplies) {
		MeleeReachProfile profile = profile(stand);
		Group group = profile.group();
		JojoModConfig.Common config = JojoModConfig.getCommonConfigInstance(stand.level().isClientSide());
		double limit = group.isMelee() && config.limitMeleeStandReach.get() ? LIMITED_REACH * scale : Double.POSITIVE_INFINITY;
		double holder = StandEntityPunchAbility.userAimReach(user, stand, scale);
		if (group == Group.HOLDER_REACH_ONLY) {
			return new Distances(holder, holder, holder + StandStatFormulas.meleeReachMargin(holder, remoteControl, scale),
					limit, scale, false);
		}
		// Scaled by melee reach, keeping the separate long-range modifier out of the comparison.
		double full = (profile.hasFullStrengthRange() ? profile.fullStrengthRange() : stand.getUnscaledMaxRange()) * scale;
		if (group.usesStandRange() && strictApplies && config.strictMeleeStandDistance.get()) {
			double max = full + STRICT_REACH_PAST_FULL * scale;
			if (profile.hasFarthestReach()) {
				max = Math.min(max, Math.max(profile.farthestReach() * scale, full));
			}
			return new Distances(full, full, max, limit, scale, true);
		}
		double base = Math.max(holder, full);
		double max = profile.hasFarthestReach() ? Math.max(profile.farthestReach() * scale, base)
				: base + StandStatFormulas.meleeReachMargin(base, remoteControl, scale);
		return new Distances(full, base, max, limit, scale, false);
	}

	/**
	 * A punch, heavy punch (the charged one too) or barrage, an add-on's that extends them too, but not a grab's. An
	 * action of another class reaches as they do when its ability opts in ({@link #isReachingAttack(EntityActionInstance)}).
	 */
	public static boolean isReachingAttack(@Nullable EntityActionType ability) {
		return ability != null && ability.getAbilityUsageCategory() != AbilityUsageGroup.GRAB
				&& (ability instanceof StandEntityPunchAbility || ability instanceof StandEntityHeavyPunchAbility
						|| ability instanceof StandEntityHeavyPunchChargedAbility || ability instanceof StandEntityBarrageAbility);
	}

	/**
	 * Whether the action is a reaching attack: its ability is one ({@link #isReachingAttack(EntityActionType)}), or answers
	 * {@link EntityActionType#isReachingMeleeAttack} for it, as an add-on's melee special built on another class does.
	 */
	public static boolean isReachingAttack(@Nullable EntityActionInstance action) {
		return action != null && action.ability != null
				&& (isReachingAttack(action.ability) || action.ability.isReachingMeleeAttack(action));
	}

	/**
	 * Whether the Stand's current action reaches out: a reaching attack ({@link #isReachingAttack(EntityActionInstance)})
	 * of a melee Stand whose user aims it and that follows its user whole, not under remote control nor in its
	 * arms-only mode.
	 */
	public static boolean reachesOut(StandEntity stand) {
		EntityActionInstance action = LivingComponentAction.getCurEntityAction(stand);
		return isReachingAttack(action) && stand.getUser() != null && usesMeleeReach(stand)
				&& !stand.aimsWithoutUser() && stand.isFollowingUser() && !stand.isArmsOnlyMode();
	}

	/** From the user's eyes to the nearest point of the entity's box. */
	public static double userDistance(LivingEntity user, Entity target) {
		return Math.sqrt(target.getBoundingBox().distanceToSqr(user.getEyePosition()));
	}

	/** Whether a block's collision shape does not stand between the user's eyes and both the entity's eyes and centre. */
	public static boolean userSees(LivingEntity user, Entity target) {
		Vec3 eyes = user.getEyePosition();
		return !wallBetween(user, eyes, target.getEyePosition()) || !wallBetween(user, eyes, target.getBoundingBox().getCenter());
	}

	private static boolean wallBetween(LivingEntity user, Vec3 from, Vec3 to) {
		return HitResultUtil.clipBlocks(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, user),
				user.level()).getType() != HitResult.Type.MISS;
	}

	/**
	 * Whether the entity is ahead of the user and within the Stand's own reach of the user's look line, so that a Stand
	 * flying out along that look reaches it.
	 */
	public static boolean onUserLook(StandEntity stand, LivingEntity user, Entity target) {
		Vec3 eyes = user.getEyePosition();
		Vec3 look = user.getLookAngle();
		AABB box = target.getBoundingBox();
		double along = box.getCenter().subtract(eyes).dot(look);
		if (along <= 0) {
			return false;
		}
		double reach = stand.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE);
		return box.distanceToSqr(eyes.add(look.scale(along))) <= reach * reach;
	}

	/**
	 * Whether the Stand's current action reaches out to the entity: it reaches out ({@link #reachesOut}), the entity is
	 * within the max reach of the user, on the user's look ({@link #onUserLook}) and in the user's sight.
	 */
	public static boolean reachable(StandEntity stand, Entity entity) {
		LivingEntity user = stand.getUser();
		return user != null && reachesOut(stand) && inSightAndReach(stand, user, entity, maxReach(stand, user, false));
	}

	private static boolean inSightAndReach(StandEntity stand, LivingEntity user, Entity entity, double maxReach) {
		return userDistance(user, entity) <= maxReach && onUserLook(stand, user, entity) && userSees(user, entity);
	}

	/**
	 * Whether a strike reaches the entity: the Stand reaches it from where it is (1.16), or reaches out to it; either within
	 * the server's melee limits ({@link #withinMeleeLimits}).
	 */
	public static boolean strikeReaches(StandEntity stand, Entity entity, boolean standReaches) {
		return withinMeleeLimits(stand, entity) && (standReaches || reachable(stand, entity));
	}

	/**
	 * Whether the action keeps the entity: within 1.16's range of the action, or as far as it reaches out to it; either
	 * within the server's melee limits ({@link #withinMeleeLimits}).
	 */
	public static boolean keepsEntity(StandEntity stand, Entity entity, boolean keptBy116Range) {
		return withinMeleeLimits(stand, entity) && (keptBy116Range || reachable(stand, entity));
	}

	/**
	 * Whether the server's melee settings let the Stand's current reaching attack ({@link #isReachingAttack(EntityActionInstance)})
	 * strike the entity (owner, 2026-12-17). With the strict melee distance or the melee reach limit holding for the Stand,
	 * nothing farther from its user than its farthest reach is struck, also what the Stand reaches from where it stands
	 * (under remote control, away to strike, left where it was); under remote control the Stand itself stands within that
	 * reach too. Without them, for a Stand that is not melee and for a skill with its own range nothing changes. The remote
	 * control of a holder-reach Stand is its own (owner, 2026-11-07): its strikes there are not held either.
	 */
	public static boolean withinMeleeLimits(StandEntity stand, Entity entity) {
		LivingEntity user = stand.getUser();
		if (user == null || user.level() != stand.level() || !isReachingAttack(LivingComponentAction.getCurEntityAction(stand))) {
			return true;
		}
		Group group = group(stand);
		boolean remoteControl = stand.isManuallyControlled();
		if (!group.isMelee() || remoteControl && !group.usesStandRange()) {
			return true;
		}
		Distances distances = distances(stand, user, remoteControl, StandUserSize.of(stand).reachScale());
		if (!distances.bounded()) {
			return true;
		}
		double reach = distances.reachedMax() + LIMIT_TOLERANCE;
		return userDistance(user, entity) <= reach && (!remoteControl || stand.distanceTo(user) <= reach);
	}

	/** Whether the entity a reaching attack aimed at has left its max reach or its user's sight, alive. */
	public static boolean leftReach(StandEntity stand, Entity struck) {
		LivingEntity user = stand.getUser();
		Entity body = TargetContacts.owner(struck);
		if (user == null || !body.isAlive() || !reachesOut(stand)) {
			return false;
		}
		double reach = maxReach(stand, user, false);
		if (!body.isMultipartEntity()) {
			return userDistance(user, struck) > reach || !userSees(user, struck);
		}
		// A visible but distant part cannot supply sight for another part hidden behind a wall.
		if (body.isPickable() && userDistance(user, body) <= reach && userSees(user, body)) {
			return false;
		}
		var parts = body.getParts();
		if (parts != null) {
			for (var part : parts) {
				if (part != null && part.getParent() == body && part.level() == user.level()
						&& part.isAlive() && part.isPickable() && userDistance(user, part) <= reach && userSees(user, part)) {
					return false;
				}
			}
		}
		return true;
	}

	/**
	 * The share of its damage and knockback a strike of the Stand's current action deals to the entity. Under remote control
	 * with the server's strict melee distance or melee reach limit, a reaching attack is as strong as the farther of the
	 * Stand and the entity from its user allows (coordinator's reading, 2026-12-17); the Stand's own weakening
	 * ({@link #remoteStrengthFactor}) already took its share, so this is the rest of it, and may give some back.
	 */
	public static float strikeFactor(StandEntity stand, Entity target) {
		LivingEntity user = stand.getUser();
		if (user == null) {
			return 1F;
		}
		if (reachesOut(stand)) {
			return strikeStrength(stand, user, userDistance(user, target), false);
		}
		if (!stand.isManuallyControlled() || !stand.usesDistanceStrengthDecay() || !isCloseRange(stand)
				|| !isReachingAttack(LivingComponentAction.getCurEntityAction(stand)) || stand.rangeEfficiency <= 0) {
			return 1F;
		}
		Distances distances = distances(stand, user, true, StandUserSize.of(stand).reachScale());
		if (!distances.bounded()) {
			return 1F;
		}
		double farther = Math.max(stand.distanceTo(user), userDistance(user, target));
		return (float) (distances.strength(farther) / stand.rangeEfficiency);
	}

	/**
	 * The share of its strength a melee strike of the Stand has at the distance from its user, in normal play or under
	 * remote control: the strict melee distance's when the server has it on for the Stand, else the margin's.
	 */
	public static float strikeStrength(StandEntity stand, LivingEntity user, double distance, boolean remoteControl) {
		return distances(stand, user, remoteControl, StandUserSize.of(stand).reachScale()).strength(distance);
	}

	/**
	 * The forward offset of a reaching attack's Stand for its target entity: as 1.16's offsetToTarget measured, in front
	 * of the entity, when the action reaches out to it and from the attack's own offset the Stand would stop more than
	 * its reach less a block short of that place at normal size. Otherwise the attack keeps its own offset.
	 * @deprecated Use the overload with the attack's minimum and maximum offsets to clamp in relative units.
	 */
	@Deprecated
	public static double flyOutOffset(StandEntity stand, Entity target, double offsetToTarget, double frontOffset) {
		return flyOutOffset(stand, target, offsetToTarget, frontOffset, frontOffset);
	}

	/** The input is the world distance to the target's near edge less the original one-block gap. */
	public static double flyOutOffset(StandEntity stand, Entity target, double offsetToTarget, double minOffset, double maxOffset) {
		LivingEntity user = stand.getUser();
		if (user == null) {
			return Mth.clamp(offsetToTarget, minOffset, maxOffset);
		}
		// The synced offset is relative. StandOffsetFromUser applies the horizontal scale when placing the Stand.
		double horizontalScale = stand.offsetFromUser.horizontalScale(user);
		if (!reachesOut(stand)) {
			return Mth.clamp(offsetToTarget / horizontalScale, minOffset, maxOffset);
		}
		double reachScale = StandUserSize.of(stand).reachScale();
		double worldOffset = offsetToTarget + (1.0D - reachScale);
		double frontOffset = Mth.clamp(worldOffset / horizontalScale, minOffset, maxOffset);
		double reach = stand.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE);
		if (worldOffset - frontOffset * horizontalScale <= reach - reachScale) {
			return frontOffset;
		}
		double maxReach = maxReach(stand, user, false, reachScale);
		return inSightAndReach(stand, user, target, maxReach) ? Math.min(worldOffset, maxReach) / horizontalScale : frontOffset;
	}

	/** Whether a reaching attack whose Stand would stand at the forward offset flies out to the entity instead. */
	public static boolean fliesOutTo(StandEntity stand, Entity target, double frontOffset) {
		LivingEntity user = stand.getUser();
		if (user == null) {
			return false;
		}
		double offsetToTarget = new Vec3(target.getX() - user.getX(), 0, target.getZ() - user.getZ()).length()
				- (1.0 + target.getBoundingBox().getXsize() / 2.0);
		return flyOutOffset(stand, target, offsetToTarget, frontOffset, frontOffset) > frontOffset;
	}

	/** The blocks a Stand flies in a tick to strike and back: ten times its movement speed, 1 + speed / 2 (The World 9). */
	public static double flightSpeed(StandEntity stand) {
		return Math.max(stand.getAttributeValue(Attributes.MOVEMENT_SPEED) * 10, 0.5);
	}

	/** How far from its user a Stand that reaches out counts as away: past its offsets of 1.16 and its idle place. */
	public static double awayDistance(StandEntity stand) {
		LivingEntity user = stand.getUser();
		double reachScale = StandUserSize.of(stand).reachScale();
		double idle = user != null ? stand.offsetFromUser.idleDistance(user) : stand.offsetFromUser.idleOffset.length();
		return Math.max(AWAY_DISTANCE * reachScale, idle + reachScale);
	}

	/** Whether a Stand that reaches out and follows its user is away from it to strike, or not back yet. */
	public static boolean isAwayToStrike(StandEntity stand) {
		LivingEntity user = stand.getUser();
		if (user == null || !usesMeleeReach(stand) || !stand.isFollowingUser() || stand.isArmsOnlyMode()) {
			return false;
		}
		double away = awayDistance(stand);
		return stand.distanceToSqr(user) > away * away;
	}

	/**
	 * The share of its strength a Stand under remote control has at its distance from its user, for all it does
	 * (StandEntity#getStandEfficiency: its precision and speed too). The strict melee distance leaves it alone: it weighs
	 * only the melee strikes ({@link #strikeFactor}).
	 */
	public static float remoteStrengthFactor(StandEntity stand, LivingEntity user) {
		return distances(stand, user, true, StandUserSize.of(stand).reachScale(), false).strength(stand.distanceTo(user));
	}
}
