package rotp.core.api.stand;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.core.JojoMod;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.subsystems.nullification.StandNullificationAnswers;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;

/**
 * A Stand nullification: an ability that returns the running Stand abilities of others to zero, Gold Experience
 * Requiem's Disabler (能力無效化). Its ability runs it with {@link #post} on the server, once at the press, after its cost
 * is paid. Not cancelable: the press has happened.
 *
 * <p>{@link #post} keeps this order, which is the contract:</p>
 * <ol>
 * <li>The core ends every unprotected time stop of another user whose chunks meet the range, as an interrupted stop
 * ends (TimeStopLifecycleEvent.RemovalReason.INTERRUPTED): its cooldown and its training come, the early-end refund
 * does not (owner Q5). A Stand's time-stop behavior policy may protect its stops.</li>
 * <li>{@link Time} is posted, for the time answers: time erases and skips, accelerations, slowed or quickened fields,
 * marks that a rewind would return to.</li>
 * <li>{@link Others} is posted, for every other answer.</li>
 * <li>The core gives its generic answers. It ends the Stand effects of every other user whose affected thing is in range
 * (StandPower#userStandEffects, through each effect's own stop(); StandEffectInstance#endsOnNullification keeps a finished
 * result), releases their possessions, puppet controls and grabs, and discards their projectiles and owner-bound entities
 * (every DamagingEntity, whose own remove() lets go of what it holds; the types in the entity type tag
 * jojo_ripples:nullification_exempt, those of the non-Stand powers, stay). It answers the core's own Stands, then clears
 * every status effect of the players in range but the caster's, and the beneficial ones of the hostile creatures in range
 * (owner decisions 1 and 3). Owners of protected time stops keep their time-stop movement effect. A creature the core
 * lets go of high in the air gets Slow Falling to land.</li>
 * </ol>
 *
 * <p>An add-on answers by subscribing to the phase its states belong to, on the game bus, and ending each state of its
 * own by the end path its keys or its user's death take, when the state</p>
 * <ul>
 * <li>affects something in range ({@link #isInRange}): the position of the affected thing (the creature that carries the
 * bomb, the planted entity, the marked block), its creator's only when the thing has none (owner Q1). The range is the box
 * of half-size {@link #getRadius} around {@link #getCentre} ({@link #getRegion}, for Level#getEntitiesOfClass), the box
 * the Disabler's nine-second block covers;</li>
 * <li>is not the caster's ({@link #isCastersOwn}, {@link #isCaster(UUID)}): every other user's state ends, friend or not
 * (owner Q7). The caster's own power is never touched, nor the lifeforms he made. Neither is that of a Stand user who has
 * the whole Saint's Corpse, for whom the same questions answer yes;</li>
 * <li>lasts only because a Stand keeps it up: a finished result that stands on its own stays, such as an Angelo Rock or
 * Whitesnake's discs; a conversion a Stand keeps up turns back, such as Scary Monsters' dinosaurs and Silver Chariot
 * Requiem's soul swap (owner decision 2). Non-Stand powers stay (Hamon, vampirism, Pillar Men, Spin but its Senescence:
 * owner Q8), and so do world objects that keep no owner (Q9).</li>
 * </ul>
 * <p>Whatever a running state of another user is, it ends: a mode that acts on the world, a disguise, Love Train, a
 * personal buff or defence (owner decision 1). An add-on's answers run before the core's generic ones: it ends its own
 * possessions, projectiles and Stand effects by its own paths first, and whatever it leaves the core ends generically.
 * It removes its own status effects from creatures that are not players; the players' go in the core's clear, which an
 * add-on whose effect must not end plainly (its end kills, or must give something back) answers first. For the same
 * reason an answer that lets a creature go in the air asks the core to see it land ({@link #protectLanding}) instead of
 * giving it Slow Falling itself.</p>
 *
 * <p>{@link #postStandTarget} posts only {@link Others}. In this mode the affected body is one exact living entity,
 * and states owned by either that entity or the caster are protected. An answer concerning shared state releases only
 * the target's participation. Use {@link #getTarget()} or {@link #isInRange(Entity)} to confirm the affected body, and
 * use ownership and attachment links to resolve other objects that affect it.
 * For {@link #postStandHarm}, answers must leave effects that help the selected body when {@link #sparesHelp()} is true.</p>
 */
