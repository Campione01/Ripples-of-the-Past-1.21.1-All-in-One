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
	public static void smallBodyBarrageBreaksDirtOnTheTenthHit(GameTestHelper helper) {
		barrage(helper, GameType.SURVIVAL, 1, 1);
		barrage(helper, GameType.SURVIVAL, 0.1, 10);
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void smallBodyBarrageKeepsOneHitForCreativeAndDisabledScaling(GameTestHelper helper) {
		barrage(helper, GameType.CREATIVE, 0.1, 1);
		ModConfigSpec.ConfigValue<Boolean> enabled = JojoModConfig.COMMON_SPEC.getValues()
				.get(List.of("standBodyScale", "smallBodyBlockBreaking"));
		boolean previous = enabled.get();
		try {
			enabled.set(false);
			barrage(helper, GameType.SURVIVAL, 0.1, 1);
		}
		finally {
			enabled.set(previous);
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void smallBodyHeavyBlastCannotFinishItsOwnPartialHit(GameTestHelper helper) {
		withDirt(helper, GameType.SURVIVAL, 0.5, (stand, pos) -> {
			ActionTarget target = new ActionTarget(pos, Direction.NORTH);
			StandEntityHeavyPunch.hitBlockAsHeavyPunch(target, helper.getLevel(), stand, true, null);
			checkDirt(helper, pos, 0.5F, "First half-size heavy punch and blast");
			StandEntityHeavyPunch.hitBlockAsHeavyPunch(target, helper.getLevel(), stand, true, null);
			checkDirt(helper, pos, 1, "Second half-size heavy punch and blast");
		});
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void smallBodyStandBlastUsesOwnersFloor(GameTestHelper helper) {
		ModConfigSpec.ConfigValue<Double> minimum = JojoModConfig.COMMON_SPEC.getValues()
				.get(List.of("standBodyScale", "smallBodyMinBreakFactor"));
		double previous = minimum.get();
		try {
			minimum.set(0.5);
			withDirt(helper, GameType.SURVIVAL, 0.1, (stand, pos) -> {
				ServerLevel level = helper.getLevel();
				Vec3 center = Vec3.atCenterOf(pos);
				Runnable blast = () -> level.explode(null, center.x, center.y, center.z, 1, Level.ExplosionInteraction.BLOCK);
				StandBlockBreaking.blast(stand.getUser(), blast);
				checkDirt(helper, pos, 0.5F, "Indirect Stand explosion");
				StandBlockBreaking.blast(stand, pos, blast);
				checkDirt(helper, pos, 0.5F, "Impact already counted");
				StandBlockBreaking.blast(stand, blast);
				checkDirt(helper, pos, 1, "Final Stand explosion");
			});
		}
		finally {
			minimum.set(previous);
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void smallBodyPunchCannotCrackProtectedDirt(GameTestHelper helper) {
		withDirt(helper, GameType.SURVIVAL, 0.1, (stand, pos) -> {
			ServerLevel level = helper.getLevel();
			// Enough for a shovel at full strength, below that tier with the combat stat penalty.
			stand.getUser().getAttribute(ModEntityAttributes.STAND_STRENGTH).setBaseValue(12);
			StandEntity.updateStandStatAttributes(stand, stand.getUser());
			var rule = level.getGameRules().getRule(ModGamerules.BREAK_BLOCKS);
			ActionTarget target = new ActionTarget(pos, Direction.NORTH);
			rule.set(false, level.getServer());
			StandEntityPunch.hitBlockTarget(target, level, stand, true);
			checkDirt(helper, pos, 0, "Punch with block breaking forbidden");
			rule.set(true, level.getServer());
			StandEntityPunch.hitBlockTarget(target, level, stand, true);
			checkDirt(helper, pos, 0.1F, "First permitted punch");
		});
		helper.succeed();
	}

	private static void barrage(GameTestHelper helper, GameType mode, double scale, int hitsToBreak) {
		withDirt(helper, mode, scale, (stand, pos) -> {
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
				for (int hit = 1; hit <= hitsToBreak; hit++) {
					actions.tick();
					String strike = mode + " barrage at scale " + scale + ", hit " + hit;
					ActionTarget target = barrage.punchedTarget;
					helper.assertTrue(stand.getCurStandAction() == barrage && barrage.getPhase() == ActionPhase.PERFORM
							&& barrage.hitsThisTick > 0 && target != null && target.getType() == ActionTarget.TargetType.BLOCK
							&& pos.equals(target.getBlockPos()), strike + " missed the dirt, target " + target);
					checkDirt(helper, pos, (float) hit / hitsToBreak, strike);
				}
			}
			finally {
				AbilityInput.keyRelease(BARRAGE_KEY, stand.getUser());
			}
		});
	}

	private static void checkDirt(GameTestHelper helper, BlockPos pos, float damage, String strike) {
		ServerLevel level = helper.getLevel();
		BlockState state = level.getBlockState(pos);
		helper.assertTrue(damage < 1 ? state.is(Blocks.DIRT) : state.isAir(), strike + " left " + state);
		float progress = ServerBlockDestroyTracker.getBlockDestroyProgress(level, pos);
		float expected = damage < 1 ? damage : 0;
		helper.assertTrue(Math.abs(progress - expected) < 1.0E-5F,
				strike + " left crack progress " + progress + ", expected " + expected);
	}

	private static void withDirt(GameTestHelper helper, GameType mode, double scale, BiConsumer<StandEntity, BlockPos> test) {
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
			// Dirt needs shovel tier even at the 20% stat floor. Keep the block within the reduced reach.
			user.getAttribute(ModEntityAttributes.STAND_STRENGTH).setBaseValue(25);
			user.getAttribute(ModEntityAttributes.STAND_SPEED).setBaseValue(28);
			StandEntity.updateStandStatAttributes(stand, user);
			power.setStamina(power.getMaxStamina());
			stand.updateStrengthMultipliers();
			user.getData(ModDataAttachmentTypes.PLAYER_BROADCASTED_SETTINGS.get()).standAttackTargetLock = true;
			level.getGameRules().getRule(ModGamerules.BREAK_BLOCKS).set(true, level.getServer());
			level.setBlock(pos, Blocks.DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
			helper.assertTrue(Math.abs(user.getScale() - scale) < 1.0E-5, "Unexpected user scale " + user.getScale());
			helper.assertTrue(StandEntityPunch.canStandBreakBlockByStrength(stand, level.getBlockState(pos), level, pos),
					"Star Platinum lacks the strength to break dirt at scale " + scale);
			test.accept(stand, pos);
		}
		finally {
			level.getGameRules().getRule(ModGamerules.BREAK_BLOCKS).set(oldRule, level.getServer());
			if (ServerBlockDestroyTracker.getBlockDestroyProgress(level, pos) > 0) {
				ServerBlockDestroyTracker.addBlockDestroyProgress(level, null, pos, Blocks.DIRT.defaultBlockState(), -1);
			}
			level.setBlock(pos, previous, Block.UPDATE_CLIENTS);
			level.getEntitiesOfClass(ItemEntity.class, block, item -> !existingDrops.contains(item) && item.getItem().is(Blocks.DIRT.asItem()))
					.forEach(Entity::discard);
			if (power != null && power.isSummoned()) type.forceUnsummon(user, power);
			user.discard();
		}
	}
}
