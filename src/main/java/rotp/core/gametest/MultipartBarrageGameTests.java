package rotp.core.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.EnderDragonPart;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.impl.stands._entitybase.StandEntityBarrageAbility;
import rotp.core.impl.stands._entitybase.StandEntityBarrageAbility.StandEntityBarrage;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandInstance;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MultipartBarrageGameTests {
	private MultipartBarrageGameTests() {}

	@GameTest(template = "empty", batch = "multipart_barrage")
	public static void multipartStarPlatinumFullBarrageDamage(GameTestHelper helper) {
		Vec3 feet = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 12, 1)));
		new GameTestChunkTickets(helper).hold(feet.add(-14, 0, -14), feet.add(14, 0, 14));
		Result head = measure(helper, feet, Target.DRAGON_HEAD);
		Result tail = measure(helper, feet, Target.DRAGON_TAIL);
		Result golem = measure(helper, feet, Target.IRON_GOLEM);
		JojoMod.LOGGER.info("Star Platinum full barrage (Resolve level 4, no Resolve effect): "
				+ "dragon head {}, dragon tail {}, iron golem {}", head, tail, golem);
		helper.assertTrue(head.ticks == golem.ticks && tail.ticks == golem.ticks
				&& head.punches == golem.punches && tail.punches == golem.punches,
				"Expected the same full barrage on each target: " + head + ", " + tail + ", " + golem);
		helper.succeed();
	}

	private enum Target { DRAGON_HEAD, DRAGON_TAIL, IRON_GOLEM }

	private record Result(int ticks, int punches, double damageHP) {}

	private static Result measure(GameTestHelper helper, Vec3 feet, Target target) {
		var level = helper.getLevel();
		var user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		var power = PowerClass.STAND.attachGet(user);
		var type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("star_platinum"));
		LivingEntity body = target == Target.IRON_GOLEM ? EntityType.IRON_GOLEM.create(level)
				: EntityType.ENDER_DRAGON.create(level);
		helper.assertTrue(body != null, "Could not create " + target);
		try {
			user.moveTo(feet.x, feet.y, feet.z, 0, 0);
			user.setYHeadRot(0);
			helper.assertTrue(level.addFreshEntity(user), "Could not add the Stand user");
			user.getData(ModDataAttachmentTypes.PLAYER_BROADCASTED_SETTINGS.get()).standAttackTargetLock = false;
			helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).status()
					== StandPowerTransitions.Status.APPLIED, "Could not grant Star Platinum");
			power.setResolveLevel(4);
			helper.assertTrue(type.summon(user, power), "Could not summon Star Platinum");
			var stand = power.getSummonedStandEntity();
			stand.summonLockTicks = 0;
			stand.gradualSummonWeaknessTicks = 0;
			stand.moveTo(feet.x, feet.y, feet.z + 1.1, 0, 0);
			stand.setYHeadRot(0);
			power.setStamina(power.getMaxStamina());

			body.setPos(feet.add(0, 0, body instanceof EnderDragon ? 10 : 3));
			helper.assertTrue(level.addFreshEntity(body), "Could not add " + target);
			Entity contact = body;
			if (body instanceof EnderDragon dragon) {
				for (EnderDragonPart part : dragon.getSubEntities()) {
					part.setPos(dragon.position());
				}
				contact = target == Target.DRAGON_HEAD ? dragon.head : dragon.getSubEntities()[3];
				contact.setPos(user.getEyePosition().add(0, -0.5, 3));
			}

			var slot = LivingComponentAction.getComponent(stand);
			var ability = (EntityActionType) power.getAbility("barrage");
			var action = (StandEntityBarrage) ability.initActionOnAbilityUse(level, user, stand, null);
			slot.setAction(action, user, SyncType.NO_SYNC);
			helper.assertTrue(StandEntityBarrageAbility.isDirectionalBarrage(stand, action),
					"Expected Star Platinum's directional barrage");
			int duration = StandEntityBarrageAbility.getBarrageHoldDurationMax(stand);
			helper.assertTrue(duration > 0 && duration < Integer.MAX_VALUE, "Expected a finite barrage");
			stand.getRandom().setSeed(0L);
			int punches = 0;
			double damage = 0;
			// Advance the production action and power with both actors stationary. Restore only the
			// measured health loss, leaving hurt cooldowns and every damage rule to the attack.
			for (int tick = 1; tick <= duration; tick++) {
				float before = body.getHealth();
				body.tickCount++;
				stand.tickCount++;
				slot.tick();
				power.tick();
				helper.assertTrue(slot.getAction() == action && action.getPhase() == ActionPhase.PERFORM
						&& action.getPhaseTick() == tick && action.hitsThisTick > 0 && action.punchedTarget != null
						&& action.punchedTarget.getEntity() == contact && action.punchedTarget.getMainEntity() == body,
						"Lost " + target + " on barrage tick " + tick + " of " + duration);
				float lost = before - body.getHealth();
				helper.assertTrue(body.isAlive() && lost > 0, target + " lost " + lost + " HP on tick " + tick);
				punches += action.hitsThisTick;
				damage += lost;
				body.setHealth(before);
			}
			stand.tickCount++;
			slot.tick();
			power.tick();
			helper.assertTrue(action.getPhase() == ActionPhase.RECOVERY && action.hitsThisTick == 0
					&& body.getHealth() == body.getMaxHealth(), "Barrage did not stop at " + duration + " on " + target);
			slot.setAction(null, user, SyncType.NO_SYNC);
			return new Result(duration, punches, damage);
		}
		finally {
			body.discard();
			if (power.isSummoned()) {
				type.forceUnsummon(user, power);
			}
			user.discard();
		}
	}
}
