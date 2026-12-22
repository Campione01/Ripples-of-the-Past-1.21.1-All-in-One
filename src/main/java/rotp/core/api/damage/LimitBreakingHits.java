package rotp.core.api.damage;

import java.util.Objects;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.Npc;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.entity.TargetContacts;
import rotp.core.api.fate.FateLedger;
import rotp.core.api.stand.StandSlots;
import rotp.core.core.JojoMod;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** The lifetime of a single outgoing hit, including a part forwarding it to its body. */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class LimitBreakingHits {
	private static final ThreadLocal<Hit> CURRENT = new ThreadLocal<>();
	private static final ThreadLocal<Sight> STAND_ATTACK = new ThreadLocal<>();
	private static final StackWalker CALLERS = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);
	private static final TagKey<EntityType<?>> BOSSES = TagKey.create(Registries.ENTITY_TYPE, ResourceLocation.parse("c:bosses"));
	private static final TagKey<EntityType<?>> OWN_RULES = TagKey.create(Registries.ENTITY_TYPE, JojoMod.resLoc("keeps_own_damage_rules"));
	private static final TagKey<EntityType<?>> ONE_KIND_OF_BLOW = TagKey.create(Registries.ENTITY_TYPE, JojoMod.resLoc("takes_one_kind_of_blow"));
	private static volatile Predicate<DamageSource> legacyRecovery = source -> false;

	private LimitBreakingHits() {}

	/** Implemented by the transient history on living entities. Queried on mobs only. */
	public interface CombatHistory {
		/** How long a living attacker's blow keeps a creature in a fight, by the creature's own tick count. */
		int FIGHT_TICKS = 200;

		boolean jojo_ripples$fighting();

		/** Whether this attacker (see {@link #attackerId}) landed a blow on the creature within {@link #FIGHT_TICKS}. */
		boolean jojo_ripples$struckLatelyBy(UUID attacker);

		/** The scene between two forms. The creature's own refusals hold in it, as they do at rest. */
		default boolean jojo_ripples$changingPhase() { return false; }

		/** Whether a finishing blow now would skip a form that only starts once this one is worn down. */
		default boolean jojo_ripples$phaseToCome() { return false; }
	}

	/** A source with an independently credited attacker or fixed damage, including offline damage. */
	public interface Attribution {
		UUID attackerId();
		String attackerName();
		@Nullable LivingEntity attacker();
		float intended(float supplied);
	}

	/** Implemented on LivingEntity to invoke its implementation past a creature override. */
	public interface BaseDamage {
		boolean jojo_ripples$baseHurt(DamageSource source, float amount);
		boolean jojo_ripples$baseInvulnerable(DamageSource source);
	}

	/** Keep the existing amount guarantee for an add-on's own damage types on ordinary single bodies. */
	public static void registerLegacyRecovery(Predicate<DamageSource> matches) {
		legacyRecovery = legacyRecovery.or(matches);
	}

	public static boolean hurt(Entity contact, DamageSource source, float amount) {
		return hurt(contact, source, amount, () -> contact.hurt(source, amount));
	}

	/** The cooldown helper also carries elemental and indirect damage unrelated to melee. */
	public static boolean throughCooldown(Entity contact, DamageSource source, float amount) {
		if (source.is(DefencePiercing.DAMAGE_CAPS) || source.is(DamageTypes.PLAYER_ATTACK)
				|| source.is(DamageTypes.MOB_ATTACK) || source.is(DamageTypes.MOB_ATTACK_NO_AGGRO)) {
			return hurt(contact, source, amount);
		}
		return withStandVisibility(source, () -> contact.hurt(source, amount));
	}

	/** Scope a hit or its immunity check without changing the attack's cooldown or damage rules.
	 * A projectile stays the direct entity. Its Stand is the causing entity. */
	public static boolean withStandVisibility(DamageSource source, BooleanSupplier original) {
		Sight outer = STAND_ATTACK.get();
		boolean stand = source.getDirectEntity() instanceof StandEntity || source.getEntity() instanceof StandEntity;
		if (stand ? outer != null && outer.source == source && !outer.taken : outer == null) return original.getAsBoolean();
		STAND_ATTACK.set(stand ? new Sight(source) : null);
		try {
			return original.getAsBoolean();
		}
		finally {
			if (outer == null) STAND_ATTACK.remove();
			else STAND_ATTACK.set(outer);
		}
	}

	/** {@code LivingEntity.hurt} itself, and the end of the window: a creature that asks about its attacker once the hit is
	 * taken, to choose a target, finds the Stand as hidden as on its next tick. */
	public static boolean takeHit(DamageSource source, BooleanSupplier original) {
		return withStandVisibility(source, () -> {
			Sight sight = STAND_ATTACK.get();
			if (sight == null) return original.getAsBoolean();
			sight.bodies++;
			try {
				return original.getAsBoolean();
			}
			finally {
				// A blow passed on to another body with the same source does not end the first one.
				sight.taken = --sight.bodies == 0;
			}
		});
	}

	private static final class Sight {
		final DamageSource source;
		int bodies;
		boolean taken;

		Sight(DamageSource source) {
			this.source = source;
		}
	}

	/** The linked user only while this particular Stand deals or causes the current hit. */
	@Nullable
	public static LivingEntity attackingUser(StandEntity stand) {
		Sight sight = STAND_ATTACK.get();
		if (sight == null || sight.taken
				|| sight.source.getDirectEntity() != stand && sight.source.getEntity() != stand) return null;
		return stand.getUser();
	}

	/** Null means the Stand keeps its ordinary visibility. This does not change its render or tracking flags. */
	@Nullable
	public static Boolean attackVisibility(StandEntity stand, boolean asEnemy) {
		LivingEntity user = attackingUser(stand);
		if (user == null) return null;
		// Vanilla canBeSeenByAnyone checks life and spectator state, but not invisibility.
		boolean seen = !user.isInvisible() && (asEnemy ? user.canBeSeenAsEnemy() : user.canBeSeenByAnyone());
		Hit hit = CURRENT.get();
		if (!seen && hit != null && hit.source == STAND_ATTACK.get().source) hit.hiddenAttacker = true;
		return seen;
	}

	public static boolean hurt(Entity contact, DamageSource source, float amount, BooleanSupplier original) {
		if (!(contact.level() instanceof ServerLevel level)) return original.getAsBoolean();
		if (FateLedger.isApplying() || FateLedger.isFate(source) || !DefencePiercing.piercesDamageCaps(source)) {
			return withStandVisibility(source, original);
		}
		Hit outer = CURRENT.get();
		if (outer != null && outer.source == source && outer.contact == contact) return original.getAsBoolean();
		return land(new Hit(contact, source, amount, level, outer, false), original);
	}

	/**
	 * Deals a death that a fate has settled and nobody has dealt yet. A fate's damage passes every refusal by itself, so
	 * the creature's own answers count here as for any other hit of this class: a blow that gets in only past them leaves
	 * one health, and a form that is still to come does come. On the server.
	 *
	 * @param amount the blow in health points, more than the creature has
	 * @return whether the creature lives on by an answer of its own; false also when the blow did not land
	 */
	public static boolean settledDeath(Mob body, DamageSource source, float amount) {
		Hit hit = new Hit(body, source, amount, (ServerLevel) body.level(), CURRENT.get(), true);
		land(hit, () -> body.hurt(source, amount));
		return hit.landed && body.isAlive();
	}

	private static boolean land(Hit hit, BooleanSupplier original) {
		Hit outer = hit.parent;
		DamageSource source = hit.source;
		CURRENT.set(hit);
		try {
			boolean accepted = withStandVisibility(source, original);
			// A creature that rejected an unseen attacker did not impose a damage cap.
			if (!accepted && hit.before != null && !hit.hiddenAttacker && !hit.entered && hit.before.unchanged(hit.body)) {
				hit.retry = hit.letIn = true;
				return withStandVisibility(source, () -> ((BaseDamage) hit.body).jojo_ripples$baseHurt(source, hit.cap(hit.amount)));
			}
			return accepted;
		}
		finally {
			if (outer == null) CURRENT.remove();
			else CURRENT.set(outer);
		}
	}

	private static boolean ourMod(String namespace) {
		return JojoMod.MOD_ID.equals(namespace) || ModList.get().getModContainerById(namespace)
				.map(mod -> mod.getModInfo().getDependencies().stream().anyMatch(dep -> JojoMod.MOD_ID.equals(dep.getModId())))
				.orElse(false);
	}

	/** Identify a server hit for integrations with client-relayed limbs. The shooter alone is insufficient. */
	public static boolean isStandModHit(DamageSource source) {
		Hit hit = CURRENT.get();
		if (hit != null && hit.source == source) return true;
		if (source.typeHolder().unwrapKey().map(key -> ourMod(key.location().getNamespace())).orElse(false)) return true;
		Entity direct = source.getDirectEntity();
		return direct != null && ourMod(EntityType.getKey(direct.getType()).getNamespace());
	}

	/** Who struck the blow: the credited attacker, the shooter, or the user behind a Stand. Null for a blow nobody struck. */
	@Nullable
	public static UUID attackerId(DamageSource source) {
		if (source instanceof Attribution credit) return credit.attackerId();
		LivingEntity origin = CreatureBonds.attackOrigin(source);
		return origin != null ? origin.getUUID() : null;
	}

	/** A creature may fight more than one attacker, but it has a single target. */
	private static boolean joinedTheFight(Mob body, LivingEntity attacker, UUID id) {
		CombatHistory history = (CombatHistory) body;
		if (!history.jojo_ripples$struckLatelyBy(id) || !history.jojo_ripples$fighting() || CreatureBonds.isBonded(body)) return false;
		// Being struck does not make a peaceful creature a fighter. One that could strike back, but never may at this
		// attacker (in Creative), has no target to show for it.
		return body.getTarget() != null
				|| !attacker.canBeSeenAsEnemy() && body.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE);
	}

	private static boolean qualifies(Mob body, DamageSource source, ServerLevel level) {
		// StandEntity extends LivingEntity, outside the Mob hierarchy.
		boolean neutral = !(body instanceof Enemy) && !body.getType().is(BOSSES);
		if (body instanceof Npc && neutral) return false;
		// Some bosses also trade, or talk first. Outside a fight they keep every rule of their own.
		if ((body instanceof Npc || body instanceof Merchant) && !((CombatHistory) body).jojo_ripples$fighting()) return false;
		if (body.getType().is(OWN_RULES) || ourMod(EntityType.getKey(body.getType()).getNamespace())) return false;
		Attribution credit = source instanceof Attribution custom ? custom : null;
		LivingEntity attacker = credit != null ? credit.attacker() : CreatureBonds.attackOrigin(source);
		UUID id = attackerId(source);
		if (neutral && (attacker == null || body.getTarget() != attacker && !joinedTheFight(body, attacker, id))) return false;
		if (attacker != null && (body == attacker || body.isAlliedTo(attacker) || attacker.isAlliedTo(body)
				|| CreatureBonds.isFriendlyFire(attacker, body))) return false;
		if (id != null && (id.equals(body.getUUID()) || CreatureBonds.isBondedTo(body, id)
				|| body instanceof OwnableEntity pet && id.equals(pet.getOwnerUUID()))) return false;
		if (credit != null && attacker == null && credit.attackerName() != null) {
			var team = level.getScoreboard().getPlayersTeam(credit.attackerName());
			if (team != null && team.isAlliedTo(body.getTeam())) return false;
		}
		PlayerPower power = PlayerPower.get(body);
		return !StandSlots.holdsAnyStand(body) && (power == null || !power.hasPower());
	}

	/** Down to its last health a creature may play a scene, and its own refusals hold. One that takes a single kind of blow
	 * refuses the others as long as it lives, and has no such scene. Asked on the server. */
	public static boolean inLastScene(Mob body) {
		return body.getHealth() <= 1 && !body.getType().is(ONE_KIND_OF_BLOW);
	}

	private static final class Hit {
		final Entity contact;
		final LivingEntity body;
		final DamageSource source;
		final float amount;
		final boolean eligible;
		final boolean fighting;
		/** See {@link #settledDeath}: the source carries the tag, but for the fate and not for the blow it stands for. */
		final boolean settled;
		/** The whole of a settled death has reached the body: if that lives on, it does so by itself. */
		boolean landed;
		boolean retry;
		/** Our help let this blow in: the lent tag, an overruled refusal or a second landing. It may not kill. */
		boolean letIn;
		/** The creature itself held the blow back for its next form. */
		boolean ownFloor;
		final boolean preserveScene;
		final Snapshot before;
		final Hit parent;
		boolean entered;
		boolean hiddenAttacker;
		boolean decided;
		float landing;
		int masked;

		Hit(Entity contact, DamageSource source, float amount, ServerLevel level, Hit parent, boolean settled) {
			this.contact = contact;
			this.parent = parent;
			this.settled = settled;
			this.body = TargetContacts.owner(contact) instanceof LivingEntity living ? living : null;
			this.source = source;
			this.amount = source instanceof Attribution credit ? credit.intended(amount) : amount;
			preserveScene = body instanceof Mob mob && inLastScene(mob);
			eligible = settled || !preserveScene && body instanceof Mob mob && qualifies(mob, source, level);
			fighting = settled || eligible && ((CombatHistory) body).jojo_ripples$fighting();
			before = fighting && body == contact ? new Snapshot(body) : null;
		}

		/** One health stays, so that a change of form goes on and a blow the creature accepts itself ends it. */
		float cap(float value) {
			// Whoever takes a single kind of blow would accept no other to end it.
			if (!letIn || !retry && body.getType().is(ONE_KIND_OF_BLOW)) return value;
			float whole = body.getHealth() + body.getAbsorptionAmount();
			// Some forms only start from the sliver the creature leaves itself.
			return ownFloor && value < whole ? value : Math.min(value, Math.max(0, whole - 1));
		}
	}

	private record Snapshot(float health, float absorption, Vec3 position, boolean invulnerable, Object[] data) {
		Snapshot(LivingEntity body) {
			this(body.getHealth(), body.getAbsorptionAmount(), body.position(), body.isInvulnerable(), copy(body.getEntityData()));
		}

		private static Object[] copy(SynchedEntityData data) {
			Object[] values = new Object[data.itemsById.length];
			for (int i = 0; i < values.length; i++) values[i] = data.itemsById[i].value().value();
			return values;
		}

		boolean unchanged(LivingEntity body) {
			if (!body.isAlive() || body.getHealth() != health || body.getAbsorptionAmount() != absorption
					|| body.isInvulnerable() != invulnerable || !position.equals(body.position())) return false;
			var items = body.getEntityData().itemsById;
			for (int i = 0; i < data.length; i++) {
				Object now = items[i].getValue();
				if (data[i] instanceof ItemStack a && now instanceof ItemStack b) {
					if (!ItemStack.matches(a, b)) return false;
				}
				else if (!Objects.deepEquals(data[i], now)) return false;
			}
			return true;
		}
	}

	/** Only the creature's own query can see the extra answer, never another event subscriber.
	 * Source subclasses may delegate to DamageSource.is before returning their answer. */
	public static boolean creatureBypass(DamageSource source) {
		Hit hit = CURRENT.get();
		if (hit == null || hit.source != source || !hit.fighting || hit.entered || hit.masked != 0) return false;
		boolean lent = CALLERS.walk(frames -> frames.map(StackWalker.StackFrame::getDeclaringClass)
				.dropWhile(type -> type == LimitBreakingHits.class || DamageSource.class.isAssignableFrom(type))
				.findFirst().filter(type -> Mob.class.isAssignableFrom(type) && type.isInstance(hit.body)).isPresent());
		if (lent) markLetIn(hit);
		return lent;
	}

	/** A source that carries the tag itself needs no help of ours, and still kills. */
	private static void markLetIn(Hit hit) {
		if (!hit.letIn) hit.letIn = hit.settled || !baseCheck(hit.source, () -> hit.source.is(DamageTypeTags.BYPASSES_INVULNERABILITY));
	}

	/** Vanilla's own refusals hold. Those of the creature ({@code own}) give way while it fights. */
	public static boolean refuses(LivingEntity body, DamageSource source, BooleanSupplier own) {
		if (!breaksRefusal(body, source)) return own.getAsBoolean();
		if (((BaseDamage) body).jojo_ripples$baseInvulnerable(source)) return true;
		Hit hit = CURRENT.get();
		if (hit.settled ? refusesSettled(hit, own) : own.getAsBoolean()) markLetIn(hit);
		return false;
	}

	/** The tag of a settled death silences those who ask for it here, vanilla's flag included. So the question itself counts
	 * ({@link #creatureBypass}), and the flag is asked for by hand. */
	private static boolean refusesSettled(Hit hit, BooleanSupplier own) {
		hit.entered = false;
		try {
			return own.getAsBoolean() || hit.body.isInvulnerable() && !hit.source.isCreativePlayer();
		}
		finally {
			hit.entered = true;
		}
	}

	public static boolean baseCheck(DamageSource source, BooleanSupplier original) {
		Hit hit = CURRENT.get();
		if (hit == null || hit.source != source || hit.entered) return original.getAsBoolean();
		hit.masked++;
		try {
			return original.getAsBoolean();
		}
		finally {
			hit.masked--;
		}
	}

	public static void enteredLiving(DamageSource source) {
		// A transfer using this same source can arrive on another body, even inside a nested dispatch.
		for (Hit hit = CURRENT.get(); hit != null; hit = hit.parent) {
			if (hit.source == source) hit.entered = true;
		}
	}

	public static boolean active(LivingEntity body, DamageSource source) {
		Hit hit = CURRENT.get();
		return hit != null && hit.eligible && hit.body == body && hit.source == source;
	}

	public static boolean breaksRefusal(LivingEntity body, DamageSource source) {
		return active(body, source) && CURRENT.get().fighting;
	}

	/** The native incoming amount is the value AFTER a part or creature override. Restore just once. */
	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void incoming(LivingIncomingDamageEvent event) {
		Hit hit = CURRENT.get();
		if (hit == null || hit.decided || hit.body != event.getEntity() || hit.source != event.getSource()) return;
		if (hit.preserveScene || !hit.eligible && !(hit.contact == hit.body && legacyRecovery.test(hit.source))) return;
		float incoming = event.getAmount();
		float health = hit.body.getHealth() + hit.body.getAbsorptionAmount();
		// Either the creature keeps a sliver of health for its next form, or this very hit has just brought that form out.
		boolean reborn = hit.before != null && hit.body.getHealth() > hit.before.health();
		hit.ownFloor = hit.eligible && !hit.retry && hit.amount >= health && incoming < health && (health - incoming <= 1 || reborn);
		boolean nonlethal = hit.source instanceof DamageSourceModified modified && modified.jojo_ripples$isNonLethal();
		hit.decided = true;
		float whole = hit.ownFloor || nonlethal ? incoming : Math.max(incoming, hit.amount);
		// The armour is still to come, so any other blow that was let in is held back after it.
		hit.landing = hit.retry ? hit.cap(whole) : whole;
		if (hit.landing > incoming) event.setAmount(hit.landing);
	}

	// An amplifier after Incoming (including the victim's scale) must not turn a blow that was let in into a kill.
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void capLetIn(LivingDamageEvent.Pre event) {
		Hit hit = CURRENT.get();
		if (hit == null || hit.body != event.getEntity() || hit.source != event.getSource()) return;
		float blow = event.getNewDamage();
		hit.landed = hit.settled && (hit.retry || hit.ownFloor || blow >= hit.body.getHealth() + hit.body.getAbsorptionAmount());
		if (hit.letIn) event.setNewDamage(hit.cap(blow));
	}

	// A death that another listener takes back is no answer of the creature's own.
	@SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
	public static void takenBack(LivingDeathEvent event) {
		Hit hit = CURRENT.get();
		if (event.isCanceled() && hit != null && hit.body == event.getEntity() && hit.source == event.getSource()) hit.landed = false;
	}

	/** For damage types that restore their own amount in later handlers. */
	public static float landing(LivingEntity body, DamageSource source, float fallback) {
		Hit hit = CURRENT.get();
		return active(body, source) && hit.decided ? hit.cap(hit.landing) : fallback;
	}

	/** For a creature that books its own health after the damage events, where it is not told the source. */
	public static boolean breaksBooking(LivingEntity body) {
		var hits = body.damageContainers;
		return !hits.isEmpty() && breaksRefusal(body, hits.peek().getSource());
	}

	/** The health such a creature books: what the hit leaves, unless its own rules take more. */
	public static float booked(LivingEntity body, float left, float own) {
		if (!breaksBooking(body)) return own;
		// Compared by hand: Math.min would book a NaN.
		return Math.max(left < own ? left : own, ((CombatHistory) body).jojo_ripples$phaseToCome() ? 1 : 0);
	}
}
