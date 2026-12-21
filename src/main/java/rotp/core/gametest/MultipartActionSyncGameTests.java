package rotp.core.gametest;

import java.lang.reflect.Method;

import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.EnderDragonPart;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands._entitybase.StandEntityHeavyPunchChargedAbility.StandEntityChargedHeavy;
import rotp.core.impl.stands.hierophant.HierophantStringAttackAbility.StringAttackShot;
import rotp.core.impl.stands.magiciansred.MagiciansRedCrossfireHurricaneAbility.CrossfireShot;
import rotp.core.impl.stands.silverchariot.SilverChariotDashAttackAbility.DashStrike;
import rotp.core.impl.stands.silverchariot.SilverChariotRapierLaunchAbility.RapierLaunchShot;
import rotp.core.impl.stands.silverchariot.SilverChariotSweepingAttackAbility.SweepingStrike;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.subsystems.target.ActionTarget;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MultipartActionSyncGameTests {
	private MultipartActionSyncGameTests() {}

	@GameTest(template = "empty", batch = "multipart_action_sync")
	public static void multipartStandActionsResolveAndSyncDragonHead(GameTestHelper helper) {
		Vec3 feet = helper.absoluteVec(new Vec3(2.5, 12, 2.5));
		new GameTestChunkTickets(helper).hold(feet.add(-4, 0, -4), feet.add(4, 0, 4));
		checkAim(helper, "hierophant_green", "string_attack", StringAttackShot.class);
		checkAim(helper, "magicians_red", "crossfire_hurricane", CrossfireShot.class);
		checkAim(helper, "silver_chariot", "dash_attack", DashStrike.class);
		checkAim(helper, "silver_chariot", "rapier_launch", RapierLaunchShot.class);
		checkAim(helper, "silver_chariot", "sweeping_attack", SweepingStrike.class);
		checkAim(helper, "gold_experience", "heavy_charged", StandEntityChargedHeavy.class);
		helper.succeed();
	}

	private static void checkAim(GameTestHelper helper, String type, String move, Class<? extends EntityActionInstance> expected) {
		StandTaskTargetOffsetGameTests.withStand(helper, type, scene -> {
			var level = helper.getLevel();
			var stand = scene.stand();
			var user = scene.user();
			StandTaskTargetOffsetGameTests.turn(user, 0, 0);
			stand.moveTo(user.getX(), user.getY(), user.getZ() + 1, 0, 0);
			stand.setYHeadRot(0);
			stand.gradualSummonWeaknessTicks = 0;
			scene.power().setResolveLevel(4);
			scene.power().setStamina(scene.power().getMaxStamina());
			var dragon = scene.mob(EntityType.ENDER_DRAGON, new Vec3(0, 12, 0));
			for (var part : dragon.getSubEntities()) {
				part.setPos(dragon.position());
			}
			// The head is beside the Stand. No eye ray along +Z can supply it or the distant body.
			dragon.head.setPos(stand.getEyePosition().add(1.5, -0.5, 0));
			var slot = LivingComponentAction.getComponent(stand);
			RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
			try {
				ActionTarget.STREAM_CODEC_UNRESOLVED_ENTITY_ID.encode(buf, new ActionTarget(dragon.head));
				ActionTarget wire = ActionTarget.STREAM_CODEC_UNRESOLVED_ENTITY_ID.decode(buf);
				slot.entityAim.setTargetFromClient(wire, level);
				helper.assertTrue(wire.getEntity() == null && slot.entityAim.isClientEntityMissing()
						&& level.getPartEntities().contains(dragon.head), move + " needs an unresolved live part id");
				if (scene.power().getAbility(move) == null) {
					scene.power().getCurTypeData()._setSkillUnlocked(move, true, false);
				}
				// Dash leaves the user's side immediately. The other actions start while following.
				EntityActionInstance action = expected == DashStrike.class
						? scene.start(move, ActionPhase.PERFORM) : scene.set(move);
				helper.assertTrue(expected.isInstance(action), move + " started the wrong action: " + action);
				if (action instanceof CrossfireShot || action instanceof DashStrike) {
					// Both actions deliberately reject every press target. Observe the resolved aim before that filter.
					ActionTarget pressed = readTarget(action, "pressedAimTarget", LivingEntity.class, stand);
					helper.assertTrue(pressed.getEntity() == dragon.head && pressed.getMainEntity() == dragon,
							move + " did not resolve the synced head before filtering");
					helper.assertTrue(action.standRotationTarget == null && action.getTaskTarget(level).isEmpty(level),
							move + " kept a press target despite its no-target rule");
				}
				else {
					if (action instanceof StandEntityChargedHeavy) {
						// A charged heavy locks on at perform start, after the user has had time to re-aim.
						action.setPhaseStart(ActionPhase.PERFORM);
						action.actionPerformStart();
					}
					helper.assertTrue(action.standRotationTarget != null && action.standRotationTarget.getEntity() == dragon.head,
							move + " did not turn to the synced head");
					if (!(action instanceof StandEntityChargedHeavy)) {
						helper.assertTrue(action.getTaskTarget(level).getEntity() == dragon.head,
								move + " did not keep the synced head as its task target");
					}
				}
				helper.assertTrue(slot.entityAim.isClientEntityMissing() && LivingComponentAction.getAimTarget(stand).isEmpty(level),
						move + " changed the shared aim while resolving a part");
				if (action instanceof StringAttackShot) {
					slot.entityAim.setTargetFromClient(ActionTarget.EMPTY, level);
					checkRoundTrip(helper, action, dragon.head, buf);
				}
			}
			finally {
				buf.release();
				slot.setAction(null, user, SyncType.NO_SYNC);
			}
		});
	}

	private static void checkRoundTrip(GameTestHelper helper, EntityActionInstance action, EnderDragonPart head,
			RegistryFriendlyByteBuf buf) {
		var level = helper.getLevel();
		buf.clear();
		EntityActionInstance.encode(buf, action);
		EntityActionInstance copy = EntityActionInstance.decode(level, buf);
		helper.assertTrue(copy instanceof StringAttackShot && copy != action && !buf.isReadable(),
				"String Attack did not round-trip through the action codec");
		helper.assertTrue(copy.standRotationTarget != null && copy.standRotationTarget.resolveEntityId(level).getEntity() == head,
				"Decoded String Attack lost the head it turns to");
		helper.assertTrue(readTarget(copy, "getActionTargetSnapshot", Level.class, level).getEntity() == head,
				"Decoded String Attack lost its saved head");
		helper.assertTrue(copy.getTaskTarget(level).getEntity() == head, "Decoded String Attack lost its task's head");
	}

	private static ActionTarget readTarget(EntityActionInstance action, String name, Class<?> parameter, Object argument) {
		try {
			Method method = EntityActionInstance.class.getDeclaredMethod(name, parameter);
			method.setAccessible(true);
			return (ActionTarget) method.invoke(action, argument);
		}
		catch (ReflectiveOperationException e) {
			throw new IllegalStateException("Could not read " + name + " for " + action.ability, e);
		}
	}
}
