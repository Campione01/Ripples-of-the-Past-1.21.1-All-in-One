package rotp.core.gametest;

import java.util.List;

import rotp.core.core.JojoMod;
import rotp.core.customobjects.entity_projectile.ModdedProjectileEntity;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.hamon.HamonSkill;
import rotp.core.impl.powers.hamon.ModHamonSkills;
import rotp.core.impl.powers.hamon.entity.HamonBubbleBarrierEntity;
import rotp.core.impl.powers.hamon.entity.HamonBubbleCutterEntity;
import rotp.core.impl.powers.hamon.entity.HamonProjectileShieldEntity;
import rotp.core.init.ModItems;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.item.BubbleGlovesItem;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.condition.AvailableAbilities;
import rotp.core.powersystem.ability.condition.AvailableAbilities.AbilityConditionCheck;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.playerpower.PlayerPower;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HamonPaymentGameTests {
	private static final short KEY = 9;

	private HamonPaymentGameTests() {}

	@GameTest(template = "empty")
	public static void healingUsesTheLastPointOfBreath(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, "hamon_healing", ModHamonSkills.HEALING.get(), InputMethod.HOLD)) {
			f.user.setHealth(10.0F);
			f.hamon.setBreathStability(0);
			f.refused("no_energy_hamon");
			helper.assertTrue(!f.user.hasEffect(MobEffects.REGENERATION), "Refused Healing started regeneration");
			f.hamon.setBreathStability(1);
			f.start();
			f.tick(1);
			var regen = f.user.getEffect(MobEffects.REGENERATION);
			helper.assertTrue(f.hamon.getEnergy() == 0 && f.hamon.getBreathStability() == 0
					&& regen != null && regen.getDuration() == 51 && regen.getAmplifier() == 0,
					"The last breath did not buy Healing's initial 51 ticks of regeneration");
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void rebuffChecksThePressAndPaysOnContact(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, "rebuff_overdrive", ModHamonSkills.REBUFF_OVERDRIVE.get(), InputMethod.CLICK)) {
			f.hamon.setBreathStability(0);
			f.refused("no_energy_hamon");
			f.hamon.setBreathStability(1);
			EntityActionInstance action = f.start();
			f.tick(7);
			helper.assertTrue(action.getPhase() == ActionPhase.WINDUP && f.hamon.getBreathStability() == 1,
					"Rebuff took the last breath before a hit");
			f.hamon.setBreathStability(0);
			helper.assertTrue(f.press().conditionCheck.isPositive() && action.isOver() && f.hamon.getAbilityCooldown(f.name) == 25,
					"An empty bar prevented cancelling Rebuff halfway through the windup");
		}
		try (Fixture f = new Fixture(helper, "rebuff_overdrive", ModHamonSkills.REBUFF_OVERDRIVE.get(), InputMethod.CLICK)) {
			f.hamon.setHamonStatPoints(HamonData.HamonStat.CONTROL, HamonData.pointsAtLevel(10), true, true);
			f.hamon.setBreathStability(f.hamon.getMaxBreathStability());
			f.hamon.setEnergy(1200);
			EntityActionInstance action = f.start();
			f.tick(8);
			helper.assertTrue(f.hamon.getEnergy() == 1200, "Rebuff charged before contact");
			Husk attacker = helper.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(2, 2, 4));
			try {
				attacker.moveTo(f.user.getX(), f.user.getY(), f.user.getZ() + 1.5D, 180, 0);
				f.user.hurt(helper.getLevel().damageSources().mobAttack(attacker), 3.0F);
				helper.assertTrue(action.getPhase() == ActionPhase.PERFORM && attacker.getHealth() < attacker.getMaxHealth()
						&& f.hamon.getEnergy() == 0 && f.hamon.getBreathStability() == f.hamon.getMaxBreathStability(),
						"Rebuff did not counter the frontal hit for exactly 1200 energy");
			}
			finally {
				attacker.discard();
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void oneSoapFiresTheLastCutterVolley(GameTestHelper helper) {
		for (boolean gliding : new boolean[] { false, true }) {
			String name = gliding ? "bubble_cutter_gliding" : "bubble_cutter";
			try (Fixture f = new Fixture(helper, name, ModHamonSkills.BUBBLE_CUTTER.get(), InputMethod.CLICK)) {
				f.hamon.setEnergy(gliding ? 600 : 500);
				ItemStack gloves = f.gloves(0);
				f.refused("gloves_no_soap");
				BubbleGlovesItem.setAmmo(gloves, 1);
				f.start();
				f.tick(1);
				helper.assertTrue(f.shots(HamonBubbleCutterEntity.class).size() == (gliding ? 4 : 8)
						&& BubbleGlovesItem.getAmmo(gloves) == 0 && f.hamon.getEnergy() == 0
						&& f.hamon.getAbilityCooldown(name) == 10, name + " lost the last volley or charged the wrong price");
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void oneSoapLaunchesTheChargedBarrier(GameTestHelper helper) {
		try (Fixture f = new Fixture(helper, "bubble_barrier", ModHamonSkills.BUBBLE_BARRIER.get(), InputMethod.HOLD)) {
			f.hamon.setEnergy(1000);
			ItemStack gloves = f.gloves(0);
			f.refused("gloves_no_soap");
			BubbleGlovesItem.setAmmo(gloves, 1);
			EntityActionInstance action = f.start();
			List<HamonBubbleBarrierEntity> barriers = f.shots(HamonBubbleBarrierEntity.class);
			helper.assertTrue(barriers.size() == 1, "The press did not create one charging barrier");
			HamonBubbleBarrierEntity barrier = barriers.get(0);
			f.tick(19);
			helper.assertTrue(action.getPhase() == ActionPhase.WINDUP && f.hamon.getEnergy() == 50
					&& BubbleGlovesItem.getAmmo(gloves) == 1 && barrier.getDeltaMovement().lengthSqr() == 0,
					"The barrier fired or took soap before the twentieth tick");
			f.tick(1);
			helper.assertTrue(action.isOver() && barrier.isAlive() && barrier.getDeltaMovement().lengthSqr() > 0
					&& BubbleGlovesItem.getAmmo(gloves) == 0 && f.hamon.getEnergy() == 50,
					"The last soap did not launch the charged barrier on tick 20");
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void holdsNeedTheirFirstTickOnThePress(GameTestHelper helper) {
		checkHold(helper, "hamon_detector", ModHamonSkills.DETECTOR.get(), 5);
		checkHold(helper, "bubble_launcher", ModHamonSkills.BUBBLE_LAUNCHER.get(), 50);
		checkHold(helper, "overdrive_barrage", ModHamonSkills.OVERDRIVE_BARRAGE.get(), 70);
		checkHold(helper, "projectile_shield", ModHamonSkills.PROJECTILE_SHIELD.get(), 15);
		checkHold(helper, "tornado_overdrive", ModHamonSkills.TORNADO_OVERDRIVE.get(), 75);
		helper.succeed();
	}

	private static void checkHold(GameTestHelper helper, String name, HamonSkill skill, int cost) {
		try (Fixture f = new Fixture(helper, name, skill, InputMethod.HOLD)) {
			if (skill == ModHamonSkills.BUBBLE_LAUNCHER.get()) {
				f.gloves(1);
			}
			f.hamon.setBreathStability(0);
			f.refused("no_energy_hamon");
			f.hamon.setBreathStability(f.hamon.getMaxBreathStability());
			f.hamon.setEnergy(cost);
			EntityActionInstance action = f.start();
			helper.assertTrue(f.hamon.getEnergy() == cost, name + " spent its first tick on the press");
			f.tick(1);
			helper.assertTrue(action.getPhase() == ActionPhase.PERFORM && f.hamon.getEnergy() == 0
					&& f.hamon.getBreathStability() == f.hamon.getMaxBreathStability(), name + " failed its first paid tick");
		}
	}

	private static final class Fixture implements AutoCloseable {
		final GameTestHelper helper;
		final String name;
		final InputMethod method;
		final Player user;
		final PlayerPower power;
		final HamonData hamon;
		final LivingComponentAction component;

		Fixture(GameTestHelper helper, String name, HamonSkill skill, InputMethod method) {
			this.helper = helper;
			this.name = name;
			this.method = method;
			user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
			Vec3 pos = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 2, 2)));
			user.moveTo(pos.x, pos.y, pos.z, 0, 0);
			user.setYHeadRot(0);
			helper.assertTrue(helper.getLevel().addFreshEntity(user), "Could not add the Hamon user");
			try {
				power = PowerClass.PLAYER_POWER.attachGet(user);
				power.setPowerType(ModPlayerPowers.HAMON.get());
				hamon = PlayerPower.getPowerData(user, ModPlayerPowers.HAMON).orElseThrow();
				hamon.learnSkill(skill);
				hamon.setBreathStability(hamon.getMaxBreathStability());
				component = LivingComponentAction.getComponent(user);
			}
			catch (RuntimeException | Error error) {
				GameTestPlayers.discardAfterFailedSetup(user);
				throw error;
			}
		}

		ItemStack gloves(int soap) {
			ItemStack gloves = new ItemStack(ModItems.BUBBLE_GLOVES.get());
			BubbleGlovesItem.setAmmo(gloves, soap);
			user.setItemInHand(InteractionHand.MAIN_HAND, gloves);
			return gloves;
		}

		AbilityConditionCheck press() {
			AvailableAbilities available = new AvailableAbilities();
			available.update(power, power.getMoveset());
			AbilityConditionCheck slot = available.getContextVariationContainer(name);
			helper.assertTrue(slot != null && slot.ability == power.getAbility(name), "Missing registered " + name);
			if (AbilityInput.withConditionCheck(slot, user, method)) {
				AbilityInput.keyPress(KEY, slot.ability, user, null, method, 0, BufferingState.clickOnly(), slot.ability.getAbilityId());
				if (method == InputMethod.CLICK) {
					AbilityInput.keyRelease(KEY, user);
				}
			}
			return slot;
		}

		void refused(String warning) {
			float energy = hamon.getEnergy();
			float stability = hamon.getBreathStability();
			ItemStack hand = user.getMainHandItem().copy();
			ConditionCheck check = press().conditionCheck;
			helper.assertTrue(!check.isPositive() && ConditionCheck.message(warning).equals(check.getWarning()),
					name + " expected " + warning + ", got " + check.getWarning());
			helper.assertTrue(component.getAction() == null && !AbilityInput.hasHeldInput(user, PowerClass.PLAYER_POWER)
					&& hamon.getEnergy() == energy && hamon.getBreathStability() == stability && hamon.getAbilityCooldown(name) == 0
					&& ItemStack.matches(hand, user.getMainHandItem()) && shots(ModdedProjectileEntity.class).isEmpty(),
					name + " changed the user or started an action on refusal");
		}

		EntityActionInstance start() {
			AbilityConditionCheck slot = press();
			EntityActionInstance action = component.getAction();
			helper.assertTrue(slot.conditionCheck.isPositive() && action != null && action.ability == slot.ability
					&& !action.isOver(), name + " failed to start with payment available");
			return action;
		}

		// Advance the real action without passive energy decay or breath recovery.
		void tick(int count) {
			for (int i = 0; i < count; i++) {
				user.tickCount++;
				component.tick();
			}
		}

		<T extends ModdedProjectileEntity> List<T> shots(Class<T> type) {
			return helper.getLevel().getEntitiesOfClass(type, user.getBoundingBox().inflate(6), shot -> shot.getOwner() == user);
		}

		@Override
		public void close() {
			AbilityInput.keyRelease(KEY, user);
			component.setAction(null, SyncType.NO_SYNC);
			shots(ModdedProjectileEntity.class).forEach(Entity::discard);
			helper.getLevel().getEntitiesOfClass(HamonProjectileShieldEntity.class, user.getBoundingBox().inflate(6),
					shield -> shield.getOwnerEntity() == user).forEach(Entity::discard);
			user.removeAllEffects();
			user.discard();
		}
	}
}
