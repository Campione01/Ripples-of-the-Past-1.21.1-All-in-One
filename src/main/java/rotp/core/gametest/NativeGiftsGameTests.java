package rotp.core.gametest;

import java.util.function.Consumer;

import rotp.core.api.power.NativeGift;
import rotp.core.api.power.NativeGifts;
import rotp.core.core.JojoMod;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.hamon.HamonData.HamonStat;
import rotp.core.impl.powers.hamon.ModHamonSkills;
import rotp.core.impl.powers.pillarman.PillarmanData;
import rotp.core.impl.powers.vampirism.BloodEconomy;
import rotp.core.impl.powers.vampirism.VampirismData;
import rotp.core.impl.powers.vampirism.VampirismState;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.util.functions.DamageUtil;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.EffectCures;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** R778, the owner on 2026-12-31: what a power gives its holder all the time are attributes and nature, no potion effects. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NativeGiftsGameTests {
	private static final double EPSILON = 1.0E-4D;
	private static final ResourceLocation WEAK_LENDER = JojoMod.resLoc("game_test_weak_lender");
	private static final ResourceLocation STRONG_LENDER = JojoMod.resLoc("game_test_strong_lender");

	private NativeGiftsGameTests() {}

	/** Beside somebody who has drunk the very effects that such a vampire had until R777. */
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aFullVampireIsAsStrongAsItsEffectsMadeIt(GameTestHelper helper) {
		onHard(helper, () -> {
			Player vampire = player(helper);
			Player drinker = player(helper);
			float humanDig = dig(drinker);
			try {
				becomeFullVampire(helper, vampire);
				drinker.addEffect(new MobEffectInstance(MobEffects.HEALTH_BOOST, 600, 14));
				drinker.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 600, 2));
				drinker.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 600, 3));
				drinker.addEffect(new MobEffectInstance(MobEffects.DIG_SPEED, 600, 3));
				drinker.addEffect(new MobEffectInstance(MobEffects.JUMP, 600, 3));
				same(helper, vampire, drinker, Attributes.MAX_HEALTH);
				same(helper, vampire, drinker, Attributes.ATTACK_DAMAGE);
				same(helper, vampire, drinker, Attributes.MOVEMENT_SPEED);
				same(helper, vampire, drinker, Attributes.ATTACK_SPEED);
				same(helper, vampire, drinker, Attributes.SAFE_FALL_DISTANCE);
				same(helper, "jump", jump(vampire), jump(drinker));
				same(helper, "digging", dig(vampire), dig(drinker));
				helper.assertTrue(vampire.getMaxHealth() == 80.0F && dig(vampire) > humanDig * 1.7F,
						"fixture: the drinker's effects do nothing, " + vampire.getMaxHealth() + " health, digging " + dig(vampire));
				helper.assertTrue(vampire.getActiveEffects().isEmpty(), "the vampire still has effects: " + vampire.getActiveEffects());
			}
			finally {
				vampire.discard();
				drinker.discard();
			}
		});
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aPotionAddsToTheVampiresOwnAndGoesAlone(GameTestHelper helper) {
		onHard(helper, () -> {
			Player user = player(helper);
			try {
				double human = user.getAttributeValue(Attributes.ATTACK_DAMAGE);
				becomeFullVampire(helper, user);
				user.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 600, 1));
				same(helper, "attack with Strength II beside the vampire's III", user.getAttributeValue(Attributes.ATTACK_DAMAGE), human + 15.0D);
				user.removeEffectsCuredBy(EffectCures.MILK);
				same(helper, "attack after milk", user.getAttributeValue(Attributes.ATTACK_DAMAGE), human + 9.0D);

				user.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 600, 1));
				user.setHealth(user.getMaxHealth());
				PowerClass.PLAYER_POWER.attachGet(user).takePower(ModPlayerPowers.VAMPIRISM.get());
				same(helper, "attack of the potion alone", user.getAttributeValue(Attributes.ATTACK_DAMAGE), human + 6.0D);
				helper.assertTrue(user.getMaxHealth() == 20.0F && user.getHealth() == 20.0F,
						"without the vampirism " + user.getHealth() + " of " + user.getMaxHealth() + " health");
			}
			finally {
				user.discard();
			}
		});
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aVampireHealsAtThePaceOfItsRegeneration(GameTestHelper helper) {
		onHard(helper, () -> {
			Player vampire = player(helper);
			Player drinker = player(helper);
			try {
				becomeFullVampire(helper, vampire);
				BloodEconomy blood = VampirismState.get(vampire).blood();
				float bloodBefore = blood.current();
				drinker.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 30, 4));
				vampire.setHealth(5.0F);
				drinker.setHealth(5.0F);
				for (int tick = 0; tick < 30; tick++) {
					vampire.baseTick();
					drinker.baseTick();
				}
				helper.assertTrue(drinker.getHealth() == 15.0F && vampire.getHealth() == drinker.getHealth(),
						"in 30 ticks the vampire healed to " + vampire.getHealth() + ", Regeneration V to " + drinker.getHealth());
				helper.assertTrue(blood.current() < bloodBefore, "the healing cost no blood");
			}
			finally {
				vampire.discard();
				drinker.discard();
			}
		});
	}

	/** Until R777 a Pillar Man logged in with 20 health at most: the game cuts it as it loads. */
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aLoginKeepsTheHealth(GameTestHelper helper) {
		onHard(helper, () -> {
			loginKeepsHealth(helper, "vampire", user -> becomeFullVampire(helper, user));
			loginKeepsHealth(helper, "Pillar Man", NativeGiftsGameTests::becomePillarMan);
		});
	}

	private static void loginKeepsHealth(GameTestHelper helper, String who, Consumer<Player> become) {
		Player before = player(helper);
		become.accept(before);
		before.setHealth(75.0F);
		CompoundTag saved = before.saveWithoutId(new CompoundTag());
		before.discard();
		Player after = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		try {
			after.load(saved);
			helper.assertTrue(helper.getLevel().addFreshEntity(after), "Could not add the loaded " + who);
			PlayerPower.get(after).tick();
			after.baseTick();
			helper.assertTrue(after.getMaxHealth() == 80.0F && after.getHealth() >= 75.0F,
					"a " + who + " with 75 of 80 health logs in with " + after.getHealth() + " of " + after.getMaxHealth());
		}
		finally {
			after.discard();
		}
	}

	// a batch of its own: real players, whom the other scenes' creatures would see
	@GameTest(template = "empty", timeoutTicks = 60, batch = "rotp_native_gifts_new_body")
	public static void aNewBodyHasItsHealthAtOnce(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerPlayer user = scene.player(1.5D, 2.0D, 1.5D);
		becomePillarMan(user);
		user.setHealth(75.0F);

		ServerPlayer fromTheEnd = scene.server.getPlayerList().respawn(user, true, Entity.RemovalReason.CHANGED_DIMENSION);
		fromTheEnd.connection.player = fromTheEnd;
		helper.assertTrue(fromTheEnd.getMaxHealth() == 80.0F && fromTheEnd.getHealth() == 75.0F, "back from the End with "
				+ fromTheEnd.getHealth() + " of " + fromTheEnd.getMaxHealth() + " health instead of 75 of 80");

		ServerPlayer afterDeath = scene.server.getPlayerList().respawn(fromTheEnd, false, Entity.RemovalReason.KILLED);
		afterDeath.connection.player = afterDeath;
		helper.assertTrue(afterDeath.getMaxHealth() == 80.0F && afterDeath.getHealth() == 80.0F, "after a death "
				+ afterDeath.getHealth() + " of " + afterDeath.getMaxHealth() + " health instead of all of 80");
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void stoneFormAndAPotionOfResistanceNeverAddUp(GameTestHelper helper) {
		Player user = player(helper);
		try {
			becomePillarMan(user);
			PillarmanData pillarMan = PlayerPower.getPowerData(user, ModPlayerPowers.PILLAR_MAN).orElseThrow();
			PlayerPower power = PlayerPower.get(user);
			DamageSource blow = user.damageSources().generic();
			float bare = lost(user, blow);
			helper.assertTrue(bare == 10.0F && lost(user, user.damageSources().onFire()) > 0.0F, "fixture: a blow of 10 takes " + bare);

			pillarMan.setStoneFormEnabled(true);
			power.tick();
			same(helper, "a blow of 10 in stone form", lost(user, blow), 2.0D);
			user.invulnerableTime = 0;
			same(helper, "the blow foreseen", DamageUtil.damageEntityWillTake(user, blow, 10.0F, false).getNewDamage(), 2.0D);
			helper.assertTrue(lost(user, user.damageSources().onFire()) == 0.0F, "fire hurts the stone form");
			helper.assertTrue(!user.hasEffect(MobEffects.DAMAGE_RESISTANCE) && !user.hasEffect(MobEffects.FIRE_RESISTANCE),
					"the stone form still gives its protection as effects: " + user.getActiveEffects());
			user.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 600, 1));
			same(helper, "a blow of 10 in stone form with Resistance II", lost(user, blow), 2.0D);
			user.removeEffect(MobEffects.DAMAGE_RESISTANCE);
			user.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 600, 4));
			same(helper, "a blow of 10 in stone form with Resistance V", lost(user, blow), 0.0D);
			user.removeEffect(MobEffects.DAMAGE_RESISTANCE);

			NativeGifts.withhold(user, NativeGift.RESISTANCE, 1);
			helper.assertTrue(lost(user, blow) == bare, "a protection that is withheld still holds a blow");
			user.baseTick();
			same(helper, "a blow of 10 once the stone has closed again", lost(user, blow), 2.0D);
			// what keeps a gift away for longer says so on every tick, and none slips through
			for (int tick = 0; tick < 6; tick++) {
				NativeGifts.withhold(user, NativeGift.RESISTANCE, 2);
				user.baseTick();
				helper.assertTrue(NativeGifts.level(user, NativeGift.RESISTANCE) == 0, "withheld on every tick, it is back after " + tick);
			}
			user.baseTick();
			helper.assertTrue(NativeGifts.level(user, NativeGift.RESISTANCE) == 4, "what is no longer withheld has not come back");

			pillarMan.setStoneFormEnabled(false);
			power.tick();
			helper.assertTrue(lost(user, blow) == bare && lost(user, user.damageSources().onFire()) > 0.0F,
					"the protection outlasts the stone form");
			helper.succeed();
		}
		finally {
			user.discard();
		}
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void whatIsLentRunsOutLikeAnEffectAndTheStrongestCounts(GameTestHelper helper) {
		Player user = player(helper);
		try {
			double plain = user.getAttributeValue(Attributes.MOVEMENT_SPEED);
			NativeGifts.lend(user, WEAK_LENDER, NativeGift.SPEED, 1, 40);
			NativeGifts.lend(user, STRONG_LENDER, NativeGift.SPEED, 2, 3);
			same(helper, "speed of two lenders", user.getAttributeValue(Attributes.MOVEMENT_SPEED), plain * 1.4D);
			user.addEffect(new MobEffectInstance(MobEffects.LUCK, 3));
			for (int tick = 0; tick < 3; tick++) {
				same(helper, "speed after " + tick + " ticks", user.getAttributeValue(Attributes.MOVEMENT_SPEED), plain * 1.4D);
				helper.assertTrue(user.hasEffect(MobEffects.LUCK), "fixture: the effect is over after " + tick + " ticks");
				user.baseTick();
			}
			helper.assertTrue(!user.hasEffect(MobEffects.LUCK), "fixture: an effect of 3 ticks lasts longer");
			same(helper, "speed once the stronger loan is over", user.getAttributeValue(Attributes.MOVEMENT_SPEED), plain * 1.2D);
			helper.assertTrue(NativeGifts.takeBack(user, WEAK_LENDER) && !NativeGifts.takeBack(user, WEAK_LENDER),
					"what was lent could not be taken back once");
			same(helper, "speed at the end", user.getAttributeValue(Attributes.MOVEMENT_SPEED), plain);
			helper.succeed();
		}
		finally {
			user.discard();
		}
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void anEffectsNumbersAreLentWithoutItAndAddToEverything(GameTestHelper helper) {
		Player user = player(helper);
		try {
			double plain = user.getAttributeValue(Attributes.MOVEMENT_SPEED);
			NativeGifts.lend(user, STRONG_LENDER, NativeGift.SPEED, 2, 40);
			NativeGifts.lendModifiers(user, WEAK_LENDER, MobEffects.MOVEMENT_SPEED, 1, 3);
			same(helper, "speed with an effect's numbers beside a gift", user.getAttributeValue(Attributes.MOVEMENT_SPEED), plain * 1.4D * 1.2D);
			helper.assertTrue(user.getActiveEffects().isEmpty(), "the numbers came with the effect: " + user.getActiveEffects());
			NativeGifts.lendModifiers(user, STRONG_LENDER, MobEffects.LUCK, 3, 2);
			helper.assertTrue(NativeGifts.lentLevel(user, MobEffects.LUCK) == 3 && NativeGifts.lentLevel(user, MobEffects.UNLUCK) == 0,
					"the level lent is " + NativeGifts.lentLevel(user, MobEffects.LUCK));
			// the same effect, drunk and over, has an own modifier and leaves the lent one alone
			user.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 200));
			user.removeEffect(MobEffects.MOVEMENT_SPEED);
			user.baseTick();
			NativeGifts.lendModifiers(user, WEAK_LENDER, MobEffects.MOVEMENT_SPEED, 2, 2);
			same(helper, "speed at the loan's new level", user.getAttributeValue(Attributes.MOVEMENT_SPEED), plain * 1.4D * 1.4D);
			Player likeness = player(helper);
			try {
				NativeGifts.copyLoans(user, likeness);
				same(helper, "speed of a likeness", likeness.getAttributeValue(Attributes.MOVEMENT_SPEED), plain * 1.4D * 1.4D);
				likeness.baseTick();
				likeness.baseTick();
				same(helper, "speed of a likeness once the loan is over", likeness.getAttributeValue(Attributes.MOVEMENT_SPEED), plain * 1.4D);
			}
			finally {
				likeness.discard();
			}
			user.baseTick();
			same(helper, "speed in the loan's last tick", user.getAttributeValue(Attributes.MOVEMENT_SPEED), plain * 1.4D * 1.4D);
			user.baseTick();
			same(helper, "speed once the loan is over", user.getAttributeValue(Attributes.MOVEMENT_SPEED), plain * 1.4D);
			helper.assertTrue(NativeGifts.lentLevel(user, MobEffects.LUCK) == 0, "a loan that is over still counts");
			NativeGifts.lendModifiers(user, STRONG_LENDER, MobEffects.MOVEMENT_SPEED, 1, 40);
			helper.assertTrue(NativeGifts.takeBack(user, STRONG_LENDER), "what was lent could not be taken back");
			same(helper, "speed at the end", user.getAttributeValue(Attributes.MOVEMENT_SPEED), plain);
			helper.succeed();
		}
		finally {
			user.discard();
		}
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void josephRunsFasterFromWhoeverIsBehindHim(GameTestHelper helper) {
		Player user = player(helper);
		try {
			PlayerPower power = PowerClass.PLAYER_POWER.attachGet(user);
			power.setPowerType(ModPlayerPowers.HAMON.get());
			HamonData hamon = PlayerPower.getPowerData(user, ModPlayerPowers.HAMON).orElseThrow();
			hamon.setHamonStatPoints(HamonStat.STRENGTH, HamonData.pointsAtLevel(41), true, true);
			hamon.setHamonStatPoints(HamonStat.CONTROL, HamonData.pointsAtLevel(23), true, true);
			helper.assertTrue(hamon.pickHamonTechnique(user, ModHamonSkills.CHARACTER_JOSEPH.get()), "fixture: no technique of Joseph's");
			user.setSprinting(true);
			power.tick();
			double alone = user.getAttributeValue(Attributes.MOVEMENT_SPEED);
			helper.spawn(EntityType.PIG, new BlockPos(1, 2, 1));
			power.tick();
			same(helper, "speed with somebody behind", user.getAttributeValue(Attributes.MOVEMENT_SPEED), alone * 1.4D);
			helper.assertTrue(!user.hasEffect(MobEffects.MOVEMENT_SPEED), "it still is a potion effect");
			helper.succeed();
		}
		finally {
			user.discard();
		}
	}


	/** The difficulty is set and restored in this call, no tick sees the change. */
	private static void onHard(GameTestHelper helper, Runnable scene) {
		MinecraftServer server = helper.getLevel().getServer();
		Difficulty before = helper.getLevel().getDifficulty();
		try {
			server.setDifficulty(Difficulty.HARD, true);
			scene.run();
			helper.succeed();
		}
		finally {
			server.setDifficulty(before, true);
		}
	}

	private static void becomeFullVampire(GameTestHelper helper, Player user) {
		PlayerPower power = PowerClass.PLAYER_POWER.attachGet(user);
		power.givePower(ModPlayerPowers.VAMPIRISM.get());
		BloodEconomy blood = VampirismState.get(user).blood();
		blood.setCurrent(blood.max());
		VampirismData vampire = PlayerPower.getPowerData(user, ModPlayerPowers.VAMPIRISM).orElseThrow();
		vampire.setVampireFullPower(true, user);
		power.tick();
		helper.assertTrue(vampire.bloodLevel(user) == 7, "fixture: the vampire's blood level is " + vampire.bloodLevel(user));
	}

	private static void becomePillarMan(Player user) {
		PlayerPower power = PowerClass.PLAYER_POWER.attachGet(user);
		power.givePower(ModPlayerPowers.PILLAR_MAN.get());
		PlayerPower.getPowerData(user, ModPlayerPowers.PILLAR_MAN).orElseThrow().setEvolutionStage(PillarmanData.MAX_STAGE_LEVEL, user);
		power.tick();
	}

	private static float lost(LivingEntity target, DamageSource source) {
		target.setHealth(target.getMaxHealth());
		target.invulnerableTime = 0;
		target.hurt(source, 10.0F);
		return target.getMaxHealth() - target.getHealth();
	}

	private static double jump(LivingEntity being) {
		return being.getAttributeValue(Attributes.JUMP_STRENGTH) + being.getJumpBoostPower();
	}

	private static float dig(Player player) {
		return player.getDigSpeed(Blocks.STONE.defaultBlockState(), player.blockPosition().below());
	}

	private static void same(GameTestHelper helper, Player vampire, Player drinker, Holder<Attribute> attribute) {
		same(helper, attribute.getRegisteredName(), vampire.getAttributeValue(attribute), drinker.getAttributeValue(attribute));
	}

	private static void same(GameTestHelper helper, String what, double is, double shouldBe) {
		helper.assertTrue(Math.abs(is - shouldBe) < EPSILON, what + ": " + is + " instead of " + shouldBe);
	}

	private static Player player(GameTestHelper helper) {
		Player player = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		Vec3 pos = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 2)));
		player.moveTo(pos.x, pos.y, pos.z, 0.0F, 0.0F);
		player.setNoGravity(true);
		helper.assertTrue(helper.getLevel().addFreshEntity(player), "Could not add the test player");
		return player;
	}
}
