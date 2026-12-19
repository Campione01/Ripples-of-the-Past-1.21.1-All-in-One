package rotp.core.gametest;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import rotp.core.core.JojoMod;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.hamon.ModHamonSkills;
import rotp.core.impl.powers.hamon.abilities.HamonOverdriveBarrageAbility;
import rotp.core.impl.powers.hamon.abilities.HamonSunlightYellowOverdriveBarrageAbility.SYOverdriveBarrageInstance;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.EntityActionAbility;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInputState;
import rotp.core.powersystem.entityaction.EntityActionInputState.HeldInputEntry;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.subsystems.target.ActionTarget;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * 1.16 Sunlight Yellow Overdrive, Overdrive Beat and both barrages made the player's own blow on the entity his
 * crosshair picked, within his reach. A conductor (HamonTargetRedirects, the Beach Boy line) hands the client's aim an
 * endpoint beyond it: the Hamon goes along, the fist or weapon does not.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HamonConductedBlowGameTests {
	private static final short KEY = 9;

	private HamonConductedBlowGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aConductedOverdriveCarriesOnlyItsHamonNotTheUsersBlow(GameTestHelper helper) {
		Player user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		Vec3 origin = Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
		user.moveTo(origin.x, origin.y, origin.z, 0.0F, 0.0F);
		user.setNoGravity(true);
		IronGolem near = helper.spawnWithNoFreeWill(EntityType.IRON_GOLEM, new BlockPos(1, 2, 3));
		// straight above the user, out of his reach and clear of the cells beside this one
		IronGolem far = helper.spawnWithNoFreeWill(EntityType.IRON_GOLEM, new BlockPos(1, 9, 1));
		far.setNoGravity(true);
		List<String> hits = new ArrayList<>();
		Consumer<LivingIncomingDamageEvent> listener = event -> {
			LivingEntity hurt = event.getEntity();
			if (hurt == near || hurt == far) {
				String who = hurt == near ? "near" : "far";
				if (event.getSource().is(DamageTypes.PLAYER_ATTACK)) hits.add(who + " blow");
				else if (event.getSource().is(ModDamageTypes.HAMON)) hits.add(who + " hamon");
			}
		};
		NeoForge.EVENT_BUS.addListener(listener);
		List<String> failures = new ArrayList<>();
		try {
			helper.assertTrue(helper.getLevel().addFreshEntity(user), "fixture: could not add the Hamon user");
			helper.assertFalse(user.canInteractWithEntity(far, 1.0D), "premise: the far golem is within the user's reach");
			helper.assertTrue(user.canInteractWithEntity(near, 1.0D), "premise: the near golem is out of the user's reach");
			PlayerPower power = PowerClass.PLAYER_POWER.attachGet(user);
			power.setPowerType(ModPlayerPowers.HAMON.get());
			HamonData hamon = PlayerPower.getPowerData(user, ModPlayerPowers.HAMON).orElseThrow();
			hamon.learnSkill(ModHamonSkills.OVERDRIVE.get());
			hamon.learnSkill(ModHamonSkills.SUNLIGHT_YELLOW_OVERDRIVE.get());
			LivingComponentAction component = LivingComponentAction.getComponent(user);

			for (String punch : new String[] { "sunlight_yellow_overdrive", "hamon_beat" }) {
				punch(helper, user, power, hamon, component, far, punch);
				check(failures, hits, "far hamon", true, punch + " sent no Hamon to the conducted target");
				check(failures, hits, "far blow", false, punch + ": the user's own blow reached the conducted target out of his reach");
				hits.clear();
				punch(helper, user, power, hamon, component, near, punch);
				check(failures, hits, "near blow", true, punch + ": the user's own blow missed the target within his reach");
				hits.clear();
			}

			near.setHealth(near.getMaxHealth());
			HamonOverdriveBarrageAbility.hitEntity(helper.getLevel(), user, far);
			check(failures, hits, "far hamon", true, "an Overdrive Barrage hit sent no Hamon to the conducted target");
			check(failures, hits, "far blow", false, "an Overdrive Barrage hit's own blow reached the conducted target out of reach");
			hits.clear();
			HamonOverdriveBarrageAbility.hitEntity(helper.getLevel(), user, near);
			check(failures, hits, "near blow", true, "an Overdrive Barrage hit's own blow missed the target within reach");
			hits.clear();

			Method hit = SYOverdriveBarrageInstance.class.getDeclaredMethod("hitEntity", Level.class, LivingEntity.class,
					LivingEntity.class);
			hit.setAccessible(true);
			hit.invoke(null, helper.getLevel(), user, far);
			check(failures, hits, "far hamon", true, "a Sunlight Yellow Overdrive Barrage hit sent no Hamon to the conducted target");
			check(failures, hits, "far blow", false,
					"a Sunlight Yellow Overdrive Barrage hit's own blow reached the conducted target out of reach");
			hits.clear();
			near.setHealth(near.getMaxHealth());
			hit.invoke(null, helper.getLevel(), user, near);
			check(failures, hits, "near blow", true, "a Sunlight Yellow Overdrive Barrage hit's own blow missed the target within reach");
		}
		catch (ReflectiveOperationException e) {
			throw new IllegalStateException("Could not make the barrage's hit", e);
		}
		finally {
			NeoForge.EVENT_BUS.unregister(listener);
			user.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get()).heldKeys.clear();
			LivingComponentAction.getComponent(user).setAction(null, SyncType.NO_SYNC);
			user.discard();
			near.discard();
			far.discard();
		}
		helper.assertTrue(failures.isEmpty(), String.join("; ", failures));
		helper.succeed();
	}

	/*
	 * A punch at the aimed golem, as HamonHoldReleaseGameTests runs the action: the Sunlight Yellow Overdrive held and
	 * released, the Overdrive Beat on its own; then the punch landing.
	 */
	private static void punch(GameTestHelper helper, Player user, PlayerPower power, HamonData hamon,
			LivingComponentAction component, LivingEntity target, String id) {
		hamon.setBreathStability(hamon.getMaxBreathStability());
		hamon.setEnergy(hamon.getMaxEnergy());
		target.setHealth(target.getMaxHealth());
		component.entityAim.setTarget(new ActionTarget(target));
		helper.assertTrue(power.getAbility(id) instanceof EntityActionAbility, "Missing registered " + id);
		EntityActionAbility ability = (EntityActionAbility) power.getAbility(id);
		EntityActionInstance action = ability.initActionOnAbilityUse(helper.getLevel(), user, user, null);
		component.setAction(action, user, SyncType.NO_SYNC);
		if ("sunlight_yellow_overdrive".equals(id)) {
			EntityActionInputState input = user.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get());
			input.heldKeys.put(KEY, new HeldInputEntry(KEY, 1L, PowerClass.PLAYER_POWER, action));
			tick(user, component, 12);
			AbilityInput.keyRelease(KEY, user);
			helper.assertTrue(action.getPhase() == ActionPhase.PERFORM, "premise: the charged punch did not fire");
		}
		tick(user, component, 15);
		helper.assertTrue(action.isOver(), "premise: " + id + " did not end");
	}

	private static void tick(Player user, LivingComponentAction component, int count) {
		for (int tick = 0; tick < count; tick++) {
			user.tickCount++;
			component.tick();
		}
	}

	private static void check(List<String> failures, List<String> hits, String hit, boolean expected, String message) {
		if (hits.contains(hit) != expected) {
			failures.add(message + " " + hits);
		}
	}
}
