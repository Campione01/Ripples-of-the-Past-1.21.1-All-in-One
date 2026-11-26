package rotp.core.gametest;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.control.ControlledMobBehaviorLeases;
import rotp.core.api.control.MobBehaviorMode;
import rotp.core.api.creature.ControlBand;
import rotp.core.api.creature.ControlSlot;
import rotp.core.api.creature.MobControl;
import rotp.core.api.creature.MoveDirective;
import rotp.core.api.entity.MobAiPause;
import rotp.core.api.gravity.DirectionalGravityApi;
import rotp.core.api.gravity.DirectionalGravitySource;
import rotp.core.api.power.PowerAbilityScope;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.api.power.PowerEffectImmunity.Mode;
import rotp.core.api.power.PowerEffectImmunity.Query;
import rotp.core.api.power.PowerEffectImmunity.Verdict;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.PowerClass;
import rotp.core.subsystems.entity_grab.LivingComponentGrab;
import rotp.core.subsystems.entity_possessionv2.LivingComponentPossession;
import rotp.core.subsystems.entity_puppetcontrol.EntityComponentController;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PowerImmunityControlGameTests {
	private static final ResourceLocation MOB_CONTROL = JojoMod.resLoc("immunity_mob_control_test");
	private static final ControlledMobBehaviorLeases.Owner BEHAVIOR = ControlledMobBehaviorLeases.register(MOB_CONTROL);

	@GameTest(template = "empty")
	public static void powerImmunityRefusesNewControlAndKeepsExistingTargets(GameTestHelper helper) {
		LivingEntity user = helper.spawn(EntityType.PIG, new BlockPos(1, 2, 1));
		LivingEntity holder = helper.spawn(EntityType.PIG, new BlockPos(2, 2, 1));
		LivingEntity bystander = helper.spawn(EntityType.PIG, new BlockPos(3, 2, 1));
		ResourceLocation source = JojoMod.resLoc("immunity_control_test");
		var grab = user.getData(ModDataAttachmentTypes.LIVING_GRAB.get());
		var answer = new Shield(holder, Kind.CONTROL);
		try (var registration = PowerEffectImmunity.register(source, 100, answer)) {
			PowerEffectImmunity.protect(holder);
			PowerAbilityScope.run(user, PowerClass.STAND, source, () -> {
				grab.setGrabTarget(bystander);
				grab.setGrabTarget(holder);
				helper.assertTrue(LivingComponentGrab.getEntityGrabbedBy(user) == bystander
						&& LivingComponentGrab.getEntityGrabbing(holder) == null,
						"refused grab changed an existing hold");
				grab.setGrabTarget(null);
				EntityComponentController.setControlTarget(user, bystander, "mob");
				EntityComponentController.setControlTarget(user, holder, "mob");
				helper.assertTrue(EntityComponentController.getControlTarget(user) == bystander
						&& EntityComponentController.getCurrentController(holder) == null,
						"refused puppet control changed an existing controller");
			});
			PowerAbilityScope.run(user, PowerClass.PLAYER_POWER, source, () -> {
				LivingComponentPossession.setPossessionTarget(user, bystander,
						LivingComponentPossession.PILLARMAN_HIDE_IN_ENTITY);
				LivingComponentPossession.setPossessionTarget(user, holder,
						LivingComponentPossession.PILLARMAN_HIDE_IN_ENTITY);
				helper.assertTrue(LivingComponentPossession.getEntityPossessedBy(user) == bystander,
						"refused possession changed an existing host");
			});
			helper.assertTrue(answer.commits == 3, "expected one CONTROL verdict per refused operation");
		} finally {
			PowerEffectImmunity.unprotect(holder);
			grab.setGrabTarget(null);
			EntityComponentController.setControlTarget(user, null, null);
			LivingComponentPossession.setPossessionTarget(user, null, null);
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void powerImmunityRefusesForeignGravityButKeepsSelfAndBystander(GameTestHelper helper) {
		LivingEntity user = helper.spawn(EntityType.PIG, new BlockPos(1, 2, 1));
		LivingEntity holder = helper.spawn(EntityType.PIG, new BlockPos(2, 2, 1));
		LivingEntity bystander = helper.spawn(EntityType.PIG, new BlockPos(3, 2, 1));
		ResourceLocation source = JojoMod.resLoc("immunity_gravity_test");
		DirectionalGravitySource upward = entity -> Direction.UP;
		var answer = new Shield(holder, Kind.DISPLACEMENT);
		try (var registration = PowerEffectImmunity.register(source, 100, answer)) {
			PowerEffectImmunity.protect(holder);
			PowerAbilityScope.run(user, PowerClass.PLAYER_POWER, source, () -> {
				DirectionalGravityApi.bind(holder, source, upward);
				DirectionalGravityApi.bind(bystander, source, upward);
			});
			helper.assertTrue(DirectionalGravityApi.getDirection(holder) == Direction.DOWN,
					"foreign gravity bind reached the holder");
			helper.assertTrue(DirectionalGravityApi.getDirection(bystander) == Direction.UP,
					"foreign gravity bind missed the bystander");
			PowerAbilityScope.run(holder, PowerClass.STAND, source,
					() -> DirectionalGravityApi.bind(holder, source, upward));
			helper.assertTrue(DirectionalGravityApi.getDirection(holder) == Direction.UP,
					"the holder's own gravity bind did not land");
			DirectionalGravityApi.unbind(holder, source, upward);
			DirectionalGravityApi.bind(holder, source, upward);
			helper.assertTrue(DirectionalGravityApi.getDirection(holder) == Direction.UP,
					"gravity bound outside an ability scope did not land");
			helper.assertTrue(answer.commits == 1, "expected a single foreign DISPLACEMENT verdict");
		} finally {
			PowerEffectImmunity.unprotect(holder);
			DirectionalGravityApi.unbind(holder, source, upward);
			DirectionalGravityApi.unbind(bystander, source, upward);
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void powerImmunityRefusesThrowAndReleasesTheHold(GameTestHelper helper) {
		LivingEntity user = helper.spawn(EntityType.PIG, new BlockPos(1, 2, 1));
		LivingEntity holder = helper.spawn(EntityType.PIG, new BlockPos(2, 2, 1));
		LivingEntity bystander = helper.spawn(EntityType.PIG, new BlockPos(3, 2, 1));
		ResourceLocation source = JojoMod.resLoc("immunity_throw_test");
		var grab = user.getData(ModDataAttachmentTypes.LIVING_GRAB.get());
		var answer = new Shield(holder, Kind.DISPLACEMENT);
		var holderCallback = new AtomicBoolean();
		Vec3 velocity = new Vec3(0.3, 0.2, 0.1);
		try (var registration = PowerEffectImmunity.register(source, 100, answer)) {
			grab.setGrabTarget(holder);
			helper.assertTrue(LivingComponentGrab.getEntityGrabbing(holder) == user, "fixture did not establish a grab");
			Vec3 position = holder.position();
			Vec3 originalVelocity = holder.getDeltaMovement();
			PowerEffectImmunity.protect(holder);
			PowerAbilityScope.run(user, PowerClass.STAND, source, () -> {
				grab.throwGrabbedTarget(target -> {
					holderCallback.set(true);
					target.setDeltaMovement(velocity);
				});
				grab.setGrabTarget(bystander);
				grab.throwGrabbedTarget(target -> target.setDeltaMovement(velocity));
			});
			helper.assertTrue(LivingComponentGrab.getEntityGrabbing(holder) == null
							&& LivingComponentGrab.getEntityGrabbedBy(user) == null,
					"refused throw did not release the hold");
			helper.assertTrue(!holderCallback.get() && holder.position().equals(position)
							&& holder.getDeltaMovement().equals(originalVelocity),
					"refused throw moved the held entity");
			helper.assertTrue(bystander.getDeltaMovement().equals(velocity), "throw missed the bystander");
			helper.assertTrue(answer.commits == 1, "expected one DISPLACEMENT verdict for the throw");
		} finally {
			PowerEffectImmunity.unprotect(holder);
			grab.setGrabTarget(null);
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void powerImmunityRefusesScopedMobOrdersAndPauses(GameTestHelper helper) {
		LivingEntity user = helper.spawn(EntityType.PIG, new BlockPos(1, 2, 1));
		Mob holder = helper.spawn(EntityType.PIG, new BlockPos(2, 2, 1));
		Mob bystander = helper.spawn(EntityType.PIG, new BlockPos(3, 2, 1));
		var initial = MoveDirective.to(holder.position(), 1, 1);
		var redirected = MoveDirective.to(bystander.position(), 1, 1);
		var answer = new Shield(holder, Kind.CONTROL);
		var current = MobControl.request(holder, ControlSlot.MOVE, ControlBand.ORDER, initial, MOB_CONTROL);
		try (var registration = PowerEffectImmunity.register(MOB_CONTROL, 100, answer)) {
			PowerEffectImmunity.protect(holder);
			PowerAbilityScope.run(user, PowerClass.PLAYER_POWER, MOB_CONTROL, () -> {
				current.update(redirected);
				helper.assertTrue(current.directive() == initial, "foreign directive changed the existing order");
				var denied = MobControl.request(holder, ControlSlot.MOVE, ControlBand.ORDER, redirected, MOB_CONTROL);
				try {
					helper.assertTrue(!denied.isLive() && current.isInCharge(), "foreign directive displaced the existing order");
				} finally {
					denied.release();
				}
				var deniedLease = BEHAVIOR.acquire(holder, MobBehaviorMode.PEACEFUL, UUID.randomUUID());
				try {
					helper.assertTrue(!deniedLease.succeeded() && !ControlledMobBehaviorLeases.isPeaceful(holder),
							"foreign behavior lease landed");
				} finally {
					if (deniedLease.lease() != null) {
						BEHAVIOR.release(deniedLease.lease());
					}
				}
				helper.assertTrue(!MobAiPause.pause(holder, 20) && !MobAiPause.restart(holder, 20)
						&& MobAiPause.remainingTicks(holder) == 0, "foreign AI pause landed");
				var bystanderLease = BEHAVIOR.acquire(bystander, MobBehaviorMode.PEACEFUL, UUID.randomUUID());
				try {
					helper.assertTrue(bystanderLease.succeeded() && MobAiPause.pause(bystander, 20),
							"ordinary lease or AI pause missed the bystander");
				} finally {
					if (bystanderLease.lease() != null) {
						BEHAVIOR.release(bystanderLease.lease());
					}
				}
			});
			helper.assertTrue(answer.commits == 5, "expected one CONTROL verdict per refused write");
			helper.assertTrue(MobAiPause.pause(holder, 20), "ordinary no-scope AI pause did not land");
		} finally {
			PowerEffectImmunity.unprotect(holder);
			current.release();
			MobAiPause.end(holder);
			MobAiPause.end(bystander);
		}
		helper.succeed();
	}

	private static final class Shield implements PowerEffectImmunity.Provider {
		private final Entity target;
		private final Kind kind;
		private int commits;

		private Shield(Entity target, Kind kind) {
			this.target = target;
			this.kind = kind;
		}

		@Override public Mode mode() { return Mode.VOID; }
		@Override public boolean protects(Entity entity) { return entity == target; }
		@Override public Verdict test(Query query) { return query.kind() == kind ? Verdict.VOID : Verdict.PASS; }

		@Override
		public Verdict commit(Query query) {
			commits++;
			return Verdict.VOID;
		}
	}
}
