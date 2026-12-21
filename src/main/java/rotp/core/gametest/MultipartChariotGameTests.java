package rotp.core.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.EnderDragonPart;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.core.JojoMod;
import rotp.core.gametest.StandTaskTargetOffsetGameTests.Scene;
import rotp.core.impl.stands._entitybase.StandEntityBarrageAbility;
import rotp.core.impl.stands._entitybase.StandEntityHeavyPunchAbility;
import rotp.core.impl.stands.silverchariot.SilverChariotBarrageAbility.SilverChariotBarrage;
import rotp.core.impl.stands.silverchariot.SilverChariotDashAttackAbility.DashStrike;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.subsystems.target.HitResultUtil;
import rotp.core.subsystems.target.StandPrecisionRay;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MultipartChariotGameTests {
	private static final String BATCH = "multipart_chariot";

	private MultipartChariotGameTests() {}

	@GameTest(template = "empty", batch = BATCH)
	public static void multipartChariotBarrageHead(GameTestHelper helper) {
		strike(helper, true, false);
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void multipartChariotDashHead(GameTestHelper helper) {
		strike(helper, false, false);
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void multipartChariotDashVisibleHead(GameTestHelper helper) {
		strike(helper, false, true);
	}

	private static void strike(GameTestHelper helper, boolean barrage, boolean wall) {
		Vec3 feet = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 12, 1)));
		new GameTestChunkTickets(helper).hold(feet.add(-14, 0, -14), feet.add(14, 0, 14));
		StandTaskTargetOffsetGameTests.withStand(helper, "silver_chariot", scene -> {
			var level = helper.getLevel();
			var user = scene.user();
			var stand = scene.stand();
			var power = scene.power();
			user.moveTo(feet.x, feet.y, feet.z, 0, 0);
			StandTaskTargetOffsetGameTests.turn(user, 0, 0);
			user.getData(ModDataAttachmentTypes.PLAYER_BROADCASTED_SETTINGS.get()).standAttackTargetLock = false;
			power.setResolveLevel(4);
			power.setStamina(power.getMaxStamina());
			stand.gradualSummonWeaknessTicks = 0;
			stand.moveTo(feet.x, feet.y, feet.z + 1, 0, 0);
			stand.setYHeadRot(0);
			String move = barrage ? "melee_barrage" : "dash_attack";
			if (power.getAbility(move) == null) {
				power.getCurTypeData()._setSkillUnlocked(move, true, false);
			}
			var action = scene.start(move, ActionPhase.PERFORM);
			helper.assertTrue(barrage ? action instanceof SilverChariotBarrage : action instanceof DashStrike,
					"Wrong action for Silver Chariot " + move);
			stand.moveTo(feet.x, feet.y, feet.z + 1, 0, 0);
			stand.setYHeadRot(0);
			var dragon = new ObservedDragon(level);
			dragon.setPos(feet.add(0, 0, 10));
			helper.assertTrue(level.addFreshEntity(dragon), "Could not add the dragon");
			scene.spawned().add(dragon);
			for (EnderDragonPart part : dragon.getSubEntities()) {
				part.setPos(dragon.position());
			}
			dragon.head.setPos(stand.getEyePosition().add(0, -0.5, wall ? 2.85 : 2));
			float before = dragon.getHealth();
			var slot = LivingComponentAction.getComponent(stand);
			if (barrage) {
				var pick = StandEntityBarrageAbility.clipDirectionalBarrageTarget(stand, action, 1.0F);
				helper.assertTrue(pick.getEntity() == dragon.head && pick.getMainEntity() == dragon,
						"Expected the barrage to aim at the head, picked " + pick.getEntity());
				for (int tick = 0; tick < 12 && dragon.partCalls == 0 && dragon.ownerCalls == 0; tick++) {
					stand.tickCount++;
					slot.tick();
					power.tick();
				}
			}
			else if (wall) {
				dashPastHiddenTail(scene, dragon, (DashStrike) action);
			}
			else {
				action.actionTick();
			}
			float loss = before - dragon.getHealth();
			helper.assertTrue(dragon.partCalls == 1 && dragon.lastPart == dragon.head && dragon.ownerCalls == 0,
					move + " expected one head hit, got " + dragon.partCalls + " part and " + dragon.ownerCalls
							+ " direct owner calls, last part " + dragon.lastPart + ", health loss " + loss);
			helper.assertTrue(loss > 0 && Math.abs(loss - dragon.amount) < 0.001F,
					move + " expected full head damage " + dragon.amount + ", lost " + loss);
			slot.setAction(null, user, SyncType.NO_SYNC);
		});
		helper.succeed();
	}

	private static void dashPastHiddenTail(Scene scene, ObservedDragon dragon, DashStrike action) {
		var helper = scene.helper();
		var level = helper.getLevel();
		var stand = scene.stand();
		Vec3 eye = stand.getEyePosition();
		EnderDragonPart tail = dragon.getSubEntities()[3];
		tail.setPos(eye.add(1.1, -tail.getBbHeight() * 0.5, 1.55));
		// An independent hit keeps a miss on the dragon from being masked by the dash's empty-ray re-aim.
		var cow = scene.cow(new Vec3(0, 0.6, 2.5));
		float health = cow.getHealth();
		BlockPos block = BlockPos.containing(eye).offset(1, 0, 1);
		var lower = level.getBlockState(block);
		var upper = level.getBlockState(block.above());
		helper.assertTrue(lower.isAir() && upper.isAir(), "Expected space for the side wall");
		try {
			level.setBlock(block, Blocks.STONE.defaultBlockState(), 2);
			level.setBlock(block.above(), Blocks.STONE.defaultBlockState(), 2);
			double reach = stand.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE);
			var first = HitResultUtil.clipMultipleEntities(stand, reach, StandPrecisionRay.canTarget(stand),
					0.25D, stand.getPrecision()).stream().filter(hit -> hit.getMainEntity() == dragon).findFirst();
			helper.assertTrue(first.isPresent() && first.get().getEntity() == tail
					&& StandEntityHeavyPunchAbility.wallHidesFromStand(stand, tail)
					&& !StandEntityHeavyPunchAbility.wallHidesFromStand(stand, dragon.head),
					"The nearer tail must be hidden while the head is visible, first contact " + first);
			action.actionTick();
			helper.assertTrue(cow.getHealth() < health, "The dash missed its independent target");
		}
		finally {
			level.setBlock(block.above(), upper, 2);
			level.setBlock(block, lower, 2);
		}
	}

	private static final class ObservedDragon extends EnderDragon {
		private int partCalls;
		private int ownerCalls;
		private EnderDragonPart lastPart;
		private float amount;

		ObservedDragon(Level level) {
			super(EntityType.ENDER_DRAGON, level);
		}

		@Override
		public boolean hurt(EnderDragonPart part, DamageSource source, float damage) {
			partCalls++;
			lastPart = part;
			amount = damage;
			return super.hurt(part, source, damage);
		}

		@Override
		public boolean hurt(DamageSource source, float damage) {
			ownerCalls++;
			return super.hurt(source, damage);
		}
	}
}
