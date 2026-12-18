package rotp.core.gametest;

import java.util.List;
import java.util.function.BiConsumer;

import rotp.core.JojoModConfig;
import rotp.core.api.stand.StandBlockBreaking;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.impl.stands._entitybase.StandEntityBarrageAbility.StandEntityBarrage;
import rotp.core.impl.stands._entitybase.StandEntityHeavyPunchAbility.StandEntityHeavyPunch;
import rotp.core.impl.stands._entitybase.StandEntityPunchAbility.StandEntityPunch;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModEntityAttributes;
import rotp.core.init.ModGamerules;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.ServerBlockDestroyTracker;
import rotp.core.subsystems.target.ActionTarget;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("rotp_body_scale")
@PrefixGameTestTemplate(false)
public final class SmallBodyStandBreakingGameTests {
	private static final short BARRAGE_KEY = 117;

	private SmallBodyStandBreakingGameTests() {}

	@GameTest(template = "empty")
	public static void smallBodyLightPunchChecksEachPowerThreshold(GameTestHelper helper) {
		checkPowerThreshold(helper, Blocks.DIRT, 11);
		checkPowerThreshold(helper, Blocks.OAK_SLAB, 8);
		checkPowerThreshold(helper, Blocks.WHITE_CARPET, 5);
		helper.succeed();
	}

	private static void checkPowerThreshold(GameTestHelper helper, Block block, int threshold) {
		// Speed stays A. Move power from half a point below the threshold to the threshold itself.
		withBlock(helper, GameType.SURVIVAL, 0.5, block, threshold * 2 - 1, 28, (stand, pos) -> {
			ActionTarget target = new ActionTarget(pos, Direction.NORTH);
			StandEntityPunch.hitBlockTarget(target, helper.getLevel(), stand, true);
			checkBlock(helper, pos, block, 0, block + " below power " + threshold);
			setStats(stand, threshold * 2, 28);
			StandEntityPunch.hitBlockTarget(target, helper.getLevel(), stand, true);
			checkBlock(helper, pos, block, 1, block + " at power " + threshold);
		});
	}

