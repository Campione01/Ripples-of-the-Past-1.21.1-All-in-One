package rotp.core.gametest;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.impl.powers.pillarman.PillarmanMode;
import rotp.core.impl.stands._entitybase.StandEntityPunchAbility;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.subsystems.target.ActionTarget;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MultipartPowerGameTests {
	private static final short KEY = 71;

	private MultipartPowerGameTests() {}

	@GameTest(template = "empty", batch = "multipart_power")
	public static void multipartAbsorptionIgnoresDragonPartId(GameTestHelper helper) {
		var level = helper.getLevel();
		Vec3 feet = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 12, 1)));
		new GameTestChunkTickets(helper).hold(feet.add(-10, 0, -10), feet.add(10, 0, 10));
		var user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		var slot = LivingComponentAction.getComponent(user);
		var standPower = PowerClass.STAND.attachGet(user);
		var cow = EntityType.COW.create(level);
		var dragon = EntityType.ENDER_DRAGON.create(level);
		try {
			user.moveTo(feet.x, feet.y, feet.z, 0, 0);
			cow.setPos(feet.add(0, 0, 1.5));
			helper.assertTrue(level.addFreshEntity(user) && level.addFreshEntity(cow), "Could not add absorption control");
			var power = PowerClass.PLAYER_POWER.attachGet(user);
			power.setPowerType(ModPlayerPowers.PILLAR_MAN.get());
			var data = PlayerPower.getPowerData(user, ModPlayerPowers.PILLAR_MAN).orElseThrow();
			data.setEvolutionStage(2, user);
			data.setMode(PillarmanMode.NONE, user);
			data.setEnergy(user, 100);
			var absorption = power.getAbility("pillarman_absorption");
			slot.setUserAimFromClient(wireTarget(cow));
			var held = AbilityInput.keyPress(KEY, absorption, user, null, InputMethod.HOLD,
					0, BufferingState.clickOnly(), absorption.getAbilityId());
			helper.assertTrue(held != null && held.action == slot.getAction(), "Absorption did not start on the cow");
			float initial = data.getEnergy();
			slot.tick();
			helper.assertTrue(data.getEnergy() > initial && cow.getHealth() < cow.getMaxHealth(),
					"A held absorption tick must drain the ordinary control");
			cow.discard();

			// The parent is in reach too. A mistaken lookup can award energy even when dragon health stays full.
			dragon.setPos(feet.add(0, 0, 2));
			helper.assertTrue(level.addFreshEntity(dragon), "Could not add the vanilla dragon");
			for (var part : dragon.getSubEntities()) {
				part.setPos(dragon.position());
			}
			dragon.head.setPos(feet.add(1.5, 0, 0));
			int id = dragon.head.getId();
			helper.assertTrue(level.getEntity(id) == null && level.getPartEntities().contains(dragon.head),
					"The head must be a live part outside the ordinary id lookup");
			slot.setUserAimFromClient(wireTarget(dragon.head));
			float before = data.getEnergy();
			slot.tick();
			helper.assertTrue(data.getEnergy() == before,
					"Absorption gained energy from a dragon part id: " + before + " -> " + data.getEnergy());
			helper.assertTrue(slot.getAction() == held.action && slot.entityAim.isClientEntityMissing()
					&& LivingComponentAction.getAimTarget(user).getType() == ActionTarget.TargetType.EMPTY
					&& new ActionTarget(id, level).getType() == ActionTarget.TargetType.EMPTY
					&& wireTarget(dragon.head).resolveEntityId(level) == ActionTarget.EMPTY,
					"An ordinary power resolved a dragon part id or lost its paused hold");

			// Off the crosshair, only the received aim can supply the head to a Stand attack.
			var type = ModStands.STAR_PLATINUM.get();
			helper.assertTrue(StandPowerTransitions.insert(standPower, new StandInstance(type)).applied()
					&& type.summon(user, standPower), "Could not summon Star Platinum");
			var stand = standPower.getSummonedStandEntity();
			stand.summonLockTicks = 0;
			stand.gradualSummonWeaknessTicks = 0;
			var pressed = StandEntityPunchAbility.pressTarget(stand, ActionTarget.EMPTY);
			helper.assertTrue(pressed.getEntity() == dragon.head && pressed.copy().resolveEntityId(level).getEntity() == dragon.head,
					"The Stand attack lost the part aimed at by its user");
			helper.assertTrue(LivingComponentAction.getAimTarget(user).getType() == ActionTarget.TargetType.EMPTY,
					"The Stand attack exposed its part to the user's other power");
		}
		finally {
			AbilityInput.keyRelease(KEY, user);
			slot.entityAim.setTarget(ActionTarget.EMPTY);
			slot.setAction(null, user, SyncType.NO_SYNC);
			if (standPower.isSummoned()) {
				ModStands.STAR_PLATINUM.get().forceUnsummon(user, standPower);
			}
			dragon.discard();
			cow.discard();
			user.discard();
		}
		helper.succeed();
	}

	private static ActionTarget wireTarget(Entity entity) {
		FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
		try {
			ActionTarget.STREAM_CODEC_UNRESOLVED_ENTITY_ID.encode(buffer, new ActionTarget(entity));
			return ActionTarget.STREAM_CODEC_UNRESOLVED_ENTITY_ID.decode(buffer);
		}
		finally {
			buffer.release();
		}
	}
}
