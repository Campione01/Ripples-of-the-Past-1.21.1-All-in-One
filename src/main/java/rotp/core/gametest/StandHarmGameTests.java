package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.power.PowerAbilityScope;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.impl.stands.goldexperience.GEHealingEffect;
import rotp.core.impl.stands.goldexperience.GoldExperienceOrders;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.effect.StandEffectsTarget;
import rotp.core.subsystems.entity_grab.LivingComponentGrab;
import rotp.core.subsystems.entity_puppetcontrol.EntityComponentController;
import rotp.core.subsystems.nullification.StandStatusOrigins;
import rotp.core.subsystems.target.ActionTarget;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandHarmGameTests {
	private static final ResourceLocation SOURCE = JojoMod.resLoc("gametest_stand_harm");

	private StandHarmGameTests() {}

	@GameTest(template = "empty", batch = "rotp_stand_harm")
	public static void onlyTheHarmfulStandLayerEnds(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		var caster = scene.player(1, 2, 1);
		var target = scene.player(2, 2, 1);
		var owner = scene.player(3, 2, 1);
		target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 200));
		StandStatusOrigins.apply(target, new MobEffectInstance(MobEffects.GLOWING, 80), owner);
		layers(helper, owner, target);
		List<StandNullificationEvent.Others> seen = new ArrayList<>();
		Consumer<StandNullificationEvent.Others> listener = seen::add;
		NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, StandNullificationEvent.Others.class, listener);
		try {
			StandNullificationEvent.postStandHarm(caster, target, SOURCE);
		}
		finally {
			NeoForge.EVENT_BUS.unregister(listener);
		}
		helper.assertTrue(seen.size() == 1 && seen.getFirst().sparesHelp() && seen.getFirst().getTarget() == target
				&& seen.getFirst().getCaster() == caster, "the listener did not receive the harm-only target");
		MobEffectInstance remaining = target.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
		helper.assertTrue(StandStatusOrigins.hasTrackedEffect(target, MobEffects.GLOWING), "the neutral Stand layer ended");
		helper.assertTrue(remaining != null && remaining.getDuration() == 200 && remaining.getAmplifier() == 0
				&& StandStatusOrigins.hasTrackedEffect(target, MobEffects.MOVEMENT_SPEED), "wrong status layers survived");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "rotp_stand_harm")
	public static void goldExperienceKeepsHealingItsLifeform(GameTestHelper helper) {
		EmptyStaminaBarScene scene = new EmptyStaminaBarScene(helper);
		try {
			Mob target = heal(scene);
			GECreatedLifeformEffect life = ModStandAbilities.EFFECT_GE_CREATED_LIFEFORM.get().create(scene.level);
			life.withTarget(target);
			scene.power.userStandEffects.addEffect(life);
			try {
				var stay = CreatureOrders.impose(target, CoreOrders.STAY.get(), OrderParam.NONE, scene.user.getUUID(),
						GoldExperienceOrders.PROFILE, 100, false, false);
				StandNullificationEvent.postStandHarm(target, target, SOURCE);
				helper.assertTrue(stay != null && CreatureOrders.has(target, CoreOrders.STAY.getId()), "the lifeform lost its order");
				helper.assertTrue(target.isAlive() && !life.isStopped() && target.hasEffect(MobEffects.REGENERATION)
						&& healing(target), "the lifeform or its healing ended");
			}
			finally {
				life.forget();
				scene.power.userStandEffects.removeEffect(life);
			}
		}
		finally {
			scene.close();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "rotp_stand_harm")
	public static void harmOnlyReleasesControlAndGrab(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		var owner = scene.player(1, 2, 1);
		var target = scene.player(2, 2, 1);
		checkLinks(helper, owner, target, () -> StandNullificationEvent.postStandHarm(target, target, SOURCE));
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "rotp_stand_harm")
	public static void ordinaryTargetStillEndsHelpAndHarm(GameTestHelper helper) {
		EmptyStaminaBarScene scene = new EmptyStaminaBarScene(helper);
		try {
			LivingEntity target = heal(scene);
			layers(helper, scene.user, target);
			checkLinks(helper, scene.user, target, () -> StandNullificationEvent.postStandTarget(target, target, SOURCE));
			helper.assertTrue(!target.hasEffect(MobEffects.MOVEMENT_SPEED) && !target.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)
					&& !target.hasEffect(MobEffects.REGENERATION) && !healing(target), "ordinary target kept an external effect");
		}
		finally {
			scene.close();
		}
		helper.succeed();
	}

	private static void layers(GameTestHelper helper, LivingEntity owner, LivingEntity target) {
		StandStatusOrigins.apply(target, new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 100), owner);
		StandStatusOrigins.apply(target, new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 80, 2), owner);
		helper.assertTrue(target.hasEffect(MobEffects.MOVEMENT_SPEED) && target.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)
				&& target.getEffect(MobEffects.MOVEMENT_SLOWDOWN).getAmplifier() == 2, "missing external Stand layers");
	}

	private static Mob heal(EmptyStaminaBarScene scene) {
		scene.start("gold_experience", 0, 3, "heal", "heal_other");
		scene.trackSpawns(entity -> entity.getType() == EntityType.PIG);
		scene.user.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.COBBLESTONE));
		var target = EntityType.PIG.create(scene.level);
		target.moveTo(scene.user.getX(), scene.user.getY(), scene.user.getZ() + 2);
		target.setHealth(4);
		scene.helper.assertTrue(scene.level.addFreshEntity(target), "missing patient");
		LivingComponentAction.getComponent(scene.user).entityAim.setTarget(new ActionTarget(target));
		var ability = (EntityActionType) scene.power.getAbility("heal_other");
		var action = ability.initActionOnAbilityUse(scene.level, scene.user, scene.stand, null);
		LivingComponentAction.getComponent(scene.stand).setAction(action, scene.user, SyncType.NO_SYNC);
		action.actionPerformStart();
		scene.helper.assertTrue(target.hasEffect(MobEffects.REGENERATION) && healing(target), "healing did not start");
		return target;
	}

	private static boolean healing(LivingEntity target) {
		return StandEffectsTarget.getEffectsReadOnly(target).anyMatch(effect -> effect instanceof GEHealingEffect && !effect.isStopped());
	}

	private static void checkLinks(GameTestHelper helper, LivingEntity owner, LivingEntity target, Runnable post) {
		var grab = owner.getData(ModDataAttachmentTypes.LIVING_GRAB.get());
		try {
			PowerAbilityScope.run(owner, PowerClass.STAND, SOURCE, () -> {
				EntityComponentController.setControlTarget(owner, target, "mob");
				grab.setGrabTarget(target);
			});
			helper.assertTrue(EntityComponentController.getControlTarget(owner) == target
					&& LivingComponentGrab.getEntityGrabbing(target) == owner, "control or grab did not start");
			post.run();
			helper.assertTrue(EntityComponentController.getControlTarget(owner) == null
					&& EntityComponentController.getCurrentController(target) == null
					&& LivingComponentGrab.getEntityGrabbedBy(owner) == null && LivingComponentGrab.getEntityGrabbing(target) == null,
					"control or grab survived");
		}
		finally {
			EntityComponentController.setControlTarget(owner, null, null);
			grab.setGrabTarget(null);
		}
	}
}