	@GameTest(template = "empty")
	public static void smallBodyBarrageUsesSpeedRanksAtPowerB(GameTestHelper helper) {
		// B to D gives 0.4 / 0.8 per hit. A to A still breaks dirt in one hit.
		barrage(helper, GameType.SURVIVAL, 0.5, 22, 11, 0.5F, 1);
		barrage(helper, GameType.SURVIVAL, 0.5, 22, 28, 1);
		// The 20% Stand stat floor keeps power at B (12) and speed at D (5.6).
		barrage(helper, GameType.SURVIVAL, 0.1, 60, 28, 0.4F, 0.8F, 1);
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void smallBodyBarrageCannotCrackDirtBelowPowerB(GameTestHelper helper) {
		barrage(helper, GameType.SURVIVAL, 0.5, 21, 28, 0, 0);
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void smallBodyBarrageKeepsOriginalBreakingOutsideRankRule(GameTestHelper helper) {
		barrage(helper, GameType.SURVIVAL, 1, 10, 11, 1);
		barrage(helper, GameType.SURVIVAL, 1.5, 6, 11, 1);
		barrage(helper, GameType.CREATIVE, 0.5, 20, 11, 1);
		ModConfigSpec.ConfigValue<Boolean> enabled = JojoModConfig.COMMON_SPEC.getValues()
				.get(List.of("standBodyScale", "smallBodyBlockBreaking"));
		boolean previous = enabled.get();
		try {
			enabled.set(false);
			barrage(helper, GameType.SURVIVAL, 0.5, 20, 11, 1);
		}
		finally {
			enabled.set(previous);
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void smallBodyHeavyBlastCannotFinishItsOwnPartialHit(GameTestHelper helper) {
		withBlock(helper, GameType.SURVIVAL, 0.5, Blocks.DIRT, 22, 16, (stand, pos) -> {
			ActionTarget target = new ActionTarget(pos, Direction.NORTH);
			StandEntityHeavyPunch.hitBlockAsHeavyPunch(target, helper.getLevel(), stand, true, null);
			checkBlock(helper, pos, Blocks.DIRT, 0.6F, "First heavy punch and blast at speed A to C");
			StandEntityHeavyPunch.hitBlockAsHeavyPunch(target, helper.getLevel(), stand, true, null);
			checkBlock(helper, pos, Blocks.DIRT, 1, "Second heavy punch and blast");
		});
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void smallBodyStandBlastUsesOwnerPowerAndSpeedRanks(GameTestHelper helper) {
		withBlock(helper, GameType.SURVIVAL, 0.5, Blocks.DIRT, 21, 28, (stand, pos) -> {
			ServerLevel level = helper.getLevel();
			Vec3 center = Vec3.atCenterOf(pos);
			Runnable blast = () -> level.explode(null, center.x, center.y, center.z, 1, Level.ExplosionInteraction.BLOCK);
			StandBlockBreaking.blast(stand.getUser(), blast);
			checkBlock(helper, pos, Blocks.DIRT, 0, "Indirect Stand explosion below power B with speed A");
			setStats(stand, 22, 22);
			StandBlockBreaking.blast(stand.getUser(), blast);
			checkBlock(helper, pos, Blocks.DIRT, 0.8F, "Indirect Stand explosion at speed A to B");
			StandBlockBreaking.blast(stand, pos, blast);
			checkBlock(helper, pos, Blocks.DIRT, 0.8F, "Impact already counted");
			StandBlockBreaking.blast(stand, blast);
			checkBlock(helper, pos, Blocks.DIRT, 1, "Final Stand explosion");
		});
		helper.succeed();
	}

	// R775: the rank filter keeps the air around a fiery blast, where vanilla's finalizeExplosion lights the fire
	@GameTest(template = "empty")
	public static void smallBodyStandBlastKeepsTheAirItsFireLandsIn(GameTestHelper helper) {
		withBlock(helper, GameType.SURVIVAL, 0.5, Blocks.DIRT, 21, 28, (stand, pos) -> {
			BlockPos air = pos.above();
			helper.assertTrue(helper.getLevel().getBlockState(air).isAir(), "premise: no air above the dirt");
			Vec3 center = Vec3.atCenterOf(pos);
			Explosion explosion = new Explosion(helper.getLevel(), null, center.x, center.y, center.z, 1.0F, true,
					Explosion.BlockInteraction.DESTROY, List.of(pos, air));
			StandBlockBreaking.filterExplosion(explosion, new StandBlockBreaking.Blast(stand, null));
			helper.assertFalse(explosion.getToBlow().contains(pos), "premise: a power C blast kept dirt a small body may not break");
			helper.assertTrue(explosion.getToBlow().contains(air), "a small user's fiery Stand blast lost the air its fire lands in");
		});
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void smallBodyPunchCannotCrackProtectedDirt(GameTestHelper helper) {
		withBlock(helper, GameType.SURVIVAL, 0.5, Blocks.DIRT, 22, 9, (stand, pos) -> {
			ServerLevel level = helper.getLevel();
			var rule = level.getGameRules().getRule(ModGamerules.BREAK_BLOCKS);
			ActionTarget target = new ActionTarget(pos, Direction.NORTH);
			rule.set(false, level.getServer());
			StandEntityPunch.hitBlockTarget(target, level, stand, true);
			checkBlock(helper, pos, Blocks.DIRT, 0, "Punch with block breaking forbidden");
			rule.set(true, level.getServer());
			StandEntityPunch.hitBlockTarget(target, level, stand, true);
			checkBlock(helper, pos, Blocks.DIRT, 1F / 3, "First permitted punch at speed C to E");
		});
		helper.succeed();
	}

	private static void barrage(GameTestHelper helper, GameType mode, double scale, double strength, double speed,
			float... expectedProgress) {
		withBlock(helper, mode, scale, Blocks.DIRT, strength, speed, (stand, pos) -> {
			StandPower power = stand.getUserPower();
			LivingComponentAction actions = LivingComponentAction.getComponent(stand);
			actions.entityAim.setTarget(new ActionTarget(pos, Direction.NORTH));
			Ability base = power.getAbility("barrage");
			var selected = power.updateAvailableMoves().getContextVariationContainer(base);
			helper.assertTrue(selected != null && AbilityInput.withConditionCheck(selected, stand.getUser(), InputMethod.HOLD),
					"Star Platinum could not start its barrage at scale " + scale);
			BufferingState input = BufferingState.clickOnly();
			try {
				var held = AbilityInput.keyPress(BARRAGE_KEY, selected.ability, stand.getUser(), null, InputMethod.HOLD,
						0, input, base.getAbilityId());
				helper.assertTrue(input.isActionSuccess && held != null && held.action instanceof StandEntityBarrage,
						"The held ability did not start a barrage");
				StandEntityBarrage barrage = (StandEntityBarrage) held.action;
				// A positive barrage tick calls hitBlock once, even when it represents several swings.
				for (int hit = 1; hit <= expectedProgress.length; hit++) {
					actions.tick();
					String strike = mode + " barrage at scale " + scale + ", power " + strength
							+ ", speed " + speed + ", hit " + hit;
					ActionTarget target = barrage.punchedTarget;
					helper.assertTrue(stand.getCurStandAction() == barrage && barrage.getPhase() == ActionPhase.PERFORM
							&& barrage.hitsThisTick > 0 && target != null && target.getType() == ActionTarget.TargetType.BLOCK
							&& pos.equals(target.getBlockPos()), strike + " missed the dirt, target " + target);
					checkBlock(helper, pos, Blocks.DIRT, expectedProgress[hit - 1], strike);
				}
			}
			finally {
				AbilityInput.keyRelease(BARRAGE_KEY, stand.getUser());
			}
		});
	}

	private static void checkBlock(GameTestHelper helper, BlockPos pos, Block block, float damage, String strike) {
		ServerLevel level = helper.getLevel();
		BlockState state = level.getBlockState(pos);
		helper.assertTrue(damage < 1 ? state.is(block) : state.isAir(), strike + " left " + state);
		float progress = ServerBlockDestroyTracker.getBlockDestroyProgress(level, pos);
		float expected = damage < 1 ? damage : 0;
		helper.assertTrue(Math.abs(progress - expected) < 1.0E-5F,
				strike + " left crack progress " + progress + ", expected " + expected);
	}

	private static void setStats(StandEntity stand, double strength, double speed) {
		var user = stand.getUser();
		user.getAttribute(ModEntityAttributes.STAND_STRENGTH).setBaseValue(strength);
		user.getAttribute(ModEntityAttributes.STAND_SPEED).setBaseValue(speed);
		StandEntity.updateStandStatAttributes(stand, user);
	}

	private static void withBlock(GameTestHelper helper, GameType mode, double scale, Block target, double strength,
			double speed, BiConsumer<StandEntity, BlockPos> test) {
		ServerLevel level = helper.getLevel();
		BlockPos pos = helper.absolutePos(new BlockPos(2, 8, 3));
		BlockState previous = level.getBlockState(pos);
		AABB block = new AABB(pos);
		List<ItemEntity> existingDrops = level.getEntitiesOfClass(ItemEntity.class, block);
		boolean oldRule = level.getGameRules().getBoolean(ModGamerules.BREAK_BLOCKS);
		Player user = GameTestPlayers.makeServerMockPlayer(helper, mode);
		StandPower power = null;
		var type = ModStands.STAR_PLATINUM.get();
		try {
			user.getAbilities().instabuild = mode.isCreative();
			user.getAttribute(Attributes.SCALE).setBaseValue(scale);
			user.refreshDimensions();
			Vec3 centre = Vec3.atCenterOf(pos);
			user.moveTo(centre.x, centre.y - user.getEyeHeight(), centre.z - 1, 0, 0);
			user.setYHeadRot(0);
			helper.assertTrue(level.addFreshEntity(user), "Could not add the Stand user");
			power = PowerClass.STAND.attachGet(user);
			helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).status()
					== StandPowerTransitions.Status.APPLIED, "Could not grant Star Platinum");
			power.setResolveLevel(2);
			helper.assertTrue(type.summon(user, power), "Could not summon Star Platinum");
			StandEntity stand = power.getSummonedStandEntity();
			helper.assertTrue(stand != null && stand.getUser() == user, "Missing linked Star Platinum");
			stand.summonLockTicks = 0;
			stand.gradualSummonWeaknessTicks = 0;
			stand.setCanFollowUser(false);
			stand.moveTo(centre.x, centre.y - stand.getEyeHeight(), centre.z - 1, 0, 0);
			stand.setYHeadRot(0);
			setStats(stand, strength, speed);
			power.setStamina(power.getMaxStamina());
			stand.updateStrengthMultipliers();
			user.getData(ModDataAttachmentTypes.PLAYER_BROADCASTED_SETTINGS.get()).standAttackTargetLock = true;
			level.getGameRules().getRule(ModGamerules.BREAK_BLOCKS).set(true, level.getServer());
			level.setBlock(pos, target.defaultBlockState(), Block.UPDATE_CLIENTS);
			helper.assertTrue(Math.abs(user.getScale() - scale) < 1.0E-5, "Unexpected user scale " + user.getScale());
			helper.assertTrue(level.getBlockState(pos).is(target), "Missing target " + target);
			test.accept(stand, pos);
		}
		finally {
			level.getGameRules().getRule(ModGamerules.BREAK_BLOCKS).set(oldRule, level.getServer());
			if (ServerBlockDestroyTracker.getBlockDestroyProgress(level, pos) > 0) {
				ServerBlockDestroyTracker.addBlockDestroyProgress(level, null, pos, target.defaultBlockState(), -1);
			}
			level.setBlock(pos, previous, Block.UPDATE_CLIENTS);
			level.getEntitiesOfClass(ItemEntity.class, block,
					item -> !existingDrops.contains(item) && item.getItem().is(target.asItem()))
					.forEach(Entity::discard);
			if (power != null && power.isSummoned()) type.forceUnsummon(user, power);
			user.discard();
		}
	}
}
