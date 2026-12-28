package rotp.core.gametest;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;

import rotp.core.api.hamon.HamonTargetRedirects;
import rotp.core.core.JojoMod;
import rotp.core.impl.powers.hamon.abilities.HamonAbilityHelpers;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.target.ActionTarget.TargetType;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * R775: a conductor lying over the ground (the Beach Boy line) is aimed at with the ground right behind it, a block
 * aim, which the redirect never looked through. A provider that takes the aim's clearance conducts from a medium in
 * front of the aimed block, never from one behind it; one that cannot tell is still asked for empty aims only.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HamonConductorBlockAimGameTests {
	private HamonConductorBlockAimGameTests() {}

	@GameTest(template = "empty")
	public static void aConductorInFrontOfTheAimedBlockConductsAndOneBehindItDoesNot(GameTestHelper helper) {
		Player user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		Vec3 feet = helper.absoluteVec(new Vec3(1.5D, 1.0D, 1.5D));
		// facing south along +z, level: the eyes are in the row of blocks at relative y 2
		user.moveTo(feet.x, feet.y, feet.z, 0.0F, 0.0F);
		user.setYHeadRot(0.0F);
		BlockPos wall = helper.absolutePos(new BlockPos(1, 2, 3));
		helper.setBlock(new BlockPos(1, 2, 3), Blocks.STONE);
		// the conducted endpoints only need to exist: above the cell, clear of the cells beside it
		ArmorStand endpoint = helper.spawn(EntityType.ARMOR_STAND, new BlockPos(1, 6, 1));
		ArmorStand emptyAimEndpoint = helper.spawn(EntityType.ARMOR_STAND, new BlockPos(1, 8, 1));
		endpoint.setNoGravity(true);
		emptyAimEndpoint.setNoGravity(true);
		double[] contact = { 1.0D };
		boolean[] clearanceOn = { true };
		HamonTargetRedirects.ClearanceRedirect conductor = (who, current, clearance) ->
				who == user && clearanceOn[0] && contact[0] <= clearance ? new ActionTarget(endpoint) : null;
		BiFunction<LivingEntity, Entity, ActionTarget> emptyAimOnly = (who, current) ->
				who == user && !clearanceOn[0] ? new ActionTarget(emptyAimEndpoint) : null;
		HamonTargetRedirects.registerWithClearance(conductor);
		HamonTargetRedirects.register(emptyAimOnly);
		List<String> failures = new ArrayList<>();
		try {
			double clearance = HamonTargetRedirects.clearance(user, wall);
			helper.assertTrue(Math.abs(clearance - 1.5D) < 0.01D, "premise: the stone is not 1.5 blocks before the eyes: "
					+ clearance);
			ActionTarget block = new ActionTarget(wall, Direction.NORTH);

			check(failures, HamonTargetRedirects.aim(user, block), endpoint,
					"a conductor 1 block away, in front of the aimed stone, did not conduct");
			LivingComponentAction.getComponent(user).entityAim.setTarget(block);
			check(failures, HamonAbilityHelpers.getAimTarget(user, helper.getLevel()), endpoint,
					"a Hamon technique aimed at the stone did not take the conductor in front of it");
			contact[0] = 2.5D;
			check(failures, HamonTargetRedirects.aim(user, block), null,
					"a conductor 2.5 blocks away, behind the aimed stone, conducted through it");
			check(failures, HamonTargetRedirects.aim(user, ActionTarget.EMPTY), endpoint,
					"a conductor 2.5 blocks away no longer conducts for an empty aim");
			// a living entity looks where its head turns
			user.setYHeadRot(180.0F);
			contact[0] = 0.5D;
			check(failures, HamonTargetRedirects.aim(user, block), null,
					"a block the user no longer looks at let a conductor through");
			user.setYHeadRot(0.0F);

			clearanceOn[0] = false;
			check(failures, HamonTargetRedirects.aim(user, block), null,
					"a provider that cannot tell a medium behind the aimed block was asked for a block aim");
			check(failures, HamonTargetRedirects.aim(user, ActionTarget.EMPTY), emptyAimEndpoint,
					"a provider registered without the clearance no longer conducts for an empty aim");
		}
		finally {
			LivingComponentAction.getComponent(user).entityAim.setTarget(ActionTarget.EMPTY);
			unregister("CLEARANCE_REDIRECTS", conductor);
			unregister("REDIRECTS", emptyAimOnly);
			endpoint.discard();
			emptyAimEndpoint.discard();
			user.discard();
			helper.setBlock(new BlockPos(1, 2, 3), Blocks.AIR);
		}
		helper.assertTrue(failures.isEmpty(), String.join("; ", failures));
		helper.succeed();
	}

	// null: the aim must stay the block
	private static void check(List<String> failures, ActionTarget aim, LivingEntity expected, String message) {
		boolean ok = expected == null ? aim.getType() == TargetType.BLOCK
				: aim.getType() == TargetType.ENTITY && aim.getEntity() == expected;
		if (!ok) {
			failures.add(message + " (" + aim.getType() + ")");
		}
	}

	private static void unregister(String list, Object provider) {
		try {
			Field field = HamonTargetRedirects.class.getDeclaredField(list);
			field.setAccessible(true);
			((List<?>) field.get(null)).remove(provider);
		}
		catch (ReflectiveOperationException e) {
			throw new IllegalStateException("Could not remove the test's conductor from " + list, e);
		}
	}
}