public abstract class StandNullificationEvent extends Event {
	public static final TagKey<MobEffect> CONTACT_STAND_CONTROL = TagKey.create(Registries.MOB_EFFECT,
			JojoMod.resLoc("stand_inflicted_control"));

	private final LivingEntity caster;
	private final ServerLevel level;
	private final Vec3 centre;
	private final double radius;
	private final AABB region;
	private final ResourceLocation source;
	@Nullable private final Contact contact;
	private final Set<LivingEntity> landings;

	private record Contact(List<LivingEntity> bodies, List<AABB> regions, AABB bounds, @Nullable LivingEntity target,
			boolean sparesHelp) {}

	protected StandNullificationEvent(LivingEntity caster, ServerLevel level, Vec3 centre, double radius,
			ResourceLocation source) {
		this(caster, level, centre, radius, source, new LinkedHashSet<>());
	}

	private StandNullificationEvent(LivingEntity caster, ServerLevel level, Vec3 centre, double radius,
			ResourceLocation source, Set<LivingEntity> landings) {
		this(caster, level, centre, radius, source, landings, null);
	}

	private StandNullificationEvent(LivingEntity caster, ServerLevel level, ResourceLocation source,
			Set<LivingEntity> landings, Contact contact) {
		this(caster, level, contact.bounds().getCenter(), Math.max(contact.bounds().getXsize(),
				Math.max(contact.bounds().getYsize(), contact.bounds().getZsize())) / 2.0D, source, landings, contact);
	}

	private StandNullificationEvent(LivingEntity caster, ServerLevel level, Vec3 centre, double radius,
			ResourceLocation source, Set<LivingEntity> landings, @Nullable Contact contact) {
		this.landings = landings;
		this.contact = contact;
		this.caster = Objects.requireNonNull(caster, "caster");
		this.level = Objects.requireNonNull(level, "level");
		this.centre = Objects.requireNonNull(centre, "centre");
		if (!(radius >= 0.0D) || Double.isInfinite(radius)) {
			throw new IllegalArgumentException("A Stand nullification's radius must be finite and not negative: " + radius);
		}
		this.radius = radius;
		this.region = contact != null ? contact.bounds() : new AABB(centre.x - radius, centre.y - radius, centre.z - radius,
				centre.x + radius, centre.y + radius, centre.z + radius);
		this.source = Objects.requireNonNull(source, "source");
	}

	/**
	 * Runs a nullification by the caster, in his level, over the box of half-size radius around centre, in the order the
	 * class describes; source is the ability, e.g. geraddon:disabler. An answer that throws is logged, and the answers
	 * after it still run.
	 *
	 * @throws IllegalArgumentException for a caster who is not in a server level, or a radius that is negative or not
	 *         finite
	 */
	public static void post(LivingEntity caster, Vec3 centre, double radius, ResourceLocation source) {
		if (!(caster.level() instanceof ServerLevel level)) {
			throw new IllegalArgumentException("A Stand nullification runs on the server: " + caster);
		}
		Set<LivingEntity> landings = new LinkedHashSet<>();
		Time time = new Time(caster, level, centre, radius, source, landings);
		StandNullificationAnswers.endTimeStops(time);
		postGuarded(time);
		Others others = new Others(caster, level, centre, radius, source, landings);
		postGuarded(others);
		StandNullificationAnswers.answerOthers(others);
	}

	/**
	 * Posts contact negation for the holder and the supplied live bodies in the same level. Posts {@link Others}
	 * followed by {@link PlayerPowers}, then clears core effects on those bodies.
	 */
	public static void postContact(LivingEntity holder, Collection<? extends LivingEntity> bodies, ResourceLocation source) {
		if (!(holder.level() instanceof ServerLevel level)) {
			throw new IllegalArgumentException("Stand contact nullification runs on the server: " + holder);
		}
		if (!holder.isAlive()) {
			return;
		}
		Set<LivingEntity> included = new LinkedHashSet<>();
		included.add(holder);
		for (LivingEntity body : bodies) {
			if (body.level() == level && body.isAlive()) {
				included.add(body);
			}
		}
		List<AABB> regions = included.stream().map(Entity::getBoundingBox).toList();
		Contact contact = new Contact(List.copyOf(included), regions, regions.stream().reduce(AABB::minmax).orElseThrow(), null, false);
		Set<LivingEntity> landings = new LinkedHashSet<>();
		Others others = new Others(holder, level, source, landings, contact);
		postGuarded(others);
		postGuarded(new PlayerPowers(holder, level, source, landings, contact));
		StandNullificationAnswers.answerContact(others);
	}

