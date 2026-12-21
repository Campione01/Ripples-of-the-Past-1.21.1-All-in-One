package rotp.core.gametest;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.boss.EnderDragonPart;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.impl.stands._entitybase.StandEntityBarrageAbility;
import rotp.core.impl.stands._entitybase.StandMeleeReach;
import rotp.core.impl.stands.theworld.TheWorldTSPunchAbility.TheWorldTSPunch;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTarget;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MultipartReachGameTests {
	private static final String BATCH = "multipart_reach";

	private MultipartReachGameTests() {}

	@GameTest(template = "empty", batch = BATCH)
	public static void multipartBarragePicksAgainAfterRefusal(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			scene.start("star_platinum");
			var dragon = scene.dragon;
			float before = dragon.getHealth();
			var action = scene.startBarrage();
			scene.awaitStrike(1);
			helper.assertTrue(dragon.lastPart == dragon.head && dragon.getHealth() == before,
					"The head must refuse the first hit without a retry on the dragon");

			// One empty aim between hits. The tail is visible and in reach, but outside the user's aim.
			dragon.head.setPos(dragon.position());
			var tail = dragon.getSubEntities()[3];
			tail.setPos(scene.user.getEyePosition().add(4, -0.5, 0));
			scene.tick();
			helper.assertTrue(action.getPhase() == ActionPhase.PERFORM && dragon.calls == 1,
					"The barrage stopped or hit off aim while the dragon's tail was still in sight and reach");
			tail.setPos(scene.aim());
			scene.awaitStrike(2);
			helper.assertTrue(dragon.lastPart == tail && dragon.getHealth() < before,
					"The next strike of the same barrage must pick and damage the tail");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void multipartBarrageForgetsDeadDragon(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			scene.start("star_platinum");
			var action = scene.startBarrage();
			scene.awaitStrike(1);
			scene.dragon.head.setPos(scene.dragon.position());
			scene.dragon.setHealth(0);
			helper.assertTrue(!scene.dragon.isAlive() && scene.dragon.head.isAlive(),
					"The dragon must be dead while the head still exists");
			scene.tick();
			helper.assertTrue(action.getPhase() == ActionPhase.PERFORM,
					"The dead dragon's retreating head ended the barrage");
			// Restoring the body out of reach must not revive a stale reference to the head.
			scene.dragon.setHealth(scene.dragon.getMaxHealth());
			scene.tick();
			helper.assertTrue(action.getPhase() == ActionPhase.PERFORM,
					"The barrage still tracked the dragon after it died");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void multipartBarrageNeedsSightAndReachOnOnePart(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			scene.start("star_platinum");
			scene.startBarrage();
			var dragon = scene.dragon;
			scene.wall();
			var tail = dragon.getSubEntities()[3];
			tail.setPos(scene.user.getEyePosition().add(12, -0.5, 0));
			helper.assertTrue(!StandMeleeReach.userSees(scene.user, dragon.head)
					&& StandMeleeReach.userSees(scene.user, tail), "Expected a hidden head and a visible tail");
			helper.assertTrue(StandMeleeReach.leftReach(scene.stand, dragon.head),
					"The close hidden head and distant visible tail cannot combine sight and reach");
			tail.setPos(scene.user.getEyePosition().add(4, -0.5, 0));
			helper.assertTrue(!StandMeleeReach.leftReach(scene.stand, dragon.head),
					"The visible tail is now in reach even though the head is hidden");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void multipartTimeStopPunchChecksStruckPartSight(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			scene.start("the_world");
			scene.wall();
			var stand = scene.stand;
			var dragon = scene.dragon;
			var punch = new TheWorldTSPunch((EntityActionType) scene.power.getAbility("ts_punch")) {
				ActionTarget strike() {
					performer = stand;
					setActionTargetSnapshot(new ActionTarget(dragon.head));
					return getPunchTarget(stand);
				}
			};
			dragon.head.setPos(stand.getEyePosition().add(2, -0.5, 0));
			helper.assertTrue(stand.hasLineOfSight(dragon.head) && !stand.hasLineOfSight(dragon),
					"Expected a visible head beside the wall and a hidden dragon");
			helper.assertTrue(punch.strike().getEntity() == dragon.head,
					"The time-stop punch lost the visible head because the body was behind a wall");
			dragon.setPos(scene.feet.add(10, 0, 0));
			dragon.head.setPos(scene.aim());
			helper.assertTrue(!stand.hasLineOfSight(dragon.head) && stand.hasLineOfSight(dragon),
					"Expected a hidden head and a visible dragon");
			helper.assertTrue(punch.strike().getEntity() != dragon.head,
					"The time-stop punch went through a wall to hit the hidden head");
		}
		helper.succeed();
	}

	private static final class Scene implements AutoCloseable {
		final GameTestHelper helper;
		final Vec3 feet;
		final Player user;
		final StandPower power;
		final Dragon dragon;
		final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
		StandEntity stand;

		Scene(GameTestHelper helper) {
			this.helper = helper;
			feet = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 12, 1)));
			new GameTestChunkTickets(helper).hold(feet.add(-14, 0, -14), feet.add(14, 0, 14));
			user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
			power = PowerClass.STAND.attachGet(user);
			dragon = new Dragon(helper.getLevel());
		}

		void start(String id) {
			user.moveTo(feet.x, feet.y, feet.z, 0, 0);
			user.setYHeadRot(0);
			helper.assertTrue(helper.getLevel().addFreshEntity(user), "Could not add the Stand user");
			user.getData(ModDataAttachmentTypes.PLAYER_BROADCASTED_SETTINGS.get()).standAttackTargetLock = false;
			var type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc(id));
			helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).status()
					== StandPowerTransitions.Status.APPLIED, "Could not grant " + id);
			power.setResolveLevel(4);
			helper.assertTrue(type.summon(user, power), "Could not summon " + id);
			stand = power.getSummonedStandEntity();
			stand.summonLockTicks = 0;
			stand.gradualSummonWeaknessTicks = 0;
			stand.moveTo(feet.x, feet.y, feet.z + 1.1, 0, 0);
			stand.setYHeadRot(0);
			power.setStamina(power.getMaxStamina());
			dragon.setPos(feet.add(0, 0, 12));
			helper.assertTrue(helper.getLevel().addFreshEntity(dragon), "Could not add dragon");
			for (var part : dragon.getSubEntities()) {
				part.setPos(dragon.position());
			}
			dragon.head.setPos(aim());
		}

		Vec3 aim() {
			return user.getEyePosition().add(0, -0.5, 3);
		}

		void wall() {
			for (int y = 0; y <= 5; y++) {
				BlockPos pos = BlockPos.containing(feet).offset(0, y, 2);
				blocks.put(pos, helper.getLevel().getBlockState(pos));
				helper.getLevel().setBlock(pos, Blocks.STONE.defaultBlockState(), 3);
			}
		}

		EntityActionInstance startBarrage() {
			var ability = (EntityActionType) power.getAbility("barrage");
			var action = ability.initActionOnAbilityUse(helper.getLevel(), user, stand, null);
			LivingComponentAction.getComponent(stand).setAction(action, user, SyncType.NO_SYNC);
			helper.assertTrue(StandEntityBarrageAbility.isDirectionalBarrage(stand, action)
					&& StandMeleeReach.reachesOut(stand), "Expected a reaching directional barrage");
			return action;
		}

		void tick() {
			stand.tickCount++;
			LivingComponentAction.getComponent(stand).tick();
			power.tick();
		}

		void awaitStrike(int count) {
			for (int i = 0; i < 12 && dragon.calls < count; i++) {
				tick();
			}
			helper.assertTrue(dragon.calls == count && dragon.bodyCalls == 0,
					"Expected " + count + " part hits, got " + dragon.calls + " and " + dragon.bodyCalls + " direct hits");
		}

		@Override
		public void close() {
			if (stand != null) {
				LivingComponentAction.getComponent(stand).setAction(null, user, SyncType.NO_SYNC);
			}
			dragon.discard();
			if (power.isSummoned()) {
				power.getPowerType().forceUnsummon(user, power);
			}
			user.discard();
			blocks.forEach((pos, state) -> helper.getLevel().setBlock(pos, state, 3));
		}
	}

	private static final class Dragon extends EnderDragon {
		int calls;
		int bodyCalls;
		EnderDragonPart lastPart;

		Dragon(Level level) {
			super(EntityType.ENDER_DRAGON, level);
		}

		@Override
		public boolean hurt(EnderDragonPart part, DamageSource source, float amount) {
			lastPart = part;
			return ++calls > 1 && super.hurt(part, source, amount);
		}

		@Override
		public boolean hurt(DamageSource source, float amount) {
			bodyCalls++;
			return super.hurt(source, amount);
		}
	}
}
