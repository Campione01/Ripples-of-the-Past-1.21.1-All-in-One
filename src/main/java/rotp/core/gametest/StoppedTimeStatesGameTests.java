package rotp.core.gametest;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import rotp.core.api.time.EntityTimeRates;
import rotp.core.core.JojoMod;
import rotp.core.impl.powers.vampirism.SunWeakness;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.util.functions.DamageUtil;

/**
 * Owner, 2026-12-31: what goes on in stopped time for whoever moves in it (the lungs, the sunlight that stands there, all
 * that is in the body already), what stays as it stood in whoever is frozen, and that bodies outside the stop and bodies
 * in slowed or quickened time burn and freeze as ever.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StoppedTimeStatesGameTests {
	private static final Map<Entity, Float> RATES = new IdentityHashMap<>();
	private static final int RATE_TICKS = 20;

	static {
		EntityTimeRates.registerPersonalClock(JojoMod.resLoc("gametest_stopped_time_states"),
				entity -> RATES.getOrDefault(entity, EntityTimeRates.NO_RATE));
	}

	private StoppedTimeStatesGameTests() {}

	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void whatIsInTheBodyGoesOnForWhoeverMoves(GameTestHelper helper) {
		try (StoppedTimeScene scene = new StoppedTimeScene(helper)) {
			ServerPlayer mover = scene.survivor(scene.high);
			scene.stopTimeOf(mover);
			for (Holder<MobEffect> harm : List.of(MobEffects.WITHER, MobEffects.POISON)) {
				mover.setHealth(mover.getMaxHealth());
				mover.invulnerableTime = 0;
				mover.addEffect(new MobEffectInstance(harm, 200, 1));
				scene.tick(mover, 50);
				helper.assertTrue(mover.getHealth() < mover.getMaxHealth() && mover.getEffect(harm).getDuration() == 150,
						harm.getRegisteredName() + " did not go on: health " + mover.getHealth());
				mover.removeEffect(harm);
			}
			mover.setHealth(10.0F);
			mover.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 200, 1));
			scene.tick(mover, 50);
			helper.assertTrue(mover.getHealth() > 10.0F, "Regeneration did not go on");
			mover.removeEffect(MobEffects.REGENERATION);

			int food = mover.getFoodData().getFoodLevel();
			mover.addEffect(new MobEffectInstance(MobEffects.HUNGER, 200, 99));
			scene.tick(mover, 20);
			helper.assertTrue(mover.getFoodData().getFoodLevel() < food, "Hunger did not go on");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void whoeverMovesUsesUpTheirAirAndDrowns(GameTestHelper helper) {
		try (StoppedTimeScene scene = new StoppedTimeScene(helper)) {
			ServerPlayer mover = scene.survivor(scene.high);
			scene.pool(mover.blockPosition(), Blocks.WATER);
			scene.stopTimeOf(mover);
			mover.setAirSupply(100);
			scene.tick(mover, 1);
			helper.assertTrue(mover.getAirSupply() == 99, "A diver's air did not fall: " + mover.getAirSupply());
			mover.setAirSupply(-15);
			scene.tick(mover, 5);
			helper.assertTrue(mover.getHealth() == mover.getMaxHealth() - 2.0F && mover.getAirSupply() == 0,
					"A diver without air did not drown: health " + mover.getHealth() + ", air " + mover.getAirSupply());
			scene.pool(mover.blockPosition(), Blocks.AIR);
			scene.tick(mover, 1);
			helper.assertTrue(mover.getAirSupply() == 4, "No breath was taken out of the water: " + mover.getAirSupply());

			mover.setHealth(mover.getMaxHealth());
			mover.invulnerableTime = 0;
			scene.put(BlockPos.containing(mover.getEyePosition()), Blocks.STONE);
			scene.tick(mover, 1);
			helper.assertTrue(mover.getHealth() < mover.getMaxHealth(), "Whoever moves did not choke inside a block");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void theSunlightThatStandsThereBurnsAVampireWhoMoves(GameTestHelper helper) {
		try (StoppedTimeScene scene = new StoppedTimeScene(helper)) {
			ServerPlayer vampire = scene.survivor(scene.high);
			PowerClass.PLAYER_POWER.attachGet(vampire).setPowerType(ModPlayerPowers.VAMPIRISM.get());
			scene.clearNoon();
			helper.assertTrue(SunWeakness.isSunny(scene.level, vampire), "Fixture: the vampire does not stand in the sun");
			scene.stopTimeOf(vampire);
			float health = vampire.getHealth();
			scene.tick(vampire, 1);
			helper.assertTrue(vampire.getHealth() <= health - SunWeakness.SUN_DAMAGE + 0.5F
							&& vampire.hasEffect(ModStatusEffects.VAMPIRE_SUN_BURN),
					"The sun did not burn a vampire who moves: health " + health + " to " + vampire.getHealth());
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void whoeverMovesThawsIsQuenchedAndTakesABlowOfFire(GameTestHelper helper) {
		try (StoppedTimeScene scene = new StoppedTimeScene(helper)) {
			ServerPlayer mover = scene.survivor(scene.high);
			scene.stopTimeOf(mover);
			mover.setTicksFrozen(100);
			scene.tick(mover, 1);
			helper.assertTrue(mover.getTicksFrozen() == 98, "No thaw outside the snow: " + mover.getTicksFrozen());

			Pig attacker = EntityType.PIG.create(scene.level);
			attacker.setPos(scene.high);
			mover.invulnerableTime = 0;
			helper.assertTrue(mover.hurt(DamageUtil.make(scene.level, DamageTypes.IN_FIRE, attacker), 3.0F)
					&& mover.getHealth() < mover.getMaxHealth(), "Fire from somebody's hand did not hurt");
			mover.igniteForSeconds(5.0F);
			helper.assertTrue(mover.getRemainingFireTicks() == 100, "A blow could not set alight whoever moves");

			scene.pool(mover.blockPosition(), Blocks.WATER);
			scene.tick(mover, 1);
			helper.assertTrue(mover.getRemainingFireTicks() <= 0, "Water did not put the fire out");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void whoeverIsFrozenKeepsEveryStateAsItStood(GameTestHelper helper) {
		try (StoppedTimeScene scene = new StoppedTimeScene(helper)) {
			ServerPlayer caster = scene.survivor(scene.high);
			ServerPlayer burning = scene.survivor(scene.high.add(3, 0, 0));
			ServerPlayer diver = scene.survivor(scene.high.add(0, 10, 0));
			scene.pool(diver.blockPosition(), Blocks.WATER);
			burning.setRemainingFireTicks(90);
			burning.setTicksFrozen(60);
			burning.addEffect(new MobEffectInstance(MobEffects.WITHER, 100, 1));
			diver.setAirSupply(100);
			scene.stopTimeOf(caster);
			helper.assertTrue(scene.state.shouldFreeze(burning) && scene.state.shouldFreeze(diver),
					"Fixture: the stop does not hold the others");
			scene.tick(burning, 60);
			scene.tick(diver, 60);
			helper.assertTrue(burning.getRemainingFireTicks() == 90 && burning.getTicksFrozen() == 60
							&& burning.getEffect(MobEffects.WITHER).getDuration() == 100
							&& burning.getHealth() == burning.getMaxHealth(),
					"A frozen body's fire, frost or wither went on: fire " + burning.getRemainingFireTicks() + ", frost "
							+ burning.getTicksFrozen() + ", health " + burning.getHealth());
			helper.assertTrue(diver.getAirSupply() == 100, "A frozen diver used up air: " + diver.getAirSupply());

			scene.state.removeInstance(caster.getId());
			scene.tick(burning, 1);
			scene.tick(diver, 1);
			helper.assertTrue(burning.getRemainingFireTicks() == 89
							&& burning.getEffect(MobEffects.WITHER).getDuration() == 99 && diver.getAirSupply() == 99,
					"What had stood still did not go on as time resumed: fire " + burning.getRemainingFireTicks()
							+ ", air " + diver.getAirSupply());
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void aBodyOutsideTheStopBurnsAsEver(GameTestHelper helper) {
		try (StoppedTimeScene scene = new StoppedTimeScene(helper)) {
			ServerPlayer burning = scene.survivor(scene.high);
			ChunkPos here = burning.chunkPosition();
			scene.stopTimeOf(burning, new ChunkPos(here.x + 3, here.z));
			helper.assertTrue(!scene.state.isTimeStopped(burning), "Fixture: the stop reaches the burning body");
			burning.setRemainingFireTicks(100);
			scene.tick(burning, 21);
			helper.assertTrue(burning.getRemainingFireTicks() == 79 && burning.getHealth() == burning.getMaxHealth() - 2.0F,
					"Fire outside the stop changed: ticks " + burning.getRemainingFireTicks() + ", health " + burning.getHealth());
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "stopped_time_states_rates")
	public static void slowedAndQuickenedBodiesBurnAndFreezeAtTheirOwnPace(GameTestHelper helper) {
		float[] rates = {0.25F, 1.0F, 4.0F};
		List<Paced> bodies = new ArrayList<>();
		for (int i = 0; i < rates.length; i++) {
			BlockPos burnsAt = new BlockPos(i * 3, 2, 0);
			BlockPos freezesAt = new BlockPos(i * 3, 2, 3);
			helper.setBlock(burnsAt.below(), Blocks.STONE);
			helper.setBlock(freezesAt.below(), Blocks.STONE);
			helper.setBlock(freezesAt, Blocks.POWDER_SNOW);
			Pig burning = pacedPig(helper, burnsAt, rates[i]);
			burning.setRemainingFireTicks(100);
			bodies.add(new Paced(rates[i], burning, pacedPig(helper, freezesAt, rates[i])));
		}
		helper.runAfterDelay(RATE_TICKS, () -> {
			try {
				for (Paced body : bodies) {
					int burnt = body.burning.tickCount;
					int frozen = body.freezing.tickCount;
					String at = " at rate " + body.rate + " after " + burnt + " and " + frozen + " ticks of their own";
					helper.assertTrue(Math.abs(burnt - RATE_TICKS * body.rate) <= 1.0F, "The pace is not the rate" + at);
					helper.assertTrue(body.burning.getRemainingFireTicks() == 100 - burnt,
							"Fire ticks left " + body.burning.getRemainingFireTicks() + at);
					helper.assertTrue(body.burning.getMaxHealth() - body.burning.getHealth() == (burnt + 19) / 20,
							"Health " + body.burning.getHealth() + at);
					helper.assertTrue(body.freezing.getTicksFrozen() == frozen, "Frost " + body.freezing.getTicksFrozen() + at);
				}
			}
			finally {
				for (Paced body : bodies) {
					RATES.remove(body.burning);
					RATES.remove(body.freezing);
					helper.setBlock(helper.relativePos(body.freezing.blockPosition()), Blocks.AIR);
					body.burning.discard();
					body.freezing.discard();
				}
			}
			helper.succeed();
		});
	}

	private static Pig pacedPig(GameTestHelper helper, BlockPos at, float rate) {
		Pig pig = EntityType.PIG.create(helper.getLevel());
		pig.setPos(Vec3.atBottomCenterOf(helper.absolutePos(at)));
		pig.removeAllGoals(goal -> true);
		pig.setPersistenceRequired();
		RATES.put(pig, rate);
		helper.assertTrue(helper.getLevel().addFreshEntity(pig), "Fixture: a pig could not enter the level");
		return pig;
	}

	private record Paced(float rate, Pig burning, Pig freezing) {}
}
