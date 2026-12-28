package rotp.limitcompat;

import java.util.ArrayList;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import org.confluence.mod.common.entity.boss.HillOfFlesh;
import org.confluence.mod.common.entity.boss.LunaticCultist;
import org.confluence.mod.common.entity.boss.LunaticCultistClone;
import java.util.function.Function;

import com.aetherteam.aether.entity.monster.dungeon.boss.SunSpirit;
import com.github.alexmodguy.alexscaves.server.entity.item.QuarrySmasherEntity;
import com.github.alexmodguy.alexscaves.server.entity.living.HullbreakerPartEntity;
import com.github.alexmodguy.alexscaves.server.entity.living.MagnetronPartEntity;
import com.github.alexmodguy.alexscaves.server.entity.living.SauropodPartEntity;
import com.github.alexmodguy.alexscaves.server.entity.living.TremorzillaPartEntity;
import com.github.alexmodguy.alexscaves.server.entity.util.ACMultipartEntity;
import com.github.yimeng261.maidspell.compat.irons_spellbooks.entity.winefox.MagicalWinefoxBossEntity;
import com.mojang.authlib.GameProfile;
import dev.xkmc.youkaishomecoming.content.entity.characters.rumia.RumiaEntity;
import dev.xkmc.youkaishomecoming.content.entity.foundation.DamageClampEntity;
import dev.xkmc.youkaishomecoming.content.entity.youkai.YoukaiEntity;
import io.netty.buffer.Unpooled;
import net.acetheeldritchking.discerning_the_eldritch.entity.mobs.bosses.ascended_one.AscendedOneBoss;
import net.acetheeldritchking.discerning_the_eldritch.events.ServerEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Stray;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.entity.PartEntity;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.damage.DefencePiercing;
import rotp.core.api.damage.LimitBreakingHits;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.gametest.GameTestPlayers;
import rotp.core.gametest.StandHitVisibilityGameTests;
import rotp.core.impl.stands._entitybase.StandEntityBarrageAbility;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.util.functions.DamageUtil;
import server.ghostship.AnchorEntity;
import server.ghostship.GhostShipMod;
import server.ghostship.ShipEntity;

@GameTestHolder("rotp_limit_compat")
@PrefixGameTestTemplate(false)
public final class LimitCompatGameTests {
	private static final String BATCH = "limit_compat";
	private static final float HIT = 6;

	private LimitCompatGameTests() {}

