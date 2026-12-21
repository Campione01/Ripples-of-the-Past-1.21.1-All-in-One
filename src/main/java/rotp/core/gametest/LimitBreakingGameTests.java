package rotp.core.gametest;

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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Enemy;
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
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.entity.PartEntity;
import net.neoforged.neoforge.event.entity.EntityInvulnerabilityCheckEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.creature.CreatureDisguise;
import rotp.core.api.damage.DefencePiercing;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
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
	}

	private enum Rule {
		PLAIN, CAP, PHASE, CUT, DOUBLE, REFUSE, INVULNERABLE, REBIRTH, SHIELD, BLINK, HEALTH, ABSORB, CHECK_BASE
	}

	private static class Subject extends Cow {
		final Rule rule;
		int calls;
		boolean early, after, inside, baseInvulnerable, nextPhase;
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
			early = source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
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
	}

	private static class Boss extends Subject implements Enemy {
		Boss(Level level, Rule rule) {
			super(level, rule);
		}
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
		Boss boss = new Boss(level, Rule.CHECK_BASE);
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

	private static final class Citizen extends Boss implements Npc {
		Citizen(Level level) { super(level, Rule.REFUSE); }
	}

	// Exercise just the common tag, without Enemy or a current attack target.
	private static final class Tagged extends net.minecraft.world.entity.PathfinderMob {
		Tagged(Level level) { super(EntityType.WITHER, level); }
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
		}
		@Override public boolean hurt(DamageSource source, float amount) { return false; }
	}

	private static final class Trader extends Boss implements Merchant {
		Trader(Level level) { super(level, Rule.REFUSE); }
		@Override public void setTradingPlayer(Player player) {}
		@Override public Player getTradingPlayer() { return null; }
		@Override public MerchantOffers getOffers() { return new MerchantOffers(); }
		@Override public void overrideOffers(MerchantOffers offers) {}
		@Override public void notifyTrade(MerchantOffer offer) {}
		@Override public void notifyTradeUpdated(ItemStack item) {}
		@Override public int getVillagerXp() { return 0; }
		@Override public void overrideXp(int xp) {}
		@Override public boolean showProgressBar() { return false; }
		@Override public SoundEvent getNotifyTradeSound() { return SoundEvents.VILLAGER_YES; }
		@Override public boolean isClientSide() { return level().isClientSide(); }
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void limitBreakExclusions(GameTestHelper helper) {
		var level = helper.getLevel();
		var attacker = new Holder(level);
		var source = attacker.hit();
		var peaceful = new Subject(level, Rule.REFUSE);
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
		for (Subject protectedMob : new Subject[]{ peaceful, new Citizen(level), new Trader(level), ally, powered, standUser }) {
			helper.assertTrue(loss(protectedMob, source) == 0 && !protectedMob.early,
					"Refusal lost for " + protectedMob.getClass().getName());
		}
		helper.assertTrue(loss(new Pet(attacker), source) == 0 && loss(new Summon(attacker), source) == 0,
				"The attacker's pet or summon lost its refusal");
		peaceful.setTarget(attacker);
		helper.assertTrue(peaceful.getTarget() == attacker && loss(peaceful, source) == HIT, "An active opponent escaped");
		helper.succeed();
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
