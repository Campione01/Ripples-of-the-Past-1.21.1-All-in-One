package rotp.core.gametest;

import rotp.core.core.JojoMod;
import rotp.core.impl.stands._entitybase.StandEntityBarrageAbility;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.ability.input.InputKeyId;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.LivingComponentAction;

import net.minecraft.commands.arguments.EntityAnchorArgument.Anchor;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BarrageAdmissionGameTests {
	private static final short KEY = InputKeyId.keyboardMouse(2, 0);

	private BarrageAdmissionGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void directionalBarrageNeedsItsFirstTickBeforeTakingTheHold(GameTestHelper helper) {
		StandTaskTargetOffsetGameTests.withStand(helper, "star_platinum", scene -> {
			var user = scene.user();
			var stand = scene.stand();
			var power = scene.power();
			var barrage = power.getAbility("barrage");
			helper.assertTrue(barrage instanceof StandEntityBarrageAbility && !power.isStaminaInfinite(),
					"Expected Star Platinum's barrage with finite stamina");
			stand.summonLockTicks = 0;
			user.getData(ModDataAttachmentTypes.PLAYER_BROADCASTED_SETTINGS.get()).standAttackTargetLock = false;
			var target = scene.cow(new Vec3(0, 0, 1.5));
			user.lookAt(Anchor.EYES, target.getBoundingBox().getCenter());
			ItemStack item = new ItemStack(Items.APPLE, 2);
			user.setItemInHand(InteractionHand.MAIN_HAND, item.copy());
			int cooldowns = power.getAbilityCooldownSets(barrage.name());
			float price = power.getStaminaCostShare(4.0F);
			float shortBar = Math.nextDown(price);
			power.setStamina(shortBar);
			try {
				var refused = BufferingState.clickCanBuffer();
				var hold = AbilityInput.keyPress(KEY, barrage, user, null, InputMethod.HOLD, 0, refused, barrage.getAbilityId());
				helper.assertTrue(hold == null && !refused.isActionSuccess && !refused.shouldBuffer
						&& stand.getCurStandAction() == null && target.getHealth() == target.getMaxHealth(),
						"A short bar started or queued a directional barrage");
				helper.assertTrue(power.getStamina() == shortBar && !power.isAbilityOnCooldown(barrage.name())
						&& power.getAbilityCooldownSets(barrage.name()) == cooldowns && ItemStack.matches(item, user.getMainHandItem()),
						"The refused barrage spent stamina, changed its cooldown or took an item");

				power.setStamina(price);
				var pressed = BufferingState.clickCanBuffer();
				AbilityInput.keyPress(KEY, barrage, user, null, InputMethod.HOLD, 0, pressed, barrage.getAbilityId());
				var action = stand.getCurStandAction();
				helper.assertTrue(pressed.isActionSuccess && StandEntityBarrageAbility.isDirectionalBarrage(stand, action)
						&& AbilityInput.isHeldByKey(user, action) && power.getStamina() == price,
						"Exactly one tick's price did not start the held barrage without an advance charge");
				var actions = LivingComponentAction.getComponent(stand);
				actions.tick();
				float gain = power.getStaminaTickGain();
				power.tick();
				helper.assertTrue(action.getPhase() == ActionPhase.PERFORM && Math.abs(power.getStamina() - gain) < 0.001F,
						"The accepted barrage did not pay exactly one tick");

				power.setStamina(shortBar);
				float health = target.getHealth();
				actions.tick();
				helper.assertTrue(action.getPhase() == ActionPhase.RECOVERY && power.getStamina() == 0
						&& stand.barrageHits == 0 && target.getHealth() == health,
						"A running barrage must still exhaust the bar and recover before an unpaid hit");
			}
			finally {
				AbilityInput.keyRelease(KEY, user);
			}
		});
		helper.succeed();
	}
}
