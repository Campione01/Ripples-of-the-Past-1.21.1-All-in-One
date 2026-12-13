package rotp.core.gametest;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import rotp.core.api.interplay.Element;
import rotp.core.api.interplay.Interplay;
import rotp.core.core.JojoMod;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.gametest.StandTaskTargetOffsetGameTests.Scene;
import rotp.core.impl.stands.magiciansred.MRFlameEntity;
import rotp.core.init.ModDamageTypes;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.DamageUtil;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.SmallFireball;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SilverChariotFlameInterplayGameTests {
	private SilverChariotFlameInterplayGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 80)
	public static void rapierDeflectsVanillaFireAtFour(GameTestHelper helper) {
		StandTaskTargetOffsetGameTests.withStand(helper, "silver_chariot", scene -> {
			scene.power().setResolveLevel(4);
			StandEntity stand = scene.stand();
			SmallFireball shot = fireball(scene);
			helper.assertTrue(stand.deflectSilverChariotTargetProjectile(shot)
					&& stand.isSilverChariotRapierOnFire(), "Deflecting a vanilla small fireball must light the blade");
		});
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 80)
	public static void rapierContactDoesNotDeflectAtZero(GameTestHelper helper) {
		StandTaskTargetOffsetGameTests.withStand(helper, "silver_chariot", scene -> {
			scene.power().setResolveLevel(0);
			StandEntity stand = scene.stand();
			SmallFireball shot = fireball(scene);
			Vec3 velocity = shot.getDeltaMovement();
			Vec3 pos = shot.position();
			helper.assertTrue(!stand.deflectSilverChariotTargetProjectile(shot) && shot.position().equals(pos)
					&& shot.getDeltaMovement().equals(velocity) && stand.isSilverChariotRapierOnFire(),
					"Contact with a struck fireball lights the blade without redirecting it at Resolve 0");
		});
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 80)
	public static void rapierLightsOnBurningHitAtTwo(GameTestHelper helper) {
		StandTaskTargetOffsetGameTests.withStand(helper, "silver_chariot", scene -> {
			scene.power().setResolveLevel(2);
			StandEntity stand = scene.stand();
			for (boolean burning : new boolean[] {false, true}) {
				Zombie victim = scene.mob(EntityType.ZOMBIE, new Vec3(0, 0, 1));
				if (burning) victim.igniteForTicks(60);
				DamageSource source = DamageUtil.make(helper.getLevel(), ModDamageTypes.STAND_ATTACK, stand);
				((DamageSourceModified) source).jojo_ripples$setStandPower(scene.power());
				helper.assertTrue(victim.isOnFire() == burning && stand.hurtWithStandAttack(victim, source, 1.0F),
						"Setup requires a successful rapier hit on a zombie, burning=" + burning);
				helper.assertTrue(stand.isSilverChariotRapierOnFire() == burning,
						"Only the burning zombie should light the blade at Resolve 2");
			}
		});
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 80)
	public static void rapierSweepsThroughFriendlyFlame(GameTestHelper helper) {
		StandTaskTargetOffsetGameTests.withStand(helper, "silver_chariot", scene ->
			StandTaskTargetOffsetGameTests.withStand(helper, "magicians_red", red -> {
				StandEntity stand = scene.stand();
				EntityActionInstance sweep = prepareSweep(scene);
				Vec3 away = stand.position().add(0, 0, -8);
				red.user().setPos(away);
				red.stand().setPos(away);
				MRFlameEntity flame = new MRFlameEntity(red.stand(), helper.getLevel());
				flame.setPos(stand.getEyePosition().add(0, 0, 1.5));
				Vec3 flight = new Vec3(0, 0, 0.5);
				flame.setDeltaMovement(flight);
				helper.assertTrue(helper.getLevel().addFreshEntity(flame), "Could not add Red's outgoing flame");
				scene.spawned().add(flame);
				var board = helper.getLevel().getScoreboard();
				Map<String, PlayerTeam> previous = new LinkedHashMap<>();
				previous.put(scene.user().getScoreboardName(), scene.user().getTeam());
				previous.put(red.user().getScoreboardName(), red.user().getTeam());
				PlayerTeam team = board.addPlayerTeam("rapier_" + UUID.randomUUID().toString().substring(0, 8));
				try {
					team.setAllowFriendlyFire(false);
					previous.keySet().forEach(name -> board.addPlayerToTeam(name, team));
					helper.assertTrue(stand.isAlliedTo(red.stand()), "The two Stands must be allied");
					sweep.actionPerformStart();
					helper.assertTrue(stand.isSilverChariotRapierOnFire() && flame.isAlive()
							&& flame.getDeltaMovement().equals(flight) && flame.getOwner() == red.stand(),
							"The sweep should keep its new flame without deflecting or consuming Red's shot");
				}
				finally {
					board.removePlayerTeam(team);
					previous.forEach((name, old) -> {
						if (old != null) board.addPlayerToTeam(name, old);
					});
				}
			}));
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 80)
	public static void rapierSweepUsesExposedFireOnly(GameTestHelper helper) {
		checkBlock(helper, Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, false), 2, false, false);
		checkBlock(helper, Blocks.LAVA.defaultBlockState(), -2, false, false);
		checkBlock(helper, Blocks.LAVA.defaultBlockState(), 2, true, false);
		checkBlock(helper, Blocks.FIRE.defaultBlockState(), 2, false, true);
		checkBlock(helper, Blocks.CAMPFIRE.defaultBlockState(), 2, false, true);
		checkBlock(helper, Blocks.LAVA.defaultBlockState(), 2, false, true);
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 80)
	public static void wetRapierGoesOutInOneTick(GameTestHelper helper) {
		for (boolean field : new boolean[] {false, true}) {
			StandTaskTargetOffsetGameTests.withStand(helper, "silver_chariot", scene -> {
				scene.power().setResolveLevel(4);
				StandEntity stand = scene.stand();
				stand.updatePosition(scene.user());
				helper.assertTrue(stand.deflectSilverChariotTargetProjectile(fireball(scene))
						&& stand.isSilverChariotRapierOnFire(), "Setup requires a burning rapier");
				Level level = helper.getLevel();
				BlockPos pos = stand.blockPosition();
				BlockState before = level.getBlockState(pos);
				try {
					if (field) Interplay.field(scene.user(), stand.position(), 4.0, Element.WATER, 20);
					else level.setBlock(pos, Blocks.WATER.defaultBlockState(), 2);
					stand.tick();
					helper.assertTrue(stand.isAlive() && stand.isSilverChariotRapierVisible()
							&& !stand.isSilverChariotRapierOnFire(), "Wet blade still burning after one tick, field=" + field);
				}
				finally {
					if (field) Interplay.clearField(scene.user(), Element.WATER);
					else level.setBlock(pos, before, 2);
				}
			});
		}
		helper.succeed();
	}

	private static SmallFireball fireball(Scene scene) {
		SmallFireball shot = EntityType.SMALL_FIREBALL.create(scene.helper().getLevel());
		scene.helper().assertTrue(shot != null, "Could not create a small fireball");
		scene.spawned().add(shot);
		shot.setPos(scene.stand().getEyePosition().add(0, 0, 1));
		shot.setDeltaMovement(0, 0, -0.5);
		return shot;
	}

	private static EntityActionInstance prepareSweep(Scene scene) {
		scene.power().setResolveLevel(2);
		EntityActionInstance sweep = scene.set("sweeping_attack");
		StandEntity stand = scene.stand();
		Vec3 pos = scene.user().position();
		stand.moveTo(pos.x, pos.y, pos.z, 0, 0);
		stand.setYHeadRot(0);
		stand.setYBodyRot(0);
		return sweep;
	}

	private static void checkBlock(GameTestHelper helper, BlockState source, int dz, boolean wall, boolean expected) {
		StandTaskTargetOffsetGameTests.withStand(helper, "silver_chariot", scene -> {
			EntityActionInstance sweep = prepareSweep(scene);
			StandEntity stand = scene.stand();
			Level level = stand.level();
			BlockPos pos = stand.blockPosition().offset(0, 0, dz);
			Map<BlockPos, BlockState> previous = new LinkedHashMap<>();
			try {
				previous.put(pos, level.getBlockState(pos));
				previous.put(pos.below(), level.getBlockState(pos.below()));
				level.setBlock(pos.below(), Blocks.STONE.defaultBlockState(), 2);
				level.setBlock(pos, source, 2);
				if (wall) {
					for (int y = 0; y < 3; y++) {
						BlockPos block = stand.blockPosition().offset(0, y, 1);
						previous.put(block, level.getBlockState(block));
						level.setBlock(block, Blocks.STONE.defaultBlockState(), 2);
					}
				}
				helper.assertTrue(level.getBlockState(pos).equals(source), "Setup lost fire source " + source);
				sweep.actionPerformStart();
				helper.assertTrue(stand.isSilverChariotRapierOnFire() == expected,
						"Unexpected sweep ignition for " + source + ", dz=" + dz + ", wall=" + wall);
			}
			finally {
				previous.forEach((p, state) -> level.setBlock(p, state, 2));
			}
		});
	}
}
