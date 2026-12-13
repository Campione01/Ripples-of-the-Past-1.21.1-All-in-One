package rotp.core.gametest;

import rotp.core.api.entity.LivingRevivalKind;
import rotp.core.core.JojoMod;
import rotp.core.impl.powers.vampirism.VampirismData;
import rotp.core.impl.powers.vampirism.VampirismState;
import rotp.core.impl.powers.vampirism.abilities.VampirismBloodGiftAbility;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.condition.AvailableAbilities;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.subsystems.target.ActionTarget;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class R775BloodGiftGameTests {
	private static final short KEY = 30;

	private R775BloodGiftGameTests() {}

	@GameTest(template = "empty", batch = "r775_blood_gift")
	public static void bloodGiftRespectsRevivalBlockAtCommit(GameTestHelper helper) {
		give(helper, Recipient.UNMARKED_DYING);
		give(helper, Recipient.MARKED_LIVING);
		give(helper, Recipient.MARKED_DYING);
		helper.succeed();
	}

	private enum Recipient { UNMARKED_DYING, MARKED_LIVING, MARKED_DYING }

	private static void give(GameTestHelper helper, Recipient scenario) {
		Player donor = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		Player target = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		try {
			BlockPos pos = helper.absolutePos(BlockPos.ZERO).above(40);
			donor.moveTo(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D, 0.0F, 0.0F);
			target.moveTo(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 2.0D, 180.0F, 0.0F);
			donor.setNoGravity(true);
			target.setNoGravity(true);
			helper.assertTrue(helper.getLevel().addFreshEntity(donor) && helper.getLevel().addFreshEntity(target),
					"Could not add the Blood Gift players");
			PlayerPower power = PowerClass.PLAYER_POWER.attachGet(donor);
			PlayerPower receiving = PowerClass.PLAYER_POWER.attachGet(target);
			helper.assertTrue(power.trySetPowerType(ModPlayerPowers.VAMPIRISM.get()) && !receiving.hasPower(),
					"Blood Gift needs a vampire and an ordinary player");
			VampirismData data = PlayerPower.getPowerData(donor, ModPlayerPowers.VAMPIRISM).orElseThrow();
			VampirismState.get(donor).blood().setCurrent(350.0F);
			data.setBloodLevel(350.0F);
			target.setHealth(6.0F);
			float donorHealth = donor.getHealth();
			var ability = power.getAbility("vampirism_blood_gift");
			LivingComponentAction component = LivingComponentAction.getComponent(donor);
			component.entityAim.setTarget(new ActionTarget(target));
			try {
				AvailableAbilities available = new AvailableAbilities();
				available.update(power, power.getMoveset());
				helper.assertTrue(ability instanceof VampirismBloodGiftAbility
						&& AbilityInput.withConditionCheck(available.getContextVariationContainer(ability), donor, InputMethod.HOLD),
						"Registered Blood Gift was not admitted");
				var input = AbilityInput.keyPress(KEY, ability, donor, null, InputMethod.HOLD,
						0.0F, BufferingState.clickOnly(), ability.getAbilityId());
				var gift = component.getAction();
				helper.assertTrue(input != null && input.action == gift && gift instanceof VampirismBloodGiftAbility.BloodGiftInstance,
						"The hold did not start Blood Gift");
				for (int tick = 0; tick < 59; tick++) {
					component.tick();
				}
				helper.assertTrue(component.getAction() == gift && gift.getPhase() == ActionPhase.WINDUP
						&& gift.getPhaseTick() == 59 && data.getBloodLevel() == 55.0F && donor.getHealth() == donorHealth
						&& !receiving.hasPower() && target.getHealth() == 6.0F, "Expected 59 paid ticks before conversion");

				// Change eligibility after the paid windup, with the same server aim and held input.
				if (scenario != Recipient.UNMARKED_DYING) {
					R775RevivalFixtures.block(target, LivingRevivalKind.VAMPIRE_BLOOD_GIFT);
				}
				if (scenario != Recipient.MARKED_LIVING) {
					target.kill();
					target.tick();
					helper.assertTrue(target.isDeadOrDying() && !target.isRemoved() && target.deathTime > 0,
							"Blood Gift needs a dead recipient still present in the level");
				}
				int deathTime = target.deathTime;
				component.tick();
				if (scenario == Recipient.MARKED_DYING) {
					helper.assertTrue(target.getHealth() == 0.0F && target.deathTime == deathTime && !receiving.hasPower()
							&& donor.getHealth() == donorHealth && data.getBloodLevel() == 55.0F,
							"Blocked Blood Gift changed death progress, converted the recipient or charged the donor again");
				}
				else {
					helper.assertTrue(receiving.getPowerType() == ModPlayerPowers.VAMPIRISM.get()
							&& !PlayerPower.getPowerData(target, ModPlayerPowers.VAMPIRISM).orElseThrow().isVampireAtFullPower()
							&& target.isAlive() && target.deathTime == 0 && donor.getHealth() == donorHealth - 10.0F,
							"Blood Gift did not complete for " + scenario);
					if (scenario == Recipient.MARKED_LIVING) {
						helper.assertTrue(target.getHealth() == target.getMaxHealth(), "Revival block prevented ordinary healing");
					}
				}
			}
			finally {
				AbilityInput.keyRelease(KEY, donor);
				component.entityAim.setTarget(ActionTarget.EMPTY);
				component.setAction(null, donor, SyncType.NO_SYNC);
			}
		}
		finally {
			target.discard();
			donor.discard();
		}
	}
}
