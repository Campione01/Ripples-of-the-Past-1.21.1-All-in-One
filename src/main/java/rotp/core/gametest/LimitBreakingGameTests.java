package rotp.core.gametest;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.npc.Npc;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.entity.PartEntity;
import net.neoforged.neoforge.event.entity.EntityInvulnerabilityCheckEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.creature.Bond;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.CreatureDisguise;
import rotp.core.api.damage.DefencePiercing;
import rotp.core.api.damage.LimitBreakingHits;
import rotp.core.api.fate.ApplyRequest;
import rotp.core.api.fate.FateCause;
import rotp.core.api.fate.FateLedger;
import rotp.core.api.fate.Ledger;
import rotp.core.api.fate.SettledNode;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.core.RipplesMixinConfigPlugin;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.subsystems.fate.FateRuntime;
import rotp.core.subsystems.mobcontrol.MobControlState;
import rotp.core.subsystems.scale.EntityBodyScaleApplier;
import rotp.core.util.functions.DamageUtil;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LimitBreakingGameTests {
	private static final String BATCH = "limit_break";
	private static final float HIT = 8;

	private LimitBreakingGameTests() {}

	// Only these unspawned test attackers qualify. No production entity or other test acquires the rule.
	private static final class Holder extends Cow {
		private Entity ally;

		static {
			DefencePiercing.registerAttackerRule(JojoMod.resLoc("gametest_limit_break"),
					(attacker, source, defence) -> attacker instanceof Holder && defence == DefencePiercing.Defence.DAMAGE_CAPS);
		}

		Holder(Level level) {
			super(EntityType.COW, level);
		}

		DamageSource hit() {
			return damageSources().mobAttack(this);
		}

		// Do not let vanilla's team or the core's bond lookup also answer for this direction.
		@Override public boolean isAlliedTo(Entity other) { return other == ally; }
	}

	private enum Rule {
		PLAIN, CAP, PHASE, CUT, DOUBLE, REFUSE, INVULNERABLE, REBIRTH, SHIELD, BLINK, HEALTH, ABSORB, CHECK_BASE
	}

	private static class Subject extends Cow {
		Rule rule;
		int calls;
		boolean early, after, inside, baseInvulnerable, nextPhase, changing;
		Runnable during;

		Subject(Level level, Rule rule) {
			super(EntityType.COW, level);
			this.rule = rule;
			getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
			setHealth(100);
		}

		@Override
		public boolean hurt(DamageSource source, float amount) {
			calls++;
			// A creature of the INVULNERABLE rule never asks for the tag. Its isInvulnerableTo alone refuses.
			early = rule != Rule.INVULNERABLE && source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
			if (during != null) during.run();
			switch (rule) {
			case CAP -> { if (!early) amount = 2; }
			case PHASE -> { if (!early) return false; }
			case CUT -> amount /= 4;
			case DOUBLE -> amount *= 2;
			case REFUSE -> { return false; }
			case REBIRTH -> { if (!nextPhase && amount >= getHealth()) amount = getHealth() - 0.001F; }
			case SHIELD -> { setArrowCount(getArrowCount() - 1); return false; }
			case BLINK -> { setPos(position().add(3, 0, 0)); return false; }
			case HEALTH -> { setHealth(getHealth() - 1); return false; }
			case ABSORB -> { setAbsorptionAmount(getAbsorptionAmount() - 1); return false; }
			case CHECK_BASE -> baseInvulnerable = super.isInvulnerableTo(source);
			default -> {}
			}
			boolean landed = super.hurt(source, amount);
			after = source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
			if (rule == Rule.REBIRTH && !nextPhase && isAlive() && getHealth() <= 0.01F) {
				nextPhase = true;
				setHealth(100);
			}
			return landed;
		}

		@Override
		protected void actuallyHurt(DamageSource source, float amount) {
			inside = source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
			super.actuallyHurt(source, amount);
		}

		@Override
		public boolean isInvulnerableTo(DamageSource source) {
			return rule == Rule.INVULNERABLE || super.isInvulnerableTo(source);
		}

		// The question an adapter for another mod's boss answers.
		public boolean jojo_ripples$changingPhase() { return changing; }
	}

	private static class Boss extends Subject implements Enemy {
		Boss(Level level, Rule rule) {
			super(level, rule);
			// Fight someone other than the attacker: Enemy and "has a target" are independent conditions.
			setTarget(new Cow(EntityType.COW, level));
		}

		@Override public boolean isAlliedTo(Entity other) { return false; }
	}

	/** Refuses everything while it changes. Its own script ends the change, unless its death is being held back by then. */
	private static final class Changing extends Boss {
		private final float nextHealth;
		boolean lastForm;

		Changing(Level level, Rule rule, float nextHealth) {
			super(level, rule);
			this.nextHealth = nextHealth;
		}

		void script() {
			if (getHealth() <= 0.1F) return;
			lastForm = true;
			rule = Rule.PLAIN;
			setHealth(Math.max(getHealth(), nextHealth));
		}

		@Override
		public void die(DamageSource source) {
			if (lastForm) super.die(source);
			else setHealth(0.1F);
		}
	}

	/** Takes a quarter of a hit, as the CUT rule does, but could strike back, which a cow cannot. */
	private static final class Beast extends PathfinderMob {
		Beast(Level level) { super(EntityType.POLAR_BEAR, level); }
		@Override public boolean hurt(DamageSource source, float amount) { return super.hurt(source, amount / 4); }
	}

	private static final class Limb extends PartEntity<Subject> {
		private final boolean refuses;

		Limb(Subject owner, boolean refuses) {
			super(owner);
			this.refuses = refuses;
		}

		@Override public boolean hurt(DamageSource source, float amount) {
			return !refuses && getParent().hurt(source, amount / 8);
		}
		@Override protected void defineSynchedData(SynchedEntityData.Builder data) {}
		@Override protected void readAdditionalSaveData(CompoundTag tag) {}
		@Override protected void addAdditionalSaveData(CompoundTag tag) {}
	}

	private static float loss(Entity target, DamageSource source) {
		LivingEntity body = (LivingEntity) (target instanceof Limb part ? part.getParent() : target);
		float before = body.getHealth();
		DamageUtil.hurtThroughInvulTicks(target, source, HIT);
		return before - body.getHealth();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void limitBreakOrdinaryStand(GameTestHelper helper) {
		var level = helper.getLevel();
		var user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		try {
			Vec3 origin = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
			user.moveTo(origin);
			helper.assertTrue(level.addFreshEntity(user), "Cannot place Stand user");
			var power = PowerClass.STAND.attachGet(user);
			var type = ModStands.STAR_PLATINUM.get();
			helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).applied()
					&& type.summon(user, power), "Cannot summon Star Platinum");
			var stand = power.getSummonedStandEntity();
			stand.summonLockTicks = 0;
			stand.gradualSummonWeaknessTicks = 0;
			for (Rule rule : new Rule[]{ Rule.CAP, Rule.PHASE, Rule.CUT, Rule.REFUSE, Rule.INVULNERABLE, Rule.PLAIN }) {
				Boss body = new Boss(level, rule);
				body.setPos(origin.add(0, 0, 1));
				boolean part = rule == Rule.PLAIN;
				Entity target = part ? new Limb(body, false) : body;
				var source = new DamageSource(DamageUtil.type(level, ModDamageTypes.STAND_ATTACK), stand);
				stand.hurtWithStandAttack(target, source, HIT);
				float expected = switch (rule) {
					case CAP, CUT -> 2;
					case PLAIN -> 1;
					default -> 0;
				};
				helper.assertTrue(100 - body.getHealth() == expected && !body.early && body.calls == 1,
						"Star Platinum changed " + rule + " damage to " + (100 - body.getHealth()));
			}
		}
		finally {
			GameTestPlayers.discardAfterFailedSetup(user);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void limitBreakTagWindow(GameTestHelper helper) {
		var level = helper.getLevel();
		var source = new Holder(level).hit();
		for (Rule rule : new Rule[]{ Rule.CAP, Rule.PHASE }) {
			Boss boss = new Boss(level, rule);
			float lost = loss(boss, source);
			helper.assertTrue(boss.early && !boss.inside && !boss.after && lost == HIT && boss.calls == 1
					&& !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY), "Wrong tag lifetime for " + rule);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void limitBreakBaseChecks(GameTestHelper helper) {
		var level = helper.getLevel();
		var source = new Holder(level).hit();
		// Separate targetability from the flag under test: vanilla normally couples them.
		Boss boss = new Boss(level, Rule.CHECK_BASE) {
			@Override public boolean canBeSeenAsEnemy() { return true; }
		};
		boss.setInvulnerable(true);
		int[] checks = { 0 };
		Consumer<EntityInvulnerabilityCheckEvent> inspect = event -> {
			if (event.getEntity() != boss || event.getSource() != source) return;
			checks[0]++;
			helper.assertTrue(!event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)
					&& event.isInvulnerable(), "The base flag or event saw the creature's temporary bypass");
		};
		NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, EntityInvulnerabilityCheckEvent.class, inspect);
		try {
			helper.assertTrue(loss(new Boss(level, Rule.INVULNERABLE), source) == HIT, "An override vetoed the attack");
			helper.assertTrue(loss(boss, source) == 0 && boss.baseInvulnerable && checks[0] >= 2 && boss.early,
					"The base flag must hold even when the override checks it before super.hurt");
		}
		finally {
			NeoForge.EVENT_BUS.unregister(inspect);
		}
		helper.assertTrue(loss(new Boss(level, Rule.INVULNERABLE), source) == HIT,
				"One of the base checks still used the creature's invulnerability override");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void limitBreakLanding(GameTestHelper helper) {
		var level = helper.getLevel();
		var holder = new Holder(level);
		var source = holder.hit();
		helper.assertTrue(loss(new Boss(level, Rule.CUT), source) == HIT, "The silent cut stuck");
		helper.assertTrue(loss(new Limb(new Boss(level, Rule.PLAIN), false), source) == HIT, "The part kept its armour");
		helper.assertTrue(loss(new Boss(level, Rule.DOUBLE), source) == HIT * 2, "An amplified hit was cut");
		var nonlethal = holder.hit();
		((DamageSourceModified) nonlethal).jojo_ripples$setNonLethal(true);
		helper.assertTrue(loss(new Boss(level, Rule.CUT), nonlethal) == 2, "A non-lethal hit was raised");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void limitBreakPhaseFloor(GameTestHelper helper) {
		var level = helper.getLevel();
		var source = new Holder(level).hit();
		Boss boss = new Boss(level, Rule.REBIRTH);
		boss.setHealth(6);
		DamageUtil.hurtThroughInvulTicks(boss, source, HIT);
		helper.assertTrue(boss.nextPhase && boss.isAlive() && boss.getHealth() == 100,
				"The creature did not survive its 0.001 HP transition");
		helper.assertTrue(loss(boss, source) == HIT, "The next phase was still protected");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void limitBreakRefusal(GameTestHelper helper) {
		var level = helper.getLevel();
		var source = new Holder(level).hit();
		Boss boss = new Boss(level, Rule.REFUSE);
		helper.assertTrue(loss(boss, source) == HIT && boss.calls == 1, "Plain refusal did not land exactly once");
		var handled = new Boss(level, Rule.PLAIN) {
			@Override public boolean hurt(DamageSource hit, float amount) { return true; }
		};
		helper.assertTrue(loss(handled, source) == 0, "Retried an accepted hit");
		Boss scene = new Boss(level, Rule.REFUSE);
		scene.setHealth(1);
		helper.assertTrue(loss(scene, source) == 0 && !scene.early, "Rebirth scene lost its refusal");
		Boss parent = new Boss(level, Rule.PLAIN);
		helper.assertTrue(loss(new Limb(parent, true), source) == 0 && parent.calls == 0, "Retried a refused part");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void limitBreakSpentShield(GameTestHelper helper) {
		var level = helper.getLevel();
		var source = new Holder(level).hit();
		Boss shield = new Boss(level, Rule.SHIELD);
		shield.setArrowCount(2);
		helper.assertTrue(loss(shield, source) == 0 && shield.getArrowCount() == 1, "Synced shield spent, body also hit");
		Boss blink = new Boss(level, Rule.BLINK);
		Vec3 before = blink.position();
		helper.assertTrue(loss(blink, source) == 0 && blink.position().distanceToSqr(before) == 9, "Retried a teleport");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void limitBreakBodyGuards(GameTestHelper helper) {
		var level = helper.getLevel();
		var source = new Holder(level).hit();
		Boss spent = new Boss(level, Rule.ABSORB);
		spent.getAttribute(Attributes.MAX_ABSORPTION).setBaseValue(4);
		spent.setAbsorptionAmount(4);
		helper.assertTrue(loss(spent, source) == 0 && spent.getAbsorptionAmount() == 3, "Spent absorption was retried");
		helper.assertTrue(loss(new Boss(level, Rule.HEALTH), source) == 1, "A self-paid hit was retried");
		Boss receiver = new Boss(level, Rule.PLAIN);
		receiver.setInvulnerable(true);
		Boss sender = new Boss(level, Rule.REFUSE);
		sender.during = () -> receiver.hurt(source, HIT);
		helper.assertTrue(loss(sender, source) == 0 && receiver.calls == 1 && receiver.getHealth() == 100,
				"Refused transfer returned to the first body");
		Boss cancelled = new Boss(level, Rule.PLAIN);
		Consumer<LivingIncomingDamageEvent> veto = event -> {
			if (event.getEntity() == cancelled) event.setCanceled(true);
		};
		NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, LivingIncomingDamageEvent.class, veto);
		try {
			helper.assertTrue(loss(cancelled, source) == 0 && cancelled.calls == 1, "Retried cancelled incoming damage");
		}
		finally {
			NeoForge.EVENT_BUS.unregister(veto);
		}
		helper.succeed();
	}

	private static final class Citizen extends Subject implements Npc {
		Citizen(Level level) { super(level, Rule.REFUSE); }
	}

	private static final class EnemyCitizen extends Boss implements Npc {
		EnemyCitizen(Level level, Rule rule) { super(level, rule); }
	}

	// Exercise just the common tag, without Enemy or targeting the attacker.
	private static final class Tagged extends PathfinderMob {
		Tagged(Level level) {
			super(EntityType.WITHER, level);
			setTarget(new Cow(EntityType.COW, level));
		}
		@Override public boolean hurt(DamageSource hit, float amount) { return false; }
	}

	private static final class Summon extends Boss implements OwnableEntity {
		private final java.util.UUID owner;
		Summon(Holder user) {
			super(user.level(), Rule.REFUSE);
			owner = user.getUUID();
		}
		@Override public java.util.UUID getOwnerUUID() { return owner; }
	}

	private static final class Pet extends Wolf implements Enemy {
		Pet(Holder user) {
			super(EntityType.WOLF, user.level());
			setTame(true, true);
			setOwnerUUID(user.getUUID());
			setTarget(new Cow(EntityType.COW, user.level()));
		}
		@Override public boolean hurt(DamageSource source, float amount) { return false; }
	}

	/** A shop that never opens. The stand-ins for the traders of other mods use it as well. */
	public interface Shop extends Merchant {
		@Override default void setTradingPlayer(Player player) {}
		@Override default Player getTradingPlayer() { return null; }
		@Override default MerchantOffers getOffers() { return new MerchantOffers(); }
		@Override default void overrideOffers(MerchantOffers offers) {}
		@Override default void notifyTrade(MerchantOffer offer) {}
		@Override default void notifyTradeUpdated(ItemStack item) {}
		@Override default int getVillagerXp() { return 0; }
		@Override default void overrideXp(int xp) {}
		@Override default boolean showProgressBar() { return false; }
		@Override default SoundEvent getNotifyTradeSound() { return SoundEvents.VILLAGER_YES; }
		@Override default boolean isClientSide() { return false; }
	}

	private static final class Trader extends Subject implements Shop {
		Trader(Level level, Rule rule) { super(level, rule); }
	}

	private static final class EnemyTrader extends Boss implements Shop {
		EnemyTrader(Level level, Rule rule) { super(level, rule); }
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void limitBreakExclusions(GameTestHelper helper) {
		var level = helper.getLevel();
		var attacker = new Holder(level);
		var source = attacker.hit();
		var peaceful = new Subject(level, Rule.REFUSE);
		peaceful.setTarget(new Cow(EntityType.COW, level));
		var tagged = new Tagged(level);
		helper.assertTrue(loss(tagged, source) > 0, "Missed a boss identified by its type tag alone");
		var ally = new Boss(level, Rule.REFUSE) {
			@Override public boolean isAlliedTo(Entity other) { return other == attacker; }
		};
		var powered = new Boss(level, Rule.REFUSE);
		PowerClass.PLAYER_POWER.attachGet(powered).setPowerType(ModPlayerPowers.HAMON.get());
		var standUser = new Boss(level, Rule.REFUSE);
		helper.assertTrue(StandPowerTransitions.insert(PowerClass.STAND.attachGet(standUser),
				new StandInstance(ModStands.STAR_PLATINUM.get())).applied(), "Missing test Stand");
		var citizen = new Citizen(level);
		citizen.setTarget(attacker);
		var trader = new Trader(level, Rule.REFUSE);
		trader.setTarget(new Cow(EntityType.COW, level));
		for (Subject protectedMob : new Subject[]{ peaceful, citizen, trader, new Trader(level, Rule.REFUSE), ally, powered, standUser }) {
			helper.assertTrue(loss(protectedMob, source) == 0 && !protectedMob.early,
					"Refusal lost for " + protectedMob.getClass().getName());
		}
		var summon = new Summon(attacker);
		// Keep its native ownership independent of the bond provider (e.g. a temporary bond).
		bind(summon, peaceful);
		var bonded = new Boss(level, Rule.REFUSE);
		bind(bonded, attacker);
		helper.assertTrue(loss(new Pet(attacker), source) == 0 && loss(summon, source) == 0 && !summon.early
				&& loss(bonded, source) == 0 && !bonded.early, "The attacker's pet, summon or bonded creature was exposed");
		peaceful.setTarget(attacker);
		helper.assertTrue(peaceful.getTarget() == attacker && loss(peaceful, source) == HIT, "An active opponent escaped");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void limitBreakFightingTraders(GameTestHelper helper) {
		var level = helper.getLevel();
		var attacker = new Holder(level);
		var source = attacker.hit();
		for (Rule rule : new Rule[]{ Rule.CAP, Rule.PHASE, Rule.CUT, Rule.REFUSE, Rule.INVULNERABLE }) {
			for (Boss boss : new Boss[]{ new EnemyTrader(level, rule), new EnemyCitizen(level, rule) }) {
				float lost = loss(boss, source);
				helper.assertTrue(lost == HIT, boss.getClass().getSimpleName() + " in a fight kept " + rule + ", lost " + lost);
			}
		}
		var trader = new Trader(level, Rule.CUT);
		trader.setTarget(attacker);
		helper.assertTrue(trader.getTarget() == attacker && loss(trader, source) == HIT, "A trader fighting the attacker kept its cut");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void limitBreakTradersAtPeace(GameTestHelper helper) {
		var level = helper.getLevel();
		var source = new Holder(level).hit();
		for (Rule rule : new Rule[]{ Rule.PHASE, Rule.REFUSE, Rule.INVULNERABLE, Rule.CUT }) {
			for (Subject idle : new Subject[]{ new EnemyTrader(level, rule), new EnemyCitizen(level, rule), new Trader(level, rule) }) {
				idle.setTarget(null);
				float lost = loss(idle, source);
				helper.assertTrue(lost == (rule == Rule.CUT ? HIT / 4 : 0) && !idle.early,
						idle.getClass().getSimpleName() + " at peace lost its " + rule + ", lost " + lost);
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void limitBreakChangingPhase(GameTestHelper helper) {
		var level = helper.getLevel();
		var source = new Holder(level).hit();
		for (Rule rule : new Rule[]{ Rule.PHASE, Rule.REFUSE, Rule.INVULNERABLE }) {
			Boss boss = new Boss(level, rule);
			boss.changing = true;
			helper.assertTrue(loss(boss, source) == 0 && !boss.early, "A hit landed while the form changed, " + rule);
			boss.changing = false;
			helper.assertTrue(loss(boss, source) == HIT, "The next form kept " + rule);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void limitBreakNewFormOutlivesItsBlow(GameTestHelper helper) {
		var level = helper.getLevel();
		var source = new Holder(level).hit();
		for (float form : new float[]{ HIT, 20 }) {
			Boss boss = new Boss(level, Rule.CUT);
			boss.setHealth(5);
			boss.during = () -> boss.setHealth(form);
			DamageUtil.hurtThroughInvulTicks(boss, source, HIT);
			helper.assertTrue(boss.getHealth() == (form == HIT ? HIT - HIT / 4 : 20 - HIT),
					"A form of " + form + " health was left with " + boss.getHealth());
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void limitBreakSleepingAndDialogue(GameTestHelper helper) {
		var level = helper.getLevel();
		var source = new Holder(level).hit();
		Boss sleeper = new Boss(level, Rule.PHASE);
		sleeper.setTarget(null);
		helper.assertTrue(loss(sleeper, source) == 0 && !sleeper.early, "Sleeping boss lost its wake-up condition");
		sleeper.setTarget(new Cow(EntityType.COW, level));
		helper.assertTrue(loss(sleeper, source) == HIT && sleeper.early, "Awake boss kept its phase barrier");
		Boss waiting = new Boss(level, Rule.REFUSE);
		waiting.setTarget(null);
		helper.assertTrue(loss(waiting, source) == 0, "S4 skipped the dialogue");
		waiting.setTarget(new Cow(EntityType.COW, level));
		helper.assertTrue(loss(waiting, source) == HIT, "S4 did not start when the dialogue ended");
		Boss immune = new Boss(level, Rule.INVULNERABLE);
		immune.setTarget(null);
		helper.assertTrue(loss(immune, source) == 0, "S2 woke an idle boss");
		Boss idle = new Boss(level, Rule.CUT);
		idle.setTarget(null);
		helper.assertTrue(loss(idle, source) == HIT && !idle.early, "S3 must restore accepted damage even before combat");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void limitBreakSleepingWithTarget(GameTestHelper helper) {
		var level = helper.getLevel();
		var source = new Holder(level).hit();
		var sleeper = new Boss(level, Rule.PHASE) {
			boolean awake;
			@Override public boolean canBeSeenAsEnemy() { return awake; }
		};
		LivingEntity foe = sleeper.getTarget();
		helper.assertTrue(foe != null && !sleeper.canBeSeenAsEnemy(), "The sleeping boss needs a pending target");
		helper.assertTrue(loss(sleeper, source) == 0 && !sleeper.early, "A pending target woke the sleeping boss");
		sleeper.awake = true;
		helper.assertTrue(sleeper.getTarget() == foe && loss(sleeper, source) == HIT && sleeper.early,
				"The same boss still refused the hit after waking");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void limitBreakRecentHurt(GameTestHelper helper) {
		var level = helper.getLevel();
		var source = new Holder(level).hit();
		var foe = new Cow(EntityType.COW, level);
		for (int age : new int[]{ 200, 201 }) {
			Boss boss = new Boss(level, Rule.PLAIN);
			boss.setTarget(null);
			boss.tickCount = 10;
			helper.assertTrue(loss(boss, level.damageSources().mobAttack(foe)) == HIT, "Missing initial ordinary hit");
			boss.rule = Rule.REFUSE;
			boss.tickCount += age;
			helper.assertTrue(boss.getTarget() == null && loss(boss, source) == (age == 200 ? HIT : 0),
					"Wrong combat window " + age + " ticks after an ordinary hit");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void limitBreakSpawningWither(GameTestHelper helper) {
		var level = helper.getLevel();
		var source = new Holder(level).hit();
		var wither = new WitherBoss(EntityType.WITHER, level);
		wither.makeInvulnerable();
		helper.assertTrue(wither.getTarget() == null && wither.getInvulnerableTicks() > 0
				&& loss(wither, source) > 0, "Wither spawn barrier required an attack target");
		wither.setHealth(5);
		helper.assertTrue(loss(wither, source) == 4, "A blow through the spawn barrier left " + wither.getHealth() + " health");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void limitBreakScene(GameTestHelper helper) {
		var level = helper.getLevel();
		var source = new Holder(level).hit();
		Boss boss = new Boss(level, Rule.PLAIN);
		boss.setHealth(HIT + 1);
		helper.assertTrue(loss(boss, level.damageSources().generic()) == HIT && boss.getHealth() == 1,
				"An ordinary hit must open the scene");
		boss.setHealth(40);
		for (Rule rule : new Rule[]{Rule.PHASE, Rule.INVULNERABLE, Rule.REFUSE}) {
			boss.rule = rule;
			helper.assertTrue(loss(boss, source) == 0 && !boss.early, "Rising health exposed the scene to " + rule);
		}
		boss.rule = Rule.PLAIN;
		helper.assertTrue(loss(boss, source) == HIT && !boss.early, "The creature's first accepted hit must end the scene");
		boss.rule = Rule.REFUSE;
		helper.assertTrue(loss(boss, source) == HIT && boss.early, "Scene outlived the first accepted hit");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void limitBreakLethalRefusal(GameTestHelper helper) {
		var level = helper.getLevel();
		var source = new Holder(level).hit();
		Boss boss = new Boss(level, Rule.REFUSE);
		boss.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1))));
		boss.setHealth(5);
		helper.assertTrue(loss(boss, source) == 4 && boss.getHealth() == 1 && boss.isAlive(),
				"A refused finishing blow must leave one HP");
		boss.rule = Rule.PLAIN;
		helper.assertTrue(loss(boss, source) == 1 && !boss.isAlive() && !boss.early,
				"Only the creature's accepted finishing blow may kill");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void limitBreakChangingFormSurvives(GameTestHelper helper) {
		var level = helper.getLevel();
		var source = new Holder(level).hit();
		for (Rule rule : new Rule[]{ Rule.PHASE, Rule.INVULNERABLE }) {
			// The last form keeps the health of the one before, or brings its own.
			for (float nextHealth : new float[]{ 0, HIT }) {
				Changing boss = new Changing(level, rule, nextHealth);
				boss.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1))));
				boss.setHealth(5);
				helper.assertTrue(loss(boss, source) == 4 && boss.getHealth() == 1,
						"A blow through " + rule + " left " + boss.getHealth() + " health during the change");
				helper.assertTrue(loss(boss, source) == 0, "The next blow through " + rule + " landed during the change");
				boss.script();
				helper.assertTrue(boss.lastForm, "The last form never came, " + rule);
				loss(boss, source);
				helper.assertTrue(!boss.isAlive(), "The last form survived the next blow with " + boss.getHealth() + ", " + rule);
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void limitBreakLentTagNeverKills(GameTestHelper helper) {
		var level = helper.getLevel();
		var holder = new Holder(level);
		var origin = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
		Boss capped = new Boss(level, Rule.CAP);
		capped.setPos(origin);
		capped.setHealth(5);
		helper.assertTrue(loss(capped, holder.hit()) == 4 && capped.isAlive(), "The lent tag killed a boss that only caps");
		helper.assertTrue(loss(capped, level.damageSources().generic()) == 1 && !capped.isAlive(),
				"The next ordinary blow did not end that boss");
		var carrier = new DamageSource(DamageUtil.type(level, DamageTypes.GENERIC_KILL), holder);
		for (Rule rule : new Rule[]{ Rule.PHASE, Rule.INVULNERABLE }) {
			Boss boss = new Boss(level, rule);
			boss.setPos(origin);
			boss.setHealth(5);
			helper.assertTrue(LimitBreakingHits.hurt(boss, carrier, HIT) && !boss.isAlive(),
					"A source that carries the tag itself did not kill through " + rule);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void limitBreakLetInAfterArmour(GameTestHelper helper) {
		var level = helper.getLevel();
		var source = new Holder(level).hit();
		// Behind 20 armour a blow of 100 is one of 84.
		for (float health : new float[]{ 90, 50 }) {
			Boss boss = new Boss(level, Rule.PHASE);
			boss.getAttribute(Attributes.ARMOR).setBaseValue(20);
			boss.setHealth(health);
			DamageUtil.hurtThroughInvulTicks(boss, source, 100);
			helper.assertTrue(Math.abs(boss.getHealth() - Math.max(1, health - 84)) < 0.001F,
					"An armoured boss of " + health + " health was left with " + boss.getHealth());
		}
		Boss absorbing = new Boss(level, Rule.PHASE);
		absorbing.getAttribute(Attributes.MAX_ABSORPTION).setBaseValue(2);
		absorbing.setAbsorptionAmount(2);
		absorbing.setHealth(5);
		helper.assertTrue(loss(absorbing, source) == 4 && absorbing.getAbsorptionAmount() == 0,
				"Absorption changed what is left: " + absorbing.getHealth());
		Boss owner = new Boss(level, Rule.PHASE);
		owner.setHealth(5);
		helper.assertTrue(loss(new Limb(owner, false), source) == 4, "A blow on a limb left " + owner.getHealth() + " health");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void limitBreakRetryAfterAmplifier(GameTestHelper helper) {
		var level = helper.getLevel();
		var source = new Holder(level).hit();
		for (Rule rule : new Rule[]{ Rule.REFUSE, Rule.PHASE, Rule.INVULNERABLE }) {
			Boss boss = new Boss(level, rule);
			boss.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1))));
			boss.setHealth(5);
			int[] amplified = { 0 };
			Consumer<LivingDamageEvent.Pre> amplify = event -> {
				if (event.getEntity() == boss && event.getSource() == source) {
					amplified[0]++;
					event.setNewDamage(2 * event.getNewDamage());
				}
			};
			// Some of our add-ons restore their damage after every other handler.
			Consumer<LivingDamageEvent.Pre> restore = event -> {
				if (event.getEntity() == boss) event.setNewDamage(LimitBreakingHits.landing(boss, source, HIT));
			};
			NeoForge.EVENT_BUS.addListener(EventPriority.LOW, LivingDamageEvent.Pre.class, amplify);
			NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, LivingDamageEvent.Pre.class, restore);
			try {
				float lost = loss(boss, source);
				helper.assertTrue(amplified[0] == 1 && boss.calls == 1 && lost == 4 && boss.getHealth() == 1 && boss.isAlive(),
						"An amplified blow through " + rule + " must stop at one HP, lost " + lost + " HP in " + amplified[0] + " events");
			}
			finally {
				NeoForge.EVENT_BUS.unregister(amplify);
				NeoForge.EVENT_BUS.unregister(restore);
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void limitBreakCountsEveryAttacker(GameTestHelper helper) {
		var level = helper.getLevel();
		Holder first = new Holder(level);
		Holder second = new Holder(level);
		// Neither Enemy nor boss, and busy with somebody else.
		Subject creature = new Subject(level, Rule.CUT);
		creature.setTarget(new Cow(EntityType.COW, level));
		creature.tickCount = 10;
		for (float expected : new float[]{ HIT / 4, HIT }) {
			for (Holder attacker : new Holder[]{ first, second }) {
				float lost = loss(creature, attacker.hit());
				helper.assertTrue(lost == expected, "Expected a loss of " + expected + " to the "
						+ (attacker == first ? "first" : "second") + " attacker, got " + lost);
			}
		}
		creature.tickCount += LimitBreakingHits.CombatHistory.FIGHT_TICKS;
		helper.assertTrue(loss(creature, first.hit()) == HIT, "An attacker was forgotten too early");
		creature.tickCount++;
		helper.assertTrue(loss(creature, second.hit()) == HIT / 4, "An attacker who had stopped still counted");
		// As a player in Creative, whom no creature may target.
		Holder untouchable = new Holder(level);
		untouchable.setInvulnerable(true);
		Beast beast = new Beast(level);
		helper.assertTrue(loss(beast, untouchable.hit()) == HIT / 4 && loss(beast, untouchable.hit()) == HIT,
				"A creature kept its rules against somebody it can never target");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void limitBreakBlowsDoNotEndPeace(GameTestHelper helper) {
		var level = helper.getLevel();
		Holder visible = new Holder(level);
		Holder untouchable = new Holder(level);
		untouchable.setInvulnerable(true);
		for (Holder attacker : new Holder[]{ visible, untouchable }) {
			Subject pet = new Subject(level, Rule.CUT);
			pet.setTarget(new Cow(EntityType.COW, level));
			bind(pet, new Cow(EntityType.COW, level));
			for (Mob idle : new Mob[]{ new Subject(level, Rule.CUT), new Trader(level, Rule.CUT), pet, new Beast(level) }) {
				if (idle instanceof Beast && attacker == untouchable) continue;
				for (int blow = 1; blow <= 2; blow++) {
					float lost = loss(idle, attacker.hit());
					helper.assertTrue(lost == HIT / 4, idle.getClass().getSimpleName() + " lost " + lost + " to blow " + blow);
				}
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void limitBreakInvulnerableChange(GameTestHelper helper) {
		var level = helper.getLevel();
		Boss boss = new Boss(level, Rule.REFUSE) {
			@Override public boolean canBeSeenAsEnemy() { return true; }
		};
		// Lower the flag so a spurious second landing would really deal damage.
		boss.setInvulnerable(true);
		boss.during = () -> boss.setInvulnerable(false);
		helper.assertTrue(loss(boss, new Holder(level).hit()) == 0 && !boss.isInvulnerable(),
				"S4 retried a hit already used to lower the invulnerable flag");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void limitBreakMixinsNeedTheirMods(GameTestHelper helper) {
		var plugin = new RipplesMixinConfigPlugin();
		String caves = "com.github.alexmodguy.alexscaves.server.entity.";
		String confluence = "org.confluence.mod.common.entity.boss.";
		String youkai = "dev.xkmc.youkaishomecoming.content.entity.";
		String winefox = "com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.winefox.";
		for (String[] hook : new String[][] {
				{ "alexscaves", "AlexCavesPartMixin", caves + "util.ACMultipartEntity" },
				{ "alexscaves", "AlexCavesPartMixin", caves + "living.HullbreakerPartEntity" },
				{ "alexscaves", "AlexCavesPartMixin", caves + "living.MagnetronPartEntity" },
				{ "alexscaves", "AlexCavesPartMixin", caves + "living.SauropodPartEntity" },
				{ "alexscaves", "AlexCavesPartMixin", caves + "living.TremorzillaPartEntity" },
				{ "confluence", "ConfluenceBossMixin", confluence + "BaseBoss" },
				{ "confluence", "ConfluenceCultistCloneMixin", confluence + "LunaticCultistClone" },
				{ "confluence", "ConfluenceHillOfFleshMixin", confluence + "HillOfFlesh" },
				{ "youkaishomecoming", "YoukaiStandHitMixin", youkai + "foundation.DamageClampEntity" },
				{ "youkaishomecoming", "YoukaiCooldownMixin", youkai + "foundation.DamageClampEntity" },
				{ "youkaishomecoming", "YoukaiDamageClampMixin", youkai + "foundation.DamageClampEntity" },
				{ "youkaishomecoming", "YoukaiRumiaMixin", youkai + "characters.rumia.RumiaEntity" },
				{ "discerning_the_eldritch", "AscendedOneCapMixin", "net.acetheeldritchking.discerning_the_eldritch.events.ServerEvents" },
				{ "ghost_ship", "GhostShipCutMixin", "server.ghostship.GhostShipMod" },
				{ "ghost_ship", "GhostShipAnchorMixin", "server.ghostship.AnchorEntity" },
				{ "ghost_ship", "GhostShipAnchorMixin", "server.ghostship.ShipEntity" },
				{ "touhou_little_maid_spell", "WinefoxBossMixin", winefox + "MagicalWinefoxBossEntity" },
				{ "touhou_little_maid_spell", "WinefoxHealthMixin", winefox + "WinefoxBossHealthController" },
				{ "touhou_little_maid_spell", "WinefoxStandMixin", winefox + "MagicalWinefoxBossEntity" },
				{ "aether", "SunSpiritMixin", "com.aetherteam.aether.entity.monster.dungeon.boss.SunSpirit" } }) {
			boolean installed = ModList.get().isLoaded(hook[0]);
			helper.assertTrue(plugin.shouldApplyMixin(hook[2], "rotp.core.mixin.modcompat." + hook[1]) == installed,
					hook[1] + " on " + hook[2] + " does not follow " + hook[0] + ", installed: " + installed);
		}
		helper.succeed();
	}

	private static void bind(Mob creature, LivingEntity owner) {
		// Seed only this unspawned creature's cache. Do not register a provider for the whole server.
		var state = MobControlState.get(creature);
		state.bond = new Bond(owner.getUUID(), JojoMod.resLoc("limit_break_test"));
		state.bondDirty = false;
		state.bondCheckedAt = creature.level().getGameTime();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void limitBreakAllegiances(GameTestHelper helper) {
		var level = helper.getLevel();
		var attacker = new Holder(level);
		var source = attacker.hit();
		Boss friend = new Boss(level, Rule.REFUSE);
		attacker.ally = friend;
		helper.assertTrue(loss(friend, source) == 0 && !friend.early, "The attacker's one-way alliance was ignored");
		attacker.ally = null;
		bind(attacker, friend);
		helper.assertTrue(!attacker.isAlliedTo(friend) && !friend.isAlliedTo(attacker)
				&& CreatureBonds.isFriendlyFire(attacker, friend) && loss(friend, source) == 0 && !friend.early,
				"Friendly fire must be excluded before dispatch, not only at the incoming event");
		helper.succeed();
	}

	private static boolean unrelatedReader(DamageSource source) {
		return source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void limitBreakSourceScope(GameTestHelper helper) {
		var level = helper.getLevel();
		var holder = new Holder(level);
		var source = holder.hit();
		Boss boss = new Boss(level, Rule.PHASE);
		boss.during = () -> helper.assertTrue(!unrelatedReader(source), "A non-creature reader saw a synthetic bypass");
		helper.assertTrue(loss(boss, source) == HIT && boss.early, "The creature itself could not see its bypass");
		var fate = new DamageSource(DamageUtil.type(level, ModDamageTypes.FATE), holder);
		helper.assertTrue(loss(new Boss(level, Rule.REFUSE), fate) == 0, "Retried a fated death");
		boolean saved = FateRuntime.applying;
		try {
			FateRuntime.applying = true;
			helper.assertTrue(loss(new Boss(level, Rule.REFUSE), source) == 0, "Retried a hit while applying fate");
		}
		finally {
			FateRuntime.applying = saved;
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void limitBreakSettledDeath(GameTestHelper helper) {
		var level = helper.getLevel();
		Map<Mob, Float> left = new LinkedHashMap<>();
		for (Rule rule : new Rule[]{ Rule.PHASE, Rule.INVULNERABLE, Rule.REFUSE }) left.put(new Boss(level, rule), 1F);
		Beast flagged = new Beast(level);
		flagged.setInvulnerable(true);
		left.put(flagged, 1F);
		Warden digging = new Warden(EntityType.WARDEN, level);
		digging.setPose(Pose.DIGGING);
		left.put(digging, 1F);
		left.put(new Boss(level, Rule.REBIRTH), 100F);
		left.put(new Cow(EntityType.COW, level) {
			@Override public void die(DamageSource source) { setHealth(HIT); }
		}, HIT);
		// These have no answer of their own.
		left.put(new Beast(level), 0F);
		Cow saved = new Cow(EntityType.COW, level);
		left.put(saved, 0F);
		// This cause carries the tag itself.
		Boss erased = new Boss(level, Rule.PHASE);
		List<SettledNode> settled = new ArrayList<>();
		left.keySet().forEach(body -> settled.add(SettledNode.death(body.getUUID(), 2, null, false)));
		left.put(erased, 0F);
		settled.add(SettledNode.death(erased.getUUID(), 2, FateCause.ofDamageType(DamageTypes.GENERIC_KILL.location(), null), false));
		// This death has happened before.
		Boss dead = new Boss(level, Rule.PHASE);
		left.put(dead, 0F);

		int place = 0;
		for (Mob body : left.keySet()) {
			body.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1 + place % 3, 2, 1 + place++ / 3))));
			body.setNoAi(true);
			body.setNoGravity(true);
			helper.assertTrue(level.addFreshEntity(body), "Fixture: could not add " + body);
		}
		int[] deaths = { 0 };
		Consumer<LivingDeathEvent> save = event -> {
			if (event.getEntity() == saved && deaths[0]++ == 0) {
				event.setCanceled(true);
				saved.setHealth(5);
			}
		};
		NeoForge.EVENT_BUS.addListener(LivingDeathEvent.class, save);
		var id = JojoMod.resLoc("gametest_settled_death");
		var server = level.getServer();
		FateLedger.apply(server, FateLedger.settled(server, id, settled), ApplyRequest.plain()).orElseThrow();
		FateLedger.apply(server, Ledger.builder(id).death(dead.getUUID(), 2, null).build(), ApplyRequest.plain()).orElseThrow();
		helper.runAfterDelay(4, () -> {
			try {
				left.forEach((body, health) -> helper.assertTrue(health == 0 ? !body.isAlive() : body.getHealth() == health,
						body + " was left with " + body.getHealth() + " health, not " + health));
				helper.assertTrue(deaths[0] == 2, "The death that was taken back was not forced, deaths " + deaths[0]);
			}
			finally {
				NeoForge.EVENT_BUS.unregister(save);
				left.keySet().forEach(Entity::discard);
			}
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void limitBreakNested(GameTestHelper helper) {
		var level = helper.getLevel();
		var holder = new Holder(level);
		var first = holder.hit();
		var second = holder.hit();
		Boss outer = new Boss(level, Rule.CUT);
		Boss inner = new Boss(level, Rule.CUT);
		inner.during = () -> helper.assertTrue(!first.is(DamageTypeTags.BYPASSES_INVULNERABILITY),
				"Nested hit exposed its parent");
		outer.during = () -> helper.assertTrue(loss(inner, second) == HIT && inner.early
				&& !second.is(DamageTypeTags.BYPASSES_INVULNERABILITY), "Nested hit did not settle independently");
		helper.assertTrue(loss(outer, first) == HIT && outer.early && !first.is(DamageTypeTags.BYPASSES_INVULNERABILITY),
				"Lost the outer hit");
		var thrown = new IllegalStateException("Interrupted test hit");
		Boss fault = new Boss(level, Rule.REFUSE);
		fault.during = () -> { throw thrown; };
		try {
			loss(fault, first);
			helper.fail("Test creature's exception disappeared");
		}
		catch (IllegalStateException e) {
			if (e != thrown) throw e;
		}
		Boss direct = new Boss(level, Rule.CUT);
		direct.hurt(first, HIT);
		helper.assertTrue(!first.is(DamageTypeTags.BYPASSES_INVULNERABILITY) && !direct.early
				&& direct.getHealth() == 98, "Frame leaked after exception");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void limitBreakReaders(GameTestHelper helper) {
		var level = helper.getLevel();
		var source = new Holder(level).hit();
		Boss hidden = new Boss(level, Rule.PLAIN);
		var shell = EntityType.ARMOR_STAND.create(level);
		shell.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1))));
		helper.assertTrue(CreatureDisguise.hold(hidden, shell), "Could not disguise the creature");
		// Hiding clears the target. Restore combat so the reader is exercised within a hit frame.
		hidden.setTarget(new Cow(EntityType.COW, level));
		try {
			helper.assertTrue(loss(hidden, source) == 0 && hidden.early, "Disguise saw a bypass");
		}
		finally {
			CreatureDisguise.release(hidden);
			shell.discard();
		}
		Boss small = new Boss(level, Rule.PLAIN);
		small.getAttribute(Attributes.SCALE).setBaseValue(0.5);
		EntityBodyScaleApplier.tickLiving(small);
		helper.assertTrue(loss(small, source) == 2 * HIT, "Scale reader lost half-size damage multiplier");
		helper.succeed();
	}
}
