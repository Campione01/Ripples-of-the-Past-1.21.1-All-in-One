package rotp.core.gametest;

import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.core.JojoMod;
import rotp.core.impl.powers.pillarman.PillarmanData;
import rotp.core.impl.powers.pillarman.PillarmanDivineSandstormEntity;
import rotp.core.impl.powers.pillarman.PillarmanMode;
import rotp.core.impl.powers.vampirism.VampirismData;
import rotp.core.impl.powers.vampirism.VampirismState;
import rotp.core.impl.powers.vampirism.VampirismUtil;
import rotp.core.impl.powers.vampirism.entity.HungryZombieEntity;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.playerpower.PlayerPower;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NonStandClickPaymentGameTests {
	private static final String AURA = "vampirism_dark_aura";
	private static final String SUMMON = "vampirism_zombie_summon";
	private static final String SANDSTORM = "pillarman_small_sandstorm";

	@GameTest(template = "empty", batch = "non_stand_click_payment")
	public static void vampireCooldownFollowsTheBloodDebit(GameTestHelper helper) {
		try (User user = new User(helper)) {
			user.power.setPowerType(ModPlayerPowers.VAMPIRISM.get());
			VampirismData data = PlayerPower.getPowerData(user, ModPlayerPowers.VAMPIRISM).orElseThrow();
			data.setVampireFullPower(true, user);
			user.setHealth(user.getMaxHealth() - 2);
			user.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.POPPY));
			user.blood(data, 24);
			helper.assertTrue(!user.click(AURA) && user.actions.getAction() == null && !data.isAbilityOnCooldown(AURA)
					&& user.bloodIs(data, 24) && user.getMainHandItem().is(Items.POPPY), "An unfunded aura started");
			user.blood(data, 25);
			helper.assertTrue(user.click(AURA) && user.bloodIs(data, 0) && data.getAbilityCooldown(AURA) == 300,
					"The aura started its cooldown without paying for the click");
			user.heal(1);
			user.finishClick();
			helper.assertTrue(user.bloodIs(data, 0) && user.getMainHandItem().is(Items.WITHER_ROSE),
					"Healing took the paid aura's blood before it performed");

			user.blood(data, 101);
			helper.assertTrue(user.click(SUMMON), "The funded summon was refused");
			user.healForTwoEnergy();
			user.finishClick();
			helper.assertTrue(user.bloodIs(data, 99) && !data.isAbilityOnCooldown(SUMMON) && user.zombies().isEmpty(),
					"A summon that lost its blood to healing took a cooldown or produced a zombie");
			helper.assertTrue(!user.click(SUMMON) && user.actions.getAction() == null && user.bloodIs(data, 99)
					&& !data.isAbilityOnCooldown(SUMMON), "The summon started one blood short");
			user.blood(data, 100);
			helper.assertTrue(user.click(SUMMON), "The exact-cost summon was refused");
			user.finishClick();
			helper.assertTrue(user.bloodIs(data, 0) && data.getAbilityCooldown(SUMMON) == 100
					&& user.zombies().size() == user.level().getDifficulty().getId(), "The paid summon did not perform once");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "non_stand_click_payment")
	public static void pillarManOnlyResetsAttackStrengthForAPaidSandstorm(GameTestHelper helper) {
		try (User user = new User(helper)) {
			user.power.setPowerType(ModPlayerPowers.PILLAR_MAN.get());
			PillarmanData data = PlayerPower.getPowerData(user, ModPlayerPowers.PILLAR_MAN).orElseThrow();
			data.setEvolutionStage(2, user);
			user.setHealth(user.getMaxHealth() - 6);
			healingStopsAttack(helper, user, data, PillarmanMode.LIGHT, "pillarman_blade_slash", 11);
			healingStopsAttack(helper, user, data, PillarmanMode.HEAT, "pillarman_erratic_blaze_king", 21);
			data.setMode(PillarmanMode.WIND, user);
			data.setEnergy(user, 19);
			helper.assertTrue(!user.click(SANDSTORM) && user.actions.getAction() == null && data.getEnergy() == 19
					&& !data.isAbilityOnCooldown(SANDSTORM) && user.getAttackStrengthScale(0) == 1,
					"An unfunded sandstorm changed attack strength, energy or cooldown");
			data.setEnergy(user, 20);
			helper.assertTrue(user.click(SANDSTORM) && data.getEnergy() == 0 && user.getAttackStrengthScale(0) == 1,
					"The sandstorm must pay on the click and reset attack strength only on perform");
			user.heal(1);
			user.finishClick();
			helper.assertTrue(user.getAttackStrengthScale(0) == 0 && data.getAbilityCooldown(SANDSTORM) == 10
					&& data.getEnergy() == 0 && user.waves().size() == 1, "The paid sandstorm did not perform once");
		}
		helper.succeed();
	}

	private static void healingStopsAttack(GameTestHelper helper, User user, PillarmanData data,
			PillarmanMode mode, String attack, int energy) {
		data.setMode(mode, user);
		data.setEnergy(user, energy);
		helper.assertTrue(user.click(attack), "The funded click was refused for " + attack);
		user.healForTwoEnergy();
		user.finishClick();
		helper.assertTrue(user.actions.getAction() == null && data.getEnergy() == energy - 2
				&& !data.isAbilityOnCooldown(attack) && user.getAttackStrengthScale(0) == 1,
				"An attack left unfunded by healing did not stop cleanly for " + attack);
	}

	private static final class User extends FakePlayer implements AutoCloseable {
		private static final short KEY = 65;
		private final PlayerPower power;
		private final LivingComponentAction actions;

		private User(GameTestHelper helper) {
			super(helper.getLevel(), new GameProfile(UUID.randomUUID(), "ClickPayment"));
			setGameMode(GameType.SURVIVAL);
			setNoGravity(true);
			setPos(helper.absoluteVec(new Vec3(1, 64, 1)));
			helper.getLevel().addNewPlayer(this);
			power = PowerClass.PLAYER_POWER.attachGet(this);
			actions = LivingComponentAction.getComponent(this);
			attackStrengthTicker = 100;
		}

		private boolean click(String name) {
			var move = power.recomputeAvailableMoves().getContextVariationContainer(name);
			if (!AbilityInput.withConditionCheck(move, this, InputMethod.CLICK)) {
				return false;
			}
			var input = AbilityInput.keyPress(KEY, move.ability, this, null, InputMethod.CLICK, 0,
					BufferingState.clickOnly(), move.ability.getAbilityId());
			return input != null && input.action == actions.getAction();
		}

		private void finishClick() {
			actions.tick();
			AbilityInput.keyRelease(KEY, this);
		}

		private void healForTwoEnergy() {
			// LivingHealEvent runs before the post-tick action, at the level's own healing cost.
			heal(2.0F / VampirismUtil.healCost(level()));
		}

		private void blood(VampirismData data, float value) {
			VampirismState.get(this).blood().setCurrent(value);
			data.setBloodLevel(value);
		}

		private boolean bloodIs(VampirismData data, float value) {
			return VampirismState.get(this).blood().current() == value && data.getBloodLevel() == value;
		}

		private List<HungryZombieEntity> zombies() {
			return level().getEntitiesOfClass(HungryZombieEntity.class, getBoundingBox().inflate(4),
					zombie -> zombie.isEntityOwner(this));
		}

		private List<PillarmanDivineSandstormEntity> waves() {
			return level().getEntitiesOfClass(PillarmanDivineSandstormEntity.class, getBoundingBox().inflate(4),
					wave -> wave.getOwner() == this);
		}

		@Override
		public void close() {
			AbilityInput.keyRelease(KEY, this);
			actions.setAction(null, this, SyncType.NO_SYNC);
			zombies().forEach(HungryZombieEntity::discard);
			waves().forEach(PillarmanDivineSandstormEntity::discard);
			discard();
		}
	}
}
