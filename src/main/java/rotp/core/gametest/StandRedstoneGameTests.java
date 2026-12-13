package rotp.core.gametest;

import java.util.Optional;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.interplay.InterplayConfig;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.customobjects.entity_projectile.ModdedProjectileEntity;
import rotp.core.customobjects.entity_projectile.TommyGunBulletEntity;
import rotp.core.impl.stands._entitybase.StandEntityPunchAbility.StandEntityPunch;
import rotp.core.impl.stands.hierophant.HGEmeraldEntity;
import rotp.core.init.ModGamerules;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.target.ActionTarget;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandRedstoneGameTests {
	private StandRedstoneGameTests() {}

	@GameTest(template = "empty", batch = "rotp_stand_redstone")
	public static void emeraldPressesWallButtonBeforeImpact(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		StandEntity stand = summon(scene, ModStands.HIEROPHANT_GREEN.get());
		BlockPos button = wallDevice(scene, Blocks.OAK_BUTTON.defaultBlockState());
		// Same user, same flight, different power source.
		fire(new TommyGunBulletEntity(stand.getUser(), scene.level), button, 2.5);
		helper.assertTrue(!scene.level.getBlockState(button).getValue(ButtonBlock.POWERED),
				"A non-Stand projectile pressed the button");
		HGEmeraldEntity emerald = new HGEmeraldEntity(stand, scene.level);
		fire(emerald, button, 2.5);
		helper.assertTrue(emerald.isRemoved() && scene.level.getBlockState(button).getValue(ButtonBlock.POWERED)
				&& scene.level.getBlockTicks().hasScheduledTick(button, Blocks.OAK_BUTTON),
				"The emerald must press the wooden button and still end on the supporting wall");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "rotp_stand_redstone")
	public static void emeraldVisitsLeverOnceAcrossTwoSegments(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		StandEntity stand = summon(scene, ModStands.HIEROPHANT_GREEN.get());
		BlockPos lever = wallDevice(scene, Blocks.LEVER.defaultBlockState());
		HGEmeraldEntity emerald = new HGEmeraldEntity(stand, scene.level);
		fire(emerald, lever, 1.875);
		helper.assertTrue(emerald.isAlive() && scene.level.getBlockState(lever).getValue(LeverBlock.POWERED),
				"The first segment ends inside the lever before hitting the wall");
		emerald.tick();
		helper.assertTrue(emerald.isRemoved() && scene.level.getBlockState(lever).getValue(LeverBlock.POWERED),
				"The same emerald toggled the lever again on its way out");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "rotp_stand_redstone")
	public static void punchTogglesLeverAndPulsesTarget(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		StandEntity stand = summon(scene, ModStands.STAR_PLATINUM.get());
		BlockPos lever = wallDevice(scene, Blocks.LEVER.defaultBlockState());
		ActionTarget target = new ActionTarget(lever, Direction.NORTH);
		StandEntityPunch.hitBlockTarget(target, scene.level, stand, true);
		helper.assertTrue(scene.level.getBlockState(lever).is(Blocks.LEVER)
				&& scene.level.getBlockState(lever).getValue(LeverBlock.POWERED), "The punch did not flip the lever");
		StandEntityPunch.hitBlockTarget(target, scene.level, stand, true);
		helper.assertTrue(!scene.level.getBlockState(lever).getValue(LeverBlock.POWERED), "Second punch left the lever on");
		BlockPos bullseye = scene.at(1, 2, 3);
		scene.level.setBlockAndUpdate(bullseye, Blocks.TARGET.defaultBlockState());
		StandEntityPunch.hitBlockTarget(new ActionTarget(bullseye, Direction.NORTH)
				.withClipPos(Optional.of(bullseye.getCenter().add(0.25, 0, -0.5))), scene.level, stand, true);
		BlockState state = scene.level.getBlockState(bullseye);
		helper.assertTrue(state.is(Blocks.TARGET) && state.getValue(BlockStateProperties.POWER) == 8
				&& scene.level.getBlockTicks().hasScheduledTick(bullseye, Blocks.TARGET),
				"An off-centre punch should make an eight-strength pulse, got " + state);
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "rotp_stand_redstone_off")
	public static void disablingStandRedstoneLeavesDevicesIdle(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		StandEntity stand = summon(scene, ModStands.HIEROPHANT_GREEN.get());
		BlockPos lever = wallDevice(scene, Blocks.LEVER.defaultBlockState());
		var feature = InterplayConfig.switchFor("stand_redstone");
		var breaking = scene.level.getGameRules().getRule(ModGamerules.BREAK_BLOCKS);
		boolean wasEnabled = feature.get();
		boolean wasBreaking = breaking.get();
		try {
			// Keep ordinary mining out of this check. The interaction itself does not require breaking permission.
			breaking.set(false, scene.server);
			feature.set(false);
			StandEntityPunch.hitBlockTarget(new ActionTarget(lever, Direction.NORTH), scene.level, stand, true);
			helper.assertTrue(!scene.level.getBlockState(lever).getValue(LeverBlock.POWERED),
					"Disabled Stand punches still use the lever");
			BlockPos button = wallDevice(scene, Blocks.OAK_BUTTON.defaultBlockState());
			fire(new HGEmeraldEntity(stand, scene.level), button, 2.5);
			helper.assertTrue(!scene.level.getBlockState(button).getValue(ButtonBlock.POWERED),
					"Disabled Stand shots still press the button");
			feature.set(true);
			fire(new HGEmeraldEntity(stand, scene.level), button, 2.5);
			helper.assertTrue(scene.level.getBlockState(button).getValue(ButtonBlock.POWERED),
					"Re-enabling device use must work with block destruction disabled");
		}
		finally {
			feature.set(wasEnabled);
			breaking.set(wasBreaking, scene.server);
		}
		helper.succeed();
	}

	private static StandEntity summon(WorldHistoryScene scene, StandType type) {
		ServerPlayer player = scene.player(0.5, 2.0, 1.5);
		StandPower power = PowerClass.STAND.attachGet(player);
		scene.afterTest(() -> {
			rotp.core.subsystems.uniqueness.StandUniqueness.releaseAll(scene.server, player.getUUID());
			rotp.core.subsystems.ServerDuplicateCounter.StandHolders.get(scene.server).setHeld(player.getUUID(), null);
		});
		scene.helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).status()
				== StandPowerTransitions.Status.APPLIED && type.summon(player, power), "Could not summon " + type.getId());
		StandEntity stand = power.getSummonedStandEntity();
		scene.helper.assertTrue(stand != null && stand.getUser() == player, "Missing linked Stand");
		stand.setPos(scene.at(1, 2, 1).getCenter());
		return stand;
	}

	private static BlockPos wallDevice(WorldHistoryScene scene, BlockState device) {
		BlockPos pos = scene.at(3, 2, 3);
		scene.level.setBlockAndUpdate(pos.south(), Blocks.STONE.defaultBlockState());
		scene.level.setBlockAndUpdate(pos, device.setValue(BlockStateProperties.ATTACH_FACE, AttachFace.WALL)
				.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
		scene.helper.assertTrue(scene.level.getBlockState(pos).is(device.getBlock()), "Missing device on wall");
		return pos;
	}

	private static void fire(ModdedProjectileEntity shot, BlockPos pos, double speed) {
		shot.setPos(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() - 1.0);
		shot.setDeltaMovement(0.0, 0.0, speed);
		shot.tick();
	}
}
