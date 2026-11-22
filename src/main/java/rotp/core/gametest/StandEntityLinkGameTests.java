package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.init.power.ModStands;
import rotp.core.network.s2c.TrSetStandEntityPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.EntityStandType;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandEntityLinkGameTests {
	private StandEntityLinkGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 120)
	public static void unsummonedSpectatorSendsNoLinkPacketsFor100Ticks(GameTestHelper helper) {
		var fixture = new Fixture(helper);
		try {
			helper.assertTrue(helper.getLevel().addFreshEntity(fixture.player), "Could not track the mock player");
			fixture.player.setGameMode(GameType.SPECTATOR);
			helper.assertTrue(!fixture.power.canUsePower() && !fixture.power.isSummoned(),
					"Expected a spectator with no Stand out");
			fixture.connection.links.clear();
			helper.runAfterDelay(100, () -> {
				try (fixture) {
					helper.assertTrue(fixture.connection.links.isEmpty(),
							"Expected 0 link packets over 100 spectator ticks, got " + fixture.connection.links.size());
				}
				helper.succeed();
			});
		}
		catch (RuntimeException | Error failure) {
			fixture.close();
			throw failure;
		}
	}

	@GameTest(template = "empty")
	public static void realForcedUnsummonSendsExactlyOneClear(GameTestHelper helper) {
		try (var fixture = new Fixture(helper)) {
			helper.assertTrue(helper.getLevel().addFreshEntity(fixture.player), "Could not add the mock player");
			var type = (EntityStandType) fixture.power.getPowerType();
			helper.assertTrue(type.summon(fixture.player, fixture.power), "Could not summon Star Platinum");
			var stand = fixture.power.getSummonedStandEntity();
			helper.assertTrue(stand != null && stand.isAddedToLevel()
							&& fixture.connection.links.equals(List.of(stand.getId())),
					"The real summon must publish one link to the added Stand");
			type.finalizeStandSummonFromAction(fixture.player, fixture.power, stand, true);
			helper.assertTrue(fixture.connection.links.equals(List.of(stand.getId())),
					"Finalizing an already added Stand must not publish the link again");
			fixture.connection.links.clear();

			fixture.player.setGameMode(GameType.SPECTATOR);
			fixture.power.tick();
			helper.assertTrue(stand.isRemoved() && !fixture.power.isSummoned(), "The spectator tick did not remove the Stand");
			helper.assertTrue(fixture.connection.links.equals(List.of(0)),
					"Expected exactly one real link clear, got " + fixture.connection.links);
		}
		helper.succeed();
	}

	private static final class Fixture implements AutoCloseable {
		final FakePlayer player;
		final StandPower power;
		final RecordingConnection connection;

		Fixture(GameTestHelper helper) {
			player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "StandLinkTest"));
			connection = new RecordingConnection(player);
			player.connection = connection;
			player.moveTo(helper.absoluteVec(new Vec3(1.5, 2, 1.5)));
			power = PowerClass.STAND.attachGet(player);
			helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(ModStands.STAR_PLATINUM.get())).status()
					== StandPowerTransitions.Status.APPLIED, "Could not grant Star Platinum");
		}

		@Override
		public void close() {
			GameTestPlayers.discardAfterFailedSetup(player);
		}
	}

	private static final class RecordingConnection extends ServerGamePacketListenerImpl {
		private final List<Integer> links = new ArrayList<>();

		RecordingConnection(FakePlayer player) {
			super(player.getServer(), player.connection.getConnection(), player,
					CommonListenerCookie.createInitial(player.getGameProfile(), false));
		}

		@Override
		public void send(Packet<?> packet, PacketSendListener listener) {
			if (packet instanceof ClientboundBundlePacket bundle) {
				bundle.subPackets().forEach(sub -> send(sub, null));
			}
			else if (packet instanceof ClientboundCustomPayloadPacket custom
					&& custom.payload() instanceof TrSetStandEntityPacket link
					&& link.userId() == player.getId()) {
				links.add(link.standEntityId());
			}
		}
	}
}