	/** Ends ongoing external Stand effects on a single living entity in the caster's server level. */
	public static void postStandTarget(LivingEntity caster, LivingEntity target, ResourceLocation source) {
		postTarget(caster, target, source, false);
	}

	/**
	 * Ends external Stand harm on one living body while preserving help. Like {@link #postStandTarget}, posts only
	 * {@link Others} in the caster's server level. All arguments are required. The source identifies the ability.
	 */
	public static void postStandHarm(LivingEntity caster, LivingEntity target, ResourceLocation source) {
		postTarget(caster, target, source, true);
	}

	private static void postTarget(LivingEntity caster, LivingEntity target, ResourceLocation source, boolean sparesHelp) {
		if (!(caster.level() instanceof ServerLevel level)) {
			throw new IllegalArgumentException("Stand target nullification runs on the server: " + caster);
		}
		if (!caster.isAlive() || !target.isAlive() || target.level() != level) {
			return;
		}
		AABB bounds = target.getBoundingBox();
		Contact contact = new Contact(List.of(target), List.of(bounds), bounds, target, sparesHelp);
		Others others = new Others(caster, level, source, new LinkedHashSet<>(), contact);
		postGuarded(others);
		StandNullificationAnswers.answerTarget(others);
	}

	// A failed listener must not prevent the later phases and the core's answers.
	private static void postGuarded(StandNullificationEvent event) {
		try {
			NeoForge.EVENT_BUS.post(event);
		}
		catch (RuntimeException e) {
			JojoMod.LOGGER.error("An answer to the {} phase of a Stand nullification by {} threw; the rest goes on",
					event.getClass().getSimpleName(), event.getCaster(), e);
		}
	}

	/** Who nullifies: the user of the ability. */
	public LivingEntity getCaster() {
		return caster;
	}

	public ServerLevel getLevel() {
		return level;
	}

	/** The centre of the ordinary range or of the contact bounds. */
	public Vec3 getCentre() {
		return centre;
	}

	/** The half-size of the ordinary range or the largest half-size of the contact bounds, in blocks. */
	public double getRadius() {
		return radius;
	}

	/** The ordinary range or the broad-phase contact bounds. For contact, use {@link #isInRange(Entity)} to filter. */
	public AABB getRegion() {
		return region;
	}

	/** The exact range boxes, captured when the nullification was posted. */
	public List<AABB> getRegions() {
		return contact != null ? contact.regions() : List.of(region);
	}

	public boolean isContact() {
		return contact != null;
	}

	/** Whether this post addresses one exact body and only external Stand effects. */
	public boolean isTargetMode() {
		return getTarget() != null;
	}

	/** True only for a server post through {@link #postStandHarm}. Leave what helps the affected body in place. */
	public boolean sparesHelp() {
		return contact != null && contact.sparesHelp();
	}

	/** The sole affected body in target mode. */
	@Nullable
	public LivingEntity getTarget() {
		return contact != null ? contact.target() : null;
	}

	/** The affected bodies for contact negation, empty for ordinary nullification. */
	public List<LivingEntity> getContactBodies() {
		return contact != null ? contact.bodies() : List.of();
	}

	/** The ability that nullifies, e.g. geraddon:disabler. */
	public ResourceLocation getSource() {
		return source;
	}

	/** Checks identity in target mode and box intersection in the other modes. */
	public boolean isInRange(@Nullable Entity entity) {
		if (entity == null || entity.level() != level) {
			return false;
		}
		if (isTargetMode()) {
			return entity == getTarget();
		}
		AABB entityBox = entity.getBoundingBox();
		return contact != null ? contact.regions().stream().anyMatch(entityBox::intersects) : entityBox.intersects(region);
	}

	/** Whether a position of this level is in the range. Target mode requires an entity identity. */
	public boolean isInRange(Vec3 position) {
		if (isTargetMode()) {
			return false;
		}
		return contact != null ? contact.regions().stream().anyMatch(box -> box.contains(position)) : region.contains(position);
	}

	/** Whether a block of this level is in the range, by its centre. */
	public boolean isInRange(BlockPos pos) {
		return isInRange(Vec3.atCenterOf(pos));
	}

