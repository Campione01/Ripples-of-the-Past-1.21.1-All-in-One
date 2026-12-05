package rotp.core.gametest;

import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import rotp.core.core.JojoMod;
import rotp.core.network.s2c.TrResetDeathTimePacket;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerCombatKillPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * UC-D23: Mandom's rewind loaded a dead player's health of before his death back into him where he lay. He lived again
 * on the server, but nothing told his client: it stayed on its death screen, whose respawn button the server ignores
 * while he has health.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class InPlaceRevivalGameTests {
	private InPlaceRevivalGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 40, batch = "jojo_ripples_in_place_revival")
	public static void aPlayerLoadedBackToLifeWhereHeLayIsToldHeLives(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		ServerPlayer revived = scene.player(1.5, 2.0, 1.5);
		ServerPlayer respawning = scene.player(3.5, 2.0, 3.5);
		CompoundTag beforeDeath = revived.saveWithoutId(new CompoundTag());

		helper.runAfterDelay(1, () -> {
			revived.kill();
			respawning.kill();
			helper.assertTrue(revived.isDeadOrDying() && respawning.isDeadOrDying(), "Fixture: both players died");
			helper.assertTrue(killShown(scene, revived) && killShown(scene, respawning),
					"Fixture: both clients were told of their deaths, which opens a death screen");
		});
		helper.runAfterDelay(3, () -> {
			helper.assertTrue(notices(scene, revived) == 0, "no client is told a player lives while he lies dead");
			// what Mandom's rewind does with a player: his data of the mark, loaded into the player object he is now
			CompoundTag now = revived.saveWithoutId(new CompoundTag());
			for (String key : new String[] {"Health", "HurtTime", "HurtByTimestamp", "DeathTime", "AbsorptionAmount"}) {
				if (beforeDeath.contains(key)) {
					now.put(key, beforeDeath.get(key));
				}
			}
			now.remove("active_effects");
			revived.load(now);
			helper.assertTrue(revived.isAlive() && !revived.isRemoved(), "Fixture: the loaded health brought him back");
			ServerPlayer respawned = scene.server.getPlayerList().respawn(respawning, false, Entity.RemovalReason.KILLED);
			respawned.connection.player = respawned;
			helper.assertTrue(respawned != respawning && respawned.getId() == respawning.getId(),
					"Fixture: the respawn made a new player object under the same entity id");
		});
		helper.runAfterDelay(6, () -> {
			helper.assertTrue(notices(scene, revived) == 1,
					"his client and those around him are told once that he lives, which takes his client off its death"
					+ " screen: " + notices(scene, revived) + " notices");
			helper.assertTrue(revived.isAlive() && revived.deathTime == 0, "he is alive and not dying");
			helper.assertTrue(notices(scene, respawning) == 0,
					"a player who respawned is not told he lives: his respawn did it");
			helper.succeed();
		});
	}

	private static boolean killShown(WorldHistoryScene scene, ServerPlayer player) {
		return scene.sentToPlayers.stream().flatMap(InPlaceRevivalGameTests::unbundle)
				.anyMatch(packet -> packet instanceof ClientboundPlayerCombatKillPacket kill
						&& kill.playerId() == player.getId());
	}

	private static long notices(WorldHistoryScene scene, ServerPlayer player) {
		return scene.sentToPlayers.stream().flatMap(InPlaceRevivalGameTests::unbundle)
				.filter(packet -> packet instanceof ClientboundCustomPayloadPacket custom
						&& custom.payload() instanceof TrResetDeathTimePacket notice
						&& notice.entityId() == player.getId())
				.count();
	}

	private static Stream<Packet<?>> unbundle(Packet<?> packet) {
		if (packet instanceof ClientboundBundlePacket bundle) {
			return StreamSupport.stream(bundle.subPackets().spliterator(), false)
					.flatMap(InPlaceRevivalGameTests::unbundle);
		}
		return Stream.of(packet);
	}
}
