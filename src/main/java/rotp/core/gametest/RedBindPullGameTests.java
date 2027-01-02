package rotp.core.gametest;

import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.impl.stands.magiciansred.MRRedBindEntity;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.input.AbilityInput.InputEventType;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * 1.16 MRRedBindEntity drew its catch to Magician's Red by 0.2 blocks a tick. It moved the catch outright
 * (OwnerBoundProjectileEntity.doDragEntity), since the bind's own hold sets every motion to 0, and did so on both sides.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RedBindPullGameTests {
	private static final short KEY = 31;
	private static final double PULL = 0.2;
	private static final int TICKS = 5;

	private RedBindPullGameTests() {}

	@GameTest(template = "empty")
	public static void redBindDrawsACreatureIn(GameTestHelper helper) {
		Cow cow = EntityType.COW.create(helper.getLevel());
		helper.assertTrue(cow != null, "fixture: no cow");
		cow.setNoGravity(true);
		try (Scene scene = new Scene(helper)) {
			Vec3 at = scene.ahead();
			cow.moveTo(at.x, at.y, at.z, 0, 0);
			helper.assertTrue(helper.getLevel().addFreshEntity(cow), "fixture: could not add the cow");
			MRRedBindEntity bind = scene.bind(cow);
			for (int tick = 1; tick <= TICKS; tick++) {
				double before = scene.stand.distanceTo(cow);
				bind.tick();
				helper.getLevel().tickNonPassenger(cow);
				helper.assertTrue(cow.hasEffect(ModStatusEffects.IMMOBILIZE), "The bind no longer holds the cow");
				double drawn = before - scene.stand.distanceTo(cow);
				helper.assertTrue(Math.abs(drawn - PULL) < 1.0E-3, "Red Bind drew the cow in by " + drawn + " in tick " + tick);
			}
		}
		finally {
			cow.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void redBindDrawsAPlayerInOnBothSides(GameTestHelper helper) {
		var server = helper.getLevel().getServer();
		boolean pvp = server.isPvpAllowed();
		server.setPvpAllowed(true);
		try (Scene scene = new Scene(helper)) {
			ServerPlayer caught = GameTestPlayers.addServerPlayer(helper, "BoundPlayer", scene.ahead(), packet -> {});
			try {
				// nothing hurts a player in the first three seconds in the world
				for (int tick = 0; tick < 60; tick++) {
					caught.tick();
				}
				MRRedBindEntity bind = scene.bind(caught);
				Vec3 start = caught.position();
				caught.hurtMarked = false;
				bind.tick();
				assertDrawn(helper, scene, caught, start, "server");
				helper.assertTrue(!caught.hurtMarked, "The server sends the bound player a motion");

				// a server player cannot move in a client's level: the client's own player, with the effect it was told of
				Player own = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
				own.setId(caught.getId());
				own.setPos(start);
				own.addEffect(new MobEffectInstance(ModStatusEffects.IMMOBILIZE, 100));
				new GameTestClientLevel(helper.getLevel()).play(bind::tick, bind, own);
				assertDrawn(helper, scene, own, start, "player's own client");
			}
			finally {
				caught.discard();
			}
		}
		finally {
			server.setPvpAllowed(pvp);
		}
		helper.succeed();
	}

	private static void assertDrawn(GameTestHelper helper, Scene scene, LivingEntity caught, Vec3 start, String side) {
		double drawn = scene.stand.position().distanceTo(start) - scene.stand.distanceTo(caught);
		helper.assertTrue(Math.abs(drawn - PULL) < 1.0E-3, "Red Bind drew the player in by " + drawn + " on the " + side);
	}

	private static final class Scene implements AutoCloseable {
		private final GameTestHelper helper;
		private final ServerPlayer user;
		private final StandPower power;
		private final StandEntity stand;

		private Scene(GameTestHelper helper) {
			this.helper = helper;
			// above the barriers around the plot
			Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 8, 1)));
			user = GameTestPlayers.addServerPlayer(helper, "RedBindUser", at, packet -> {});
			StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("magicians_red"));
			power = PowerClass.STAND.attachGet(user);
			helper.assertTrue(type != null && StandPowerTransitions.insert(power, new StandInstance(type)).applied(),
					"fixture: could not give Magician's Red");
			power.skipProgression();
			power.setStamina(power.getMaxStamina());
			helper.assertTrue(type.summon(user, power), "fixture: could not summon Magician's Red");
			stand = power.getSummonedStandEntity();
			stand.summonLockTicks = 0;
		}

		private Vec3 ahead() {
			return stand.position().add(0, 0, 3.5);
		}

		/** The bind thrown by the held key, on the catch. */
		private MRRedBindEntity bind(LivingEntity caught) {
			power.recomputeAvailableMoves();
			GameTestClientPackets.press(user, KEY, power.getAbility("red_bind"), InputEventType.PRESS_HOLD);
			MRRedBindEntity bind = null;
			for (int tick = 0; tick < 40 && (bind == null || bind.getEntityAttachedTo() != caught); tick++) {
				if (bind == null) {
					stand.tickCount++;
					LivingComponentAction.getComponent(stand).tick();
					bind = helper.getLevel().getEntitiesOfClass(MRRedBindEntity.class, stand.getBoundingBox().inflate(8),
							thrown -> thrown.getOwner() == stand).stream().findFirst().orElse(null);
				}
				else {
					bind.tick();
				}
			}
			helper.assertTrue(bind != null && bind.getEntityAttachedTo() == caught && stand.distanceTo(caught) > 3,
					"fixture: the bind did not catch, " + bind + ", " + stand.distanceTo(caught) + " blocks away");
			return bind;
		}

		@Override
		public void close() {
			helper.getLevel().getEntitiesOfClass(MRRedBindEntity.class, user.getBoundingBox().inflate(16),
					thrown -> thrown.getOwner() == stand).forEach(MRRedBindEntity::discard);
			power.getPowerType().forceUnsummon(user, power);
			user.discard();
		}
	}
}