	/**
	 * Whether the entity's states are not touched: the caster, the protected owner in target mode, and a Stand user who has
	 * the whole Saint's Corpse ({@link SaintCorpseHolders}), but not when touching the caster's body ends what reaches it
	 * ({@link #postContact}).
	 */
	public boolean isCaster(@Nullable Entity entity) {
		return entity == caster || (entity != null && (entity == getTarget()
				|| sparesCorpseHolders() && SaintCorpseHolders.isStandUserWithAll(entity)));
	}

	/** Whether the id denotes a protected owner. */
	public boolean isCaster(@Nullable UUID entityId) {
		return isProtectedOwner(entityId);
	}

	/** The same as {@link #isCaster(Entity)} for a state that keeps only its owner's id. */
	public boolean isProtectedOwner(@Nullable UUID ownerId) {
		LivingEntity target = getTarget();
		return ownerId != null && (ownerId.equals(caster.getUUID()) || (target != null && ownerId.equals(target.getUUID()))
				|| sparesCorpseHolders() && SaintCorpseHolders.isStandUserWithAll(level.getServer(), ownerId));
	}

	// On contact their Stand works on; it only does not get at the body it touched.
	private boolean sparesCorpseHolders() {
		return !isContact() || isTargetMode();
	}

	/**
	 * Whether the entity is a protected user, their Stand, or a projectile or other traceable entity they own
	 * ({@link #standUserOf}).
	 */
	public boolean isCastersOwn(@Nullable Entity entity) {
		return isCaster(entity) || isCaster(standUserOf(entity));
	}

	/**
	 * Whose power an entity is: a living entity's own, a Stand's user's (the Stand's own when it has no user), the owner's
	 * of a projectile or of another traceable entity, followed to the living one; null when it leads to none.
	 */
	@Nullable
	public static LivingEntity standUserOf(@Nullable Entity entity) {
		Entity at = entity;
		for (int step = 0; at != null && step < 8; step++) {
			if (at instanceof LivingEntity living) {
				return StandUtil.getStandUser(living);
			}
			at = at instanceof TraceableEntity traceable ? traceable.getOwner() : null;
		}
		return null;
	}

	/**
	 * For an answer that lets a creature go in the air (a hold, a field or a ride it ended): after the status clear, which
	 * would take away a Slow Falling given now, the core resets the creature's fall and, when more than 3 blocks of air
	 * wait under it, gives it Slow Falling to land.
	 */
	public void protectLanding(LivingEntity entity) {
		Objects.requireNonNull(entity, "entity");
		if (!isTargetMode() || entity == getTarget()) {
			landings.add(entity);
		}
	}

	/** The creatures whose landing the answers so far asked the core to protect. */
	@ApiStatus.Internal
	public Set<LivingEntity> getLandingsToProtect() {
		return Collections.unmodifiableSet(landings);
	}

	/** The time answers, posted first, after the core's time-stop interruptions. */
	public static final class Time extends StandNullificationEvent {
		public Time(LivingEntity caster, ServerLevel level, Vec3 centre, double radius, ResourceLocation source) {
			super(caster, level, centre, radius, source);
		}

		private Time(LivingEntity caster, ServerLevel level, Vec3 centre, double radius, ResourceLocation source,
				Set<LivingEntity> landings) {
			super(caster, level, centre, radius, source, landings);
		}
	}

	/** Every other Stand answer, posted after {@link Time} for an ordinary nullification and first for contact. */
	public static final class Others extends StandNullificationEvent {
		public Others(LivingEntity caster, ServerLevel level, Vec3 centre, double radius, ResourceLocation source) {
			super(caster, level, centre, radius, source);
		}

		private Others(LivingEntity caster, ServerLevel level, Vec3 centre, double radius, ResourceLocation source,
				Set<LivingEntity> landings) {
			super(caster, level, centre, radius, source, landings);
		}

		private Others(LivingEntity caster, ServerLevel level, ResourceLocation source, Set<LivingEntity> landings, Contact contact) {
			super(caster, level, source, landings, contact);
		}
	}

	/** Non-Stand powers' answers on contact, after {@link Others}. */
	public static final class PlayerPowers extends StandNullificationEvent {
		private PlayerPowers(LivingEntity caster, ServerLevel level, ResourceLocation source, Set<LivingEntity> landings, Contact contact) {
			super(caster, level, source, landings, contact);
		}
	}
}