	@GameTest(template = "empty", batch = BATCH)
	public static void confluenceChecksTheAttackingUserOnlyDuringTheHit(GameTestHelper helper) {
		try (var scene = new StandHitVisibilityGameTests.Scene(helper, ModStands.HIEROPHANT_GREEN.get());
				var other = new StandHitVisibilityGameTests.Scene(helper)) {
			var boss = new HillOfFlesh(scene.level);
			var user = (Player) scene.stand.getUser();
			var emerald = new StandHitVisibilityGameTests.Emerald(scene);
			try {
				helper.assertTrue(!boss.canAttack(scene.stand) && boss.checked == scene.stand, "Idle Stand substituted");
				float before = boss.getHealth();
				helper.assertTrue(emerald.hit(boss) && boss.checked == user && boss.received.getEntity() == scene.stand
						&& boss.received.getDirectEntity() == emerald && boss.getHealth() < before,
						"Boss refused the Stand projectile or lost the original source");
				helper.assertTrue(!boss.canAttack(scene.stand) && boss.checked == scene.stand, "Leaked after projectile");
				before = boss.getHealth();
				helper.assertTrue(scene.stand.hurtWithStandAttack(boss, scene.source, 2) && boss.checked == user
						&& boss.getHealth() == before - 1, "Boss lost the punch or the native half damage");
				user.getAbilities().invulnerable = true;
				helper.assertTrue(!emerald.hit(boss) && boss.checked == user, "Bypassed the user's own immunity");
				LimitBreakingHits.withStandVisibility(scene.source, () -> {
					helper.assertTrue(!boss.canAttack(other.stand) && boss.checked == other.stand, "Substituted another Stand");
					return true;
				});
				scene.hidden(helper);
			}
			finally {
				emerald.discard();
				boss.discard();
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void directStandHitReachesYoukaiBeforeSuper(GameTestHelper helper) {
		try (var scene = new StandHitVisibilityGameTests.Scene(helper)) {
			var youkai = new YoukaiEntity(scene.level);
			try {
				var source = scene.level.damageSources().mobAttack(scene.stand);
				float before = youkai.getHealth();
				helper.assertTrue(youkai.shouldIgnore(scene.stand), "The idle Stand should be hidden");
				youkai.checked = null;
				helper.assertTrue(youkai.hurt(source, HIT) && youkai.checked == scene.stand
						&& before - youkai.getHealth() == 1, "The early gate rejected the Stand or lost the native cap");
				helper.assertTrue(youkai.shouldIgnore(scene.stand), "Visibility leaked out of Youkai hurt");
			}
			finally { youkai.discard(); }
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void directStandHitReachesHillBeforeSuper(GameTestHelper helper) {
		try (var scene = new StandHitVisibilityGameTests.Scene(helper)) {
			var hill = new HillOfFlesh(scene.level);
			try {
				var source = scene.level.damageSources().mobAttack(scene.stand);
				float before = hill.getHealth();
				helper.assertTrue(!hill.canAttack(scene.stand), "Idle Stand substituted for its user");
				helper.assertTrue(hill.hurt(source, HIT) && hill.checked == scene.stand.getUser()
						&& hill.received == source && before - hill.getHealth() == HIT * 0.5F,
						"The Hill lost the attacker, the original source or its native half damage");
				helper.assertTrue(!hill.canAttack(scene.stand) && hill.checked == scene.stand, "Leaked out of Hill hurt");
			}
			finally { hill.discard(); }
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void directStandHitNotifiesCultistMaster(GameTestHelper helper) {
		try (var scene = new StandHitVisibilityGameTests.Scene(helper)) {
			var master = new LunaticCultist(scene.level);
			var clone = new LunaticCultistClone(scene.level, master);
			try {
				var source = scene.level.damageSources().mobAttack(scene.stand);
				helper.assertTrue(!master.canAttack(scene.stand), "The master already targets the idle Stand");
				helper.assertTrue(clone.hurt(source, HIT) && clone.isRemoved(), "The ritual clone did not disappear");
				helper.assertTrue(master.checked == scene.stand.getUser() && master.encounterHit == source
						&& master.cloneHits == 1 && master.struckClone == clone,
						"The clone vanished without notifying its master exactly once with the original source");
				helper.assertTrue(!master.canAttack(scene.stand) && master.checked == scene.stand,
						"Stand visibility leaked after the clone hit");
			}
			finally {
				clone.discard();
				master.discard();
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void optOutAndEntryOrder(GameTestHelper helper) {
		var level = helper.getLevel();
		var user = new Holder(level);
		var protectedType = new net.minecraft.world.entity.monster.Husk(EntityType.HUSK, level) {
			@Override public boolean hurt(DamageSource hit, float amount) { return false; }
		};
		protectedType.setTarget(user);
		var source = user.damageSources().playerAttack(user);
		helper.assertTrue(!LimitBreakingHits.hurt(protectedType, source, HIT), "Ignored the pack's type opt-out");
		var body = new Body(level);
		body.setTarget(user);
		body.addTag("limit_compat_first");
		helper.assertTrue(!LimitBreakingHits.hurt(body, source, HIT) && body.calls == 1, "Missed early refusal");
		helper.succeed();
	}

	private enum Refusal { BY_TAG, BY_IMMUNITY, SILENT }

	/** A boss of the core's takes_one_kind_of_blow list. No blow of this test is of its kind. */
	private static final class Picky extends Stray {
		final Refusal refusal;

		Picky(Level level, Refusal refusal) {
			super(EntityType.STRAY, level);
			this.refusal = refusal;
		}

		@Override public boolean hurt(DamageSource source, float amount) {
			// Aether's Slider also answers no to the blow it has just taken by the tag.
			if (refusal == Refusal.BY_TAG && source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) super.hurt(source, amount);
			return refusal == Refusal.BY_IMMUNITY && super.hurt(source, amount);
		}
		@Override public boolean isInvulnerableTo(DamageSource source) {
			return refusal == Refusal.BY_IMMUNITY && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || super.isInvulnerableTo(source);
		}
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void oneKindOfBlowCanBeFinishedByAStand(GameTestHelper helper) {
		var level = helper.getLevel();
		var user = new Holder(level);
		var piercing = user.damageSources().playerAttack(user);
		for (Refusal refusal : Refusal.values()) {
			var boss = new Picky(level, refusal);
			boss.setTarget(user);
			helper.assertTrue(loss(boss, level.damageSources().generic(), HIT) == 0, "Fixture: took a blow of another kind, " + refusal);
			// Less than one health is left, where other bosses play a scene.
			boss.setHealth(HIT + 0.5F);
			float first = loss(boss, piercing, HIT);
			loss(boss, piercing, HIT);
			boolean plainRefusal = refusal == Refusal.SILENT;
			helper.assertTrue(first == (plainRefusal ? HIT - 0.5F : HIT) && boss.isAlive() == plainRefusal,
					refusal + " lost " + first + " to the first blow and has " + boss.getHealth() + " after the second");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void sunSpiritCanBeFinishedInItsOwnFight(GameTestHelper helper) {
		var level = helper.getLevel();
		var user = new Holder(level);
		var piercing = user.damageSources().playerAttack(user);
		var boss = new SunSpirit(level);
		helper.assertValueEqual(loss(boss, piercing, HIT), 0F, "Blow before the fight");
		boss.setBossFight(true);
		helper.assertValueEqual(loss(boss, level.damageSources().generic(), HIT), 0F, "Ordinary blow in the fight");
		helper.assertValueEqual(loss(boss, piercing, HIT), HIT, "Limit-breaking blow in the fight");
		helper.assertTrue(boss.getTarget() == null, "Fixture: it took a target");
		boss.setBossFight(false);
		helper.assertValueEqual(loss(boss, piercing, HIT), 0F, "Blow right after the fight was called off");
		boss.setBossFight(true);
		boss.setHealth(HIT + 0.5F);
		loss(boss, piercing, HIT);
		loss(boss, piercing, HIT);
		helper.assertTrue(!boss.isAlive(), "Two blows left it " + boss.getHealth() + " of " + (HIT + 0.5F) + " health");
		helper.succeed();
	}

	private static final class Holder extends Player {
		static {
			DefencePiercing.registerAttackerRule(JojoMod.resLoc("gametest_limit_compat"),
					(attacker, source, defence) -> attacker instanceof Holder && defence == DefencePiercing.Defence.DAMAGE_CAPS);
		}
		Holder(Level level) {
			super(level, BlockPos.ZERO, 0, new GameProfile(UUID.randomUUID(), "compat-holder"));
		}
		@Override public boolean isSpectator() { return false; }
		@Override public boolean isCreative() { return false; }
	}

	private static final class Body extends Cow implements Enemy {
		final ACMultipartEntity<Body> part = new ACMultipartEntity<>(this);
		int calls;
		DamageSource received;
		boolean refuse;
		Player ally;

		Body(Level level) {
			super(EntityType.COW, level);
			getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
			setHealth(100);
		}

		@Override public boolean isMultipartEntity() { return true; }
		@Override public boolean isAlliedTo(Entity other) { return ally != null && other == ally || super.isAlliedTo(other); }
		@Override public PartEntity<?>[] getParts() { return new PartEntity<?>[] {part}; }
		@Override public boolean hurt(DamageSource source, float amount) {
			calls++;
			received = source;
			return !refuse && super.hurt(source, amount);
		}
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void youkaiCooldown(GameTestHelper helper) { clamp(helper, true); }

	@GameTest(template = "empty", batch = BATCH)
	public static void youkaiFinalClamp(GameTestHelper helper) { clamp(helper, false); }

	private static void clamp(GameTestHelper helper, boolean cooldown) {
		var level = helper.getLevel();
		var user = new Holder(level);
		var subject = new DamageClampEntity(level, cooldown);
		var control = new DamageClampEntity(level, cooldown);
		try {
			subject.setTarget(user);
			control.setTarget(user);
			float before = control.getHealth();
			control.hurt(level.damageSources().generic(), HIT);
			helper.assertValueEqual(before - control.getHealth(), cooldown ? 0F : 1F, "Native rule changed");
			before = subject.getHealth();
			LimitBreakingHits.hurt(subject, user.damageSources().playerAttack(user), HIT);
			helper.assertValueEqual(before - subject.getHealth(), HIT, "Cooldown or final clamp survived");
		}
		finally {
			control.discard();
			subject.discard();
			user.discard();
		}
		helper.succeed();
	}

	private static float loss(LivingEntity body, DamageSource source, float amount) {
		float before = body.getHealth();
		DamageUtil.hurtThroughInvulTicks(body, source, amount);
		return before - body.getHealth();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void winefoxTakesTheHitInFull(GameTestHelper helper) {
		var level = helper.getLevel();
		var user = new Holder(level);
		var boss = new MagicalWinefoxBossEntity(level);
		try {
			boss.challenge(user);
			var plain = level.damageSources().generic();
			var piercing = user.damageSources().playerAttack(user);
			helper.assertValueEqual(loss(boss, plain, 100), 48F, "First ordinary hit");
			helper.assertValueEqual(loss(boss, plain, 100), 0F, "Ordinary hit within her interval");
			helper.assertValueEqual(loss(boss, piercing, 100), 100F, "Limit-breaking hit within her interval");
			helper.assertValueEqual(loss(boss, piercing, 100), 100F, "Limit-breaking hit right after another");
			helper.assertValueEqual(loss(boss, plain, 100), 0F, "Ordinary hit right after a limit-breaking one");
			boss.tickCount += 6;
			helper.assertValueEqual(loss(boss, plain, 100), 24F, "Ordinary hit under her guard");
		}
		finally {
			boss.discard();
			user.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void winefoxStillChangesPhase(GameTestHelper helper) {
		var level = helper.getLevel();
		var user = new Holder(level);
		var worn = new MagicalWinefoxBossEntity(level);
		var struck = new MagicalWinefoxBossEntity(level);
		try {
			var piercing = user.damageSources().playerAttack(user);
			worn.challenge(user);
			worn.record = 400;
			helper.assertValueEqual(loss(worn, piercing, 100), 100F, "Hit down to half her health");
			worn.stepPhases();
			helper.assertTrue(worn.isTransitioning(), "Half her health did not start the change");
			helper.assertValueEqual(loss(worn, piercing, 100), 0F, "Hit during the change");
			worn.finishTransition();
			helper.assertValueEqual(loss(worn, piercing, 100), 100F, "Hit in her second phase");
			helper.assertValueEqual(loss(worn, piercing, 1000), 200F, "Finishing blow in her second phase");
			helper.assertTrue(worn.state == MagicalWinefoxBossEntity.State.DEFEATED, "The finishing blow did not defeat her");

			struck.challenge(user);
			struck.record = 20;
			helper.assertValueEqual(loss(struck, piercing, 1000), 19F, "Finishing blow in her first phase");
			struck.stepPhases();
			helper.assertTrue(struck.isTransitioning() && loss(struck, piercing, 1000) == 0, "Her second phase was skipped");
			struck.finishTransition();
			// With one health left her own rules count again, so her guard has to run out first.
			struck.tickCount += 40;
			helper.assertTrue(loss(struck, piercing, 1000) == 1 && struck.state == MagicalWinefoxBossEntity.State.DEFEATED,
					"Her second phase cannot be won");
		}
		finally {
			worn.discard();
			struck.discard();
			user.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void winefoxAtRestKeepsHerRules(GameTestHelper helper) {
		var level = helper.getLevel();
		var user = new Holder(level);
		var mob = new Cow(EntityType.COW, level);
		var boss = new MagicalWinefoxBossEntity(level);
		var blow = new DamageSource(mob.damageSources().mobAttack(mob).typeHolder(), mob) {
			@Override public boolean is(TagKey<DamageType> tag) { return tag == DefencePiercing.DAMAGE_CAPS || super.is(tag); }
		};
		try {
			helper.assertTrue(loss(boss, user.damageSources().playerAttack(user), 100) == 0
					&& boss.state == MagicalWinefoxBossEntity.State.SEATED, "A blow woke her without a challenge");
			helper.assertValueEqual(loss(boss, blow, 100), 48F, "The blow that starts the fight");
			helper.assertValueEqual(loss(boss, blow, 100), 100F, "The next blow");
		}
		finally {
			boss.discard();
			mob.discard();
			user.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void winefoxIsNotWokenByAPlayersStand(GameTestHelper helper) {
		standBlows(helper, (stand, blow) -> {
			var boss = new MagicalWinefoxBossEntity(stand.level());
			blow.accept(boss);
			helper.assertTrue(boss.state == (stand.getUser() instanceof Player ? MagicalWinefoxBossEntity.State.SEATED
					: MagicalWinefoxBossEntity.State.COMBAT), "A blow by the Stand of " + stand.getUser().getType() + " left her " + boss.state);
			boss.discard();
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void winefoxCreditsAPlayersStandToTheChallenger(GameTestHelper helper) {
		var challenger = new Player[1];
		standBlows(helper, (stand, blow) -> {
			if (stand.getUser() instanceof Player player) challenger[0] = player;
			var boss = new MagicalWinefoxBossEntity(stand.level());
			boss.challenge(challenger[0]);
			blow.accept(boss);
			helper.assertTrue(boss.record < MagicalWinefoxBossEntity.MAX && boss.restricted() != stand.getUser() instanceof Player,
					"After a blow by the Stand of " + stand.getUser().getType() + " she has " + boss.record + " health, reward withheld " + boss.restricted());
			boss.discard();
		});
	}

	/** World history builds trial bodies beside the level and throws them away. */
	@GameTest(template = "empty", batch = BATCH)
	public static void winefoxShowsHerselfAnewOnlyInTheLevel(GameTestHelper helper) {
		var level = helper.getLevel();
		var real = new MagicalWinefoxBossEntity(level);
		var trial = new MagicalWinefoxBossEntity(level);
		real.staying = trial.staying = true;
		real.setPos(helper.absoluteVec(new Vec3(1.5, 2, 1.5)));
		trial.setPos(real.position());
		try {
			helper.assertTrue(level.addFreshEntity(real), "Fixture: she did not join the level");
			real.discard();
			trial.discard();
			helper.assertValueEqual(real.resends, 1, "Resends of the one in the level");
			helper.assertValueEqual(trial.resends, 0, "Resends of the trial body");
			helper.assertTrue(!real.isRemoved() && !trial.isRemoved(), "Her protection is gone");
		}
		finally {
			real.staying = false;
			real.discard();
		}
		helper.succeed();
	}

	/** A punch and an emerald of a player's Stand, then a punch of a zombie's. */
	private static void standBlows(GameTestHelper helper, BiConsumer<StandEntity, Consumer<LivingEntity>> check) {
		var zombie = EntityType.ZOMBIE.create(helper.getLevel());
		var power = PowerClass.STAND.attachGet(zombie);
		var type = ModStands.STAR_PLATINUM.get();
		try (var scene = new StandHitVisibilityGameTests.Scene(helper, ModStands.HIEROPHANT_GREEN.get())) {
			var emerald = new StandHitVisibilityGameTests.Emerald(scene);
			check.accept(scene.stand, body -> scene.stand.hurtWithStandAttack(body, scene.source, HIT));
			check.accept(scene.stand, emerald::hit);
			emerald.discard();
			zombie.setNoAi(true);
			zombie.setPos(scene.stand.position());
			helper.assertTrue(scene.level.addFreshEntity(zombie) && StandPowerTransitions.insert(power, new StandInstance(type)).applied()
					&& type.summon(zombie, power), "Cannot give the zombie a Stand");
			var stand = power.getSummonedStandEntity();
			var source = new DamageSource(DamageUtil.type(scene.level, ModDamageTypes.STAND_ATTACK), stand);
			check.accept(stand, body -> stand.hurtWithStandAttack(body, source, HIT));
		}
		finally {
			if (power.isSummoned()) type.forceUnsummon(zombie, power);
			zombie.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void rumiaInAFight(GameTestHelper helper) {
		var level = helper.getLevel();
		var user = new Holder(level);
		var plain = level.damageSources().generic();
		var piercing = user.damageSources().playerAttack(user);
		var made = new ArrayList<RumiaEntity>();
		try {
			// 40 health, 200 in her EX form. A blow of 40 brings it out, and never ends it as well.
			for (int[] blow : new int[][] { { 30, 10, 0 }, { 100, 100, 1 }, { 250, 160, 1 } }) {
				var fighter = new RumiaEntity(level);
				made.add(fighter);
				fighter.setTarget(user);
				DamageUtil.hurtThroughInvulTicks(fighter, piercing, blow[0]);
				helper.assertTrue(fighter.getHealth() == blow[1] && fighter.isEx() == (blow[2] == 1),
						"A blow of " + blow[0] + " left " + fighter.getHealth() + " health, EX " + fighter.isEx());
			}
			for (boolean fights : new boolean[] { true, false }) {
				var kept = new RumiaEntity(level);
				made.add(kept);
				if (fights) kept.setTarget(user);
				helper.assertValueEqual(loss(kept, fights ? plain : piercing, 30), 8F, fights ? "Ordinary hit" : "Hit at peace");
			}
		}
		finally {
			made.forEach(Entity::discard);
			user.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void rumiaAgainstEverybodyInTheFight(GameTestHelper helper) {
		var level = helper.getLevel();
		var first = new Holder(level);
		var second = new Holder(level);
		var creative = new Holder(level);
		creative.getAbilities().invulnerable = true;
		var duel = new RumiaEntity(level);
		var brawl = new RumiaEntity(level);
		try {
			// Her own rules let 8 of 10 through.
			duel.setTarget(first);
			helper.assertValueEqual(loss(duel, first.damageSources().playerAttack(first), 10), 10F, "Blow of her target");
			var joining = second.damageSources().playerAttack(second);
			helper.assertValueEqual(loss(duel, joining, 10), 8F, "First blow of another player");
			helper.assertValueEqual(loss(duel, joining, 10), 10F, "Second blow of that player");
			var untouchable = creative.damageSources().playerAttack(creative);
			helper.assertValueEqual(loss(brawl, untouchable, 10), 8F, "First blow in Creative");
			helper.assertValueEqual(loss(brawl, untouchable, 10), 10F, "Second blow in Creative");
			brawl.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1))));
			helper.assertValueEqual(loss(brawl, untouchable, 30), 21F, "Finishing blow at 22 health");
			helper.assertValueEqual(loss(brawl, level.damageSources().generic(), 10), 1F, "Ordinary blow at one health");
			helper.assertTrue(!brawl.isAlive(), "The ordinary blow did not end her");
		}
		finally {
			for (Entity made : new Entity[] { duel, brawl, first, second, creative }) made.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void ascendedOneCap(GameTestHelper helper) {
		var boss = new AscendedOneBoss(helper.getLevel());
		lateCut(helper, boss, ServerEvents::livingDamageEventPre, 150, 100);
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void ghostShipBelowHalfHealth(GameTestHelper helper) {
		var ship = new ShipEntity(helper.getLevel());
		ship.setHealth(300);
		var handlers = new ArrayList<Consumer<LivingDamageEvent.Pre>>();
		new GhostShipMod(handlers::add);
		lateCut(helper, ship, handlers.getFirst(), 50, 10);
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void ghostShipAnchorTakesAStandsBlow(GameTestHelper helper) {
		try (var scene = new StandHitVisibilityGameTests.Scene(helper, ModStands.HIEROPHANT_GREEN.get())) {
			var user = (Player) scene.stand.getUser();
			var emerald = new StandHitVisibilityGameTests.Emerald(scene);
			try {
				anchorBlow(helper, scene, "the user's own blow", anchor -> anchor.hurt(user.damageSources().playerAttack(user), HIT));
				anchorBlow(helper, scene, "the Stand's punch", anchor -> scene.stand.hurtWithStandAttack(anchor, scene.source, HIT));
				anchorBlow(helper, scene, "the Stand's emerald", emerald::hit);
			}
			finally { emerald.discard(); }
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void ghostShipAnchorKeepsItsRefusal(GameTestHelper helper) {
		var level = helper.getLevel();
		var user = new Holder(level);
		var ship = new ShipEntity(level);
		var anchor = new AnchorEntity(ship);
		try {
			anchor.setTarget(user);
			var piercing = user.damageSources().playerAttack(user);
			helper.assertTrue(loss(anchor, piercing, HIT) == 0 && ship.getHealth() == 600,
					"A limit-breaking blow from outside the ship took the anchor to " + anchor.getHealth());
			ship.boardingAccess.aboard.add(user);
			helper.assertValueEqual(loss(anchor, piercing, HIT), HIT, "The same blow from aboard");
			helper.assertValueEqual(600 - ship.getHealth(), 2 * HIT, "What the ship took of it");
		}
		finally {
			anchor.discard();
			ship.discard();
			user.discard();
		}
		helper.succeed();
	}

	private static void anchorBlow(GameTestHelper helper, StandHitVisibilityGameTests.Scene scene, String blow, Function<AnchorEntity, Boolean> strike) {
		var ship = new ShipEntity(scene.level);
		var anchor = new AnchorEntity(ship);
		try {
			helper.assertTrue(!strike.apply(anchor) && anchor.getHealth() == 100 && ship.getHealth() == 600,
					"The anchor took " + blow + " from a user who is not aboard");
			ship.boardingAccess.aboard.add((Player) scene.stand.getUser());
			helper.assertTrue(strike.apply(anchor) && anchor.getHealth() < 100, "The anchor refused " + blow);
			helper.assertValueEqual(600 - ship.getHealth(), 2 * (100 - anchor.getHealth()), "What the ship took of " + blow);
		}
		finally {
			anchor.discard();
			ship.discard();
		}
	}

	/** A boss whose own mod cuts the hit in the last damage event before it is booked. */
	private static void lateCut(GameTestHelper helper, LivingEntity boss, Consumer<LivingDamageEvent.Pre> cut, float amount, float kept) {
		var user = new Holder(helper.getLevel());
		NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, LivingDamageEvent.Pre.class, cut);
		try {
			helper.assertValueEqual(loss(boss, boss.damageSources().generic(), amount), kept, "Ordinary hit");
			helper.assertValueEqual(loss(boss, user.damageSources().playerAttack(user), amount), amount, "Limit-breaking hit");
		}
		finally {
			NeoForge.EVENT_BUS.unregister(cut);
			boss.discard();
			user.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void alexStandPunch(GameTestHelper helper) { strike(helper, false); }

	@GameTest(template = "empty", batch = BATCH)
	public static void alexStandBarrage(GameTestHelper helper) { strike(helper, true); }

	private static void aim(LivingEntity actor, Body body) {
		var buf = new FriendlyByteBuf(Unpooled.buffer());
		try {
			var codec = ActionTarget.STREAM_CODEC_UNRESOLVED_ENTITY_ID;
			codec.encode(buf, new ActionTarget(body.part));
			LivingComponentAction.getComponent(actor).entityAim.setTargetFromClient(codec.decode(buf), actor.level());
		}
		finally {
			buf.release();
		}
	}

	private static void strike(GameTestHelper helper, boolean barrage) {
		var level = helper.getLevel();
		var feet = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 12, 1)));
		var user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		var body = new Body(level);
		try {
			user.moveTo(feet.x, feet.y, feet.z, 0, 0);
			user.setYHeadRot(0);
			user.getData(ModDataAttachmentTypes.PLAYER_BROADCASTED_SETTINGS.get()).standAttackTargetLock = false;
			body.setPos(feet.add(9, 0, 3));
			body.part.setPos(user.getEyePosition().add(0, -0.5, 3));
			helper.assertTrue(level.addFreshEntity(user) && level.addFreshEntity(body), "Cannot place attack fixture");
			body.setTarget(user);
			var power = PowerClass.STAND.attachGet(user);
			var type = ModStands.STAR_PLATINUM.get();
			helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).applied(), "Cannot give Stand");
			power.setResolveLevel(4);
			helper.assertTrue(type.summon(user, power), "Cannot summon Star Platinum");
			var stand = power.getSummonedStandEntity();
			stand.summonLockTicks = 0;
			stand.gradualSummonWeaknessTicks = 0;
			stand.moveTo(feet.x, feet.y, feet.z + 1.1, 0, 0);
			stand.setYHeadRot(0);
			power.setStamina(power.getMaxStamina());
			aim(user, body);
			aim(stand, body);
			var slot = LivingComponentAction.getComponent(stand);
			var ability = (EntityActionType) power.getAbility(barrage ? "barrage" : "punch");
			var action = ability.initActionOnAbilityUse(level, user, stand, null);
			slot.setAction(action, user, SyncType.NO_SYNC);
			if (barrage) {
				helper.assertTrue(StandEntityBarrageAbility.isDirectionalBarrage(stand, action), "Expected directed barrage");
			}
			for (int i = 0; i < 12 && body.calls == 0; i++) {
				stand.tickCount++;
				slot.tick();
				power.tick();
			}
			helper.assertTrue(body.calls == 1 && body.getHealth() < 100 && body.received.getDirectEntity() == stand,
					"Expected one real Stand impact through the limb, got " + body.calls);
			slot.setAction(null, user, SyncType.NO_SYNC);

			var direct = new Body(level);
			try {
				var source = level.damageSources().mobAttack(stand);
				helper.assertTrue(direct.part.hurt(source, HIT) && direct.calls == 1 && direct.received == source,
						"Native damage type lost the Stand's direct identity");
			}
			finally {
				direct.discard();
			}
		}
		finally {
			body.discard();
			GameTestPlayers.discardAfterFailedSetup(user);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void alexPlainMelee(GameTestHelper helper) {
		var user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		var body = new Body(helper.getLevel());
		try {
			helper.assertTrue(!body.part.hurt(user.damageSources().playerAttack(user), HIT) && body.calls == 0,
					"Ordinary melee would also be relayed by the client");
		}
		finally {
			body.discard();
			user.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void alexForeignArrow(GameTestHelper helper) {
		var level = helper.getLevel();
		var arrow = EntityType.ARROW.create(level);
		var shooter = EntityType.SKELETON.create(level);
		var body = new Body(level);
		try {
			helper.assertTrue(!body.part.hurt(level.damageSources().arrow(arrow, shooter), HIT) && body.calls == 0,
					"Forwarded an unrelated arrow");
			helper.assertTrue(!body.part.hurt(level.damageSources().mobAttack(shooter), HIT) && body.calls == 0,
					"Forwarded an unrelated mob attack");
		}
		finally {
			body.discard();
			arrow.discard();
			shooter.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void alexSourceAndOwner(GameTestHelper helper) {
		var level = helper.getLevel();
		var body = new Body(level);
		try {
			var typeOnly = new DamageSource(DamageUtil.type(level, ModDamageTypes.STAND_ATTACK));
			helper.assertTrue(body.part.hurt(typeOnly, HIT) && body.calls == 1
					&& body.received == typeOnly && body.getHealth() == 100 - HIT, "Damage type alone should suffice");
			body.refuse = true;
			helper.assertTrue(!body.part.hurt(typeOnly, HIT) && body.calls == 2 && body.getHealth() == 100 - HIT,
					"Parent refusal must reach the caller");
		}
		finally {
			body.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void alexHullbreakerPart(GameTestHelper helper) {
		directLimb(helper, HullbreakerPartEntity::new, 0.35F, false);
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void alexMagnetronPart(GameTestHelper helper) {
		directLimb(helper, MagnetronPartEntity::new, 1F, false);
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void alexSauropodPart(GameTestHelper helper) {
		directLimb(helper, SauropodPartEntity::new, 0.33F, true);
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void alexTremorzillaPart(GameTestHelper helper) {
		directLimb(helper, TremorzillaPartEntity::new, 0.35F, true);
	}

	private static void directLimb(GameTestHelper helper, Function<Body, PartEntity<?>> factory,
			float projectileFactor, boolean protectsAllies) {
		var level = helper.getLevel();
		var user = new Holder(level);
		var body = new Body(level);
		var limb = factory.apply(body);
		try {
			var plain = user.damageSources().playerAttack(user);
			helper.assertTrue(!limb.hurt(plain, HIT) && body.calls == 0, "Plain melee must use the client relay");
			var fire = new DamageSource(DamageUtil.type(level, ModDamageTypes.STAND_FIRE), user);
			helper.assertTrue(!limb.hurt(fire, HIT) && body.calls == 0, "Ignored the limb's fire immunity");
			if (protectsAllies) {
				body.ally = user;
				helper.assertTrue(!LimitBreakingHits.hurt(limb, plain, HIT) && body.calls == 0, "Hit an allied parent");
				body.ally = null;
			}
			var punch = new DamageSource(DamageUtil.type(level, ModDamageTypes.STAND_ATTACK), user);
			helper.assertTrue(limb.hurt(punch, HIT) && body.received == punch && body.calls == 1
					&& body.getHealth() == 100 - HIT, "Expected one unscaled Stand hit");
			body.invulnerableTime = 0;
			var projectile = new DamageSource(DamageUtil.type(level, ModDamageTypes.MOD_PROJECTILE), user);
			helper.assertTrue(limb.hurt(projectile, 20) && body.received == projectile && body.calls == 2
					&& Math.abs(body.getHealth() - (100 - HIT - 20 * projectileFactor)) < 0.001F,
					"Wrong projectile multiplier, remaining HP " + body.getHealth());
		}
		finally {
			body.discard();
			user.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void alexQuarrySmasher(GameTestHelper helper) {
		var level = helper.getLevel();
		var user = new Holder(level);
		var machine = new QuarrySmasherEntity(level);
		try {
			var melee = user.damageSources().playerAttack(user);
			helper.assertTrue(!LimitBreakingHits.hurt(machine.head, melee, HIT) && machine.damageSustained == 0,
					"Nonliving parent has no hurt cooldown to absorb the second client hit");
			helper.assertTrue(machine.hurt(level.damageSources().generic(), HIT) && machine.damageSustained == HIT,
					"Expected exactly one relayed player hit");
			var punch = new DamageSource(DamageUtil.type(level, ModDamageTypes.STAND_ATTACK));
			helper.assertTrue(machine.head.hurt(punch, 2) && machine.damageSustained == HIT + 2,
					"Nonliving parent lost the server Stand hit");
		}
		finally {
			machine.discard();
			user.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void alexHolderFrame(GameTestHelper helper) {
		var level = helper.getLevel();
		var user = new Holder(level);
		var body = new Body(level);
		try {
			body.setTarget(user);
			var source = user.damageSources().playerAttack(user);
			helper.assertTrue(!body.part.hurt(source, HIT) && body.calls == 0, "Routed holder without a dispatch");
			helper.assertTrue(LimitBreakingHits.hurt(body.part, source, HIT) && body.calls == 1
					&& body.received == source && body.getHealth() == 100 - HIT, "Active holder dispatch did not reach the body");
			helper.assertTrue(!body.hurt(level.damageSources().generic(), HIT) && body.getHealth() == 100 - HIT,
					"The immediate generic relay dealt a second hit");
		}
		finally {
			body.discard();
			user.discard();
		}
		helper.succeed();
	}
}
