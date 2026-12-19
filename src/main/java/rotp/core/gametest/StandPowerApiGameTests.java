package rotp.core.gametest;

import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;

import rotp.core.core.EventHandler;
import rotp.core.core.JojoMod;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.soul.SoulEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Stand power entry points whose failure paths must leave no false state behind. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandPowerApiGameTests {
	private StandPowerApiGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void expForAnEntityWithNoStandPowerIsNone(GameTestHelper helper) {
		Pig pig = EntityType.PIG.create(helper.getLevel());
		try {
			helper.assertTrue(StandPower.get(pig) == null, "Fixture: a new pig already has a Stand power");
			int added = StandPower.addExp(pig, 1.0F);
			helper.assertTrue(added == 0, "A pig with no Stand power gained " + added + " Stand exp");
		}
		finally {
			pig.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aSoulTheLevelRefusesIsNotAwaited(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		FakePlayer user = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "RefusedSoul"));
		Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
		user.moveTo(at.x, at.y, at.z, 0, 0);
		user.setGameMode(GameType.SURVIVAL);
		StandPower power = PowerClass.STAND.attachGet(user);
		Consumer<EntityJoinLevelEvent> refuse = event -> {
			if (event.getEntity() instanceof SoulEntity soul && soul.getOriginEntity() == user) {
				event.setCanceled(true);
			}
		};
		NeoForge.EVENT_BUS.addListener(EntityJoinLevelEvent.class, refuse);
		try {
			power.setStand(ModStands.STAR_PLATINUM.get());
			power.setResolveLevel(1);
			power.syncToPlayer(user);
			helper.assertTrue(power.canSpawnSoulOnDeath() && power.willSoulSpawn(),
					"Fixture: the Stand user's soul cannot spawn");
			user.setHealth(0.0F);
			EventHandler.onLivingDeath(new LivingDeathEvent(user, level.damageSources().generic()));
			helper.assertTrue(!power.willSoulSpawn(),
					"A soul the level refused to add left the client waiting for it");
		}
		finally {
			NeoForge.EVENT_BUS.unregister(refuse);
			power.setStand(null);
			user.getAdvancements().stopListening();
			user.discard();
		}
		helper.succeed();
	}
}
