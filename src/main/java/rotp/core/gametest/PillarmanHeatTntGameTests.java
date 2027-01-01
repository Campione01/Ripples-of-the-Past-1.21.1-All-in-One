package rotp.core.gametest;

import java.util.function.Consumer;

import rotp.core.core.JojoMod;
import rotp.core.impl.powers.pillarman.PillarmanMode;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.type.UsableInHand;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** 1.16 GameplayEventHandler.onEntityInteract: a Pillar Man in heat mode eats primed TNT, unless the interaction is vetoed. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PillarmanHeatTntGameTests {
	private PillarmanHeatTntGameTests() {}

	@GameTest(template = "empty")
	public static void aVetoedInteractionEatsNoTnt(GameTestHelper helper) {
		var level = helper.getLevel();
		Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
		var user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		user.moveTo(at.x, at.y, at.z, 0, 0);
		PlayerPower power = PowerClass.PLAYER_POWER.attachGet(user);
		helper.assertTrue(level.addFreshEntity(user), "Could not add the Pillar Man");
		PrimedTnt tnt = new PrimedTnt(level, at.x + 1, at.y, at.z, null);
		tnt.setFuse(200);
		Consumer<PlayerInteractEvent.EntityInteract> veto = event -> {
			if (event.getTarget() == tnt) event.setCanceled(true);
		};
		try {
			power.setPowerType(ModPlayerPowers.PILLAR_MAN.get());
			var data = PlayerPower.getPowerData(user, ModPlayerPowers.PILLAR_MAN).orElseThrow();
			data.setEvolutionStage(2, user);
			helper.assertTrue(level.addFreshEntity(tnt), "Could not add the TNT");
			EntityHitResult aim = new EntityHitResult(tnt);
			boolean keptInNoMode = UsableInHand.takesRightClick(user, aim);
			data.setMode(PillarmanMode.HEAT, user);
			helper.assertTrue(UsableInHand.takesRightClick(user, aim) && !keptInNoMode,
					"In a Stand's arms' mode the TNT is struck instead of eaten, or kept from the arms of one who does not eat it");
			NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, false, PlayerInteractEvent.EntityInteract.class, veto);
			try {
				NeoForge.EVENT_BUS.post(new PlayerInteractEvent.EntityInteract(user, InteractionHand.MAIN_HAND, tnt));
			}
			finally {
				NeoForge.EVENT_BUS.unregister(veto);
			}
			helper.assertTrue(!tnt.isRemoved(), "A Pillar Man ate TNT through a vetoed interaction");
			NeoForge.EVENT_BUS.post(new PlayerInteractEvent.EntityInteract(user, InteractionHand.MAIN_HAND, tnt));
			helper.assertTrue(tnt.isRemoved(), "Fixture: a heat-mode Pillar Man did not eat primed TNT");
		}
		finally {
			tnt.discard();
			user.discard();
		}
		helper.succeed();
	}
}
