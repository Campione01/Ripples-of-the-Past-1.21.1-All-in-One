package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.init.power.ModStands;
import rotp.core.network.s2c.TrPowerStandInstancePacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.NoSummonStandType;
import rotp.core.powersystem.standpower.type.NoSummonStandType.StandHud;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.util.constants.EntityEvents;
import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * 1.16 closed the Stand HUD with the unsummon task (StandEntityUnsummon.onTaskSet -> ActionsOverlayGui.onStandUnsummon), and
 * a forced unsummon left it open. The port's user's client keeps the bar on KEEP_STAND_HUD, so the summon key's recall must
 * not send it: the player's clip showed the whole bar back on screen as soon as every recall's fade ended.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandRecallHudGameTests {
	private StandRecallHudGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 200)
	public static void theSummonKeysRecallClosesTheStandHud(GameTestHelper helper) {
		Scene scene = new Scene(helper, "RecallHud");
		StandEntity stand = scene.power.getSummonedStandEntity();
		scene.standType.onUserSummonCommand(scene.user, scene.power);
		helper.assertTrue(stand.getCurStandAction() != null, "setup: the summon key started no unsummon");
		scene.connection.packets.clear();
		helper.succeedWhen(() -> {
			helper.assertTrue(stand.isRemoved(), "the recall's unsummon has not ended yet");
			try {
				helper.assertTrue(scene.power.getSummonedStandEntity() == null, "the recall left its Stand summoned");
				helper.assertTrue(scene.keepHudEvents() == 0,
						"the summon key's recall told its user's client to keep the Stand HUD after the Stand is gone");
			}
			finally {
				scene.user.discard();
			}
		});
	}

	@GameTest(template = "empty", timeoutTicks = 200)
	public static void aRetractionsUnsummonClosesTheStandHudToo(GameTestHelper helper) {
		Scene scene = new Scene(helper, "RetractHud");
		StandEntity stand = scene.power.getSummonedStandEntity();
		stand.retractAndUnsummon();
		helper.assertTrue(stand.getCurStandAction() != null, "setup: the retraction started no unsummon");
		scene.connection.packets.clear();
		helper.succeedWhen(() -> {
			helper.assertTrue(stand.isRemoved(), "the retraction's unsummon has not ended yet");
			try {
				helper.assertTrue(scene.keepHudEvents() == 0,
						"the unsummon task told its user's client to keep the Stand HUD after the Stand is gone");
			}
			finally {
				scene.user.discard();
			}
		});
	}

	@GameTest(template = "empty", timeoutTicks = 100)
	public static void aForcedUnsummonStillKeepsTheStandHud(GameTestHelper helper) {
		Scene scene = new Scene(helper, "ForcedHud");
		try {
			scene.connection.packets.clear();
			scene.standType.forceUnsummon(scene.user, scene.power);
			helper.assertTrue(scene.power.getSummonedStandEntity() == null, "the forced unsummon left its Stand summoned");
			helper.assertTrue(scene.keepHudEvents() == 1,
					"1.16 left the HUD open through a forced unsummon: it sent " + scene.keepHudEvents() + " keep events");
		}
		finally {
			scene.user.discard();
		}
		helper.succeed();
	}

	// a batch of its own: a held Mr. President counts for the uniqueness rules of other tests
	@GameTest(template = "empty", timeoutTicks = 100, batch = "rotp_lost_stand_hud")
	public static void theFirstSummonKeyPressOpensTheBarOfABodilessStandGotAfterALostOne(GameTestHelper helper) {
		Scene scene = new Scene(helper, "LostStandHud");
		try {
			ClientHud client = new ClientHud(scene);
			helper.assertTrue(client.barUp(), "setup: the summoned Star Platinum shows no bar");

			// the pack's report: a Stand that is out is removed by a command, Oh! Lonesome Me is given, the key does nothing
			client.loseStand(true);
			client.give(helper, ModStands.MR_PRESIDENT.get());
			helper.assertTrue(!client.barUp(), "the bar of the lost Star Platinum is up for Mr. President before any press");
			client.pressSummonKey();
			helper.assertTrue(client.barUp(), "the first summon key press did not open Mr. President's bar");
			client.pressSummonKey();
			helper.assertTrue(!client.barUp(), "the summon key does not close Mr. President's bar any more");

			// lost with its own bar open, and replaced at once as /stand give ... true does
			client.pressSummonKey();
			client.loseStand(false);
			client.give(helper, ModStands.MR_PRESIDENT.get());
			client.pressSummonKey();
			helper.assertTrue(client.barUp(), "the first press closed the bar that the replaced Stand had left open");

			// a Stand disc puts another Stand in its place without a moment between them
			client.swapFor(helper, scene.standType);
			helper.assertTrue(client.barUp(), "the open bar did not go over to Star Platinum, as 1.16's did");
			client.pressSummonKey();
			helper.assertTrue(scene.power.isSummoned() && client.barUp(), "setup: Star Platinum is not out with its bar");
			client.swapFor(helper, ModStands.MR_PRESIDENT.get());
			client.pressSummonKey();
			helper.assertTrue(client.barUp(), "the first press after a swapped Stand disc did not open Mr. President's bar");

			// a Stand that comes out is as before: away without a bar, out with one, and a forced unsummon leaves it up
			client.loseStand(true);
			client.give(helper, scene.standType);
			helper.assertTrue(!client.barUp(), "a new Star Platinum that is away shows the lost Stand's bar");
			client.pressSummonKey();
			helper.assertTrue(scene.power.isSummoned() && client.barUp(), "the summon key did not bring Star Platinum out with its bar");
			scene.standType.forceUnsummon(scene.user, scene.power);
			client.receive();
			helper.assertTrue(!scene.power.isSummoned() && client.barUp(),
					"a forced unsummon that leaves the user his Stand closed its bar, which 1.16 kept");
		}
		finally {
			scene.power.applyDestructiveTransition(true);
			scene.user.discard();
		}
		helper.succeed();
	}

	/** What the user's client makes of the packets it is sent, by the rules its InputHandler asks. */
	private static final class ClientHud {
		private final Scene scene;
		private StandHud hud = StandHud.NONE;
		private boolean standOut = true;
		private StandType held;

		ClientHud(Scene scene) {
			this.scene = scene;
			held = scene.standType;
			scene.connection.packets.clear();
		}

		boolean barUp() {
			return scene.power.hasPower() && NoSummonStandType.standBarUp(hud, scene.power.isSummoned());
		}

		void receive() {
			for (Packet<?> packet : scene.connection.packets) {
				if (packet instanceof ClientboundEntityEventPacket event && event.getEventId() == EntityEvents.KEEP_STAND_HUD) {
					hud = NoSummonStandType.standHudAfterForcedUnsummon(hud, standOut);
				}
				else if (packet instanceof ClientboundCustomPayloadPacket custom
						&& custom.payload() instanceof TrPowerStandInstancePacket stand) {
					StandType next = stand.standInstance().map(StandInstance::getStandType).orElse(null);
					hud = NoSummonStandType.standHudAfterStandChange(held, next, hud);
					held = next;
				}
			}
			scene.connection.packets.clear();
			standOut = scene.power.isSummoned();
		}

		void swapFor(GameTestHelper helper, StandType type) {
			helper.assertTrue(StandPowerTransitions.replace(scene.power, held.getId(), new StandInstance(type)).status()
					== StandPowerTransitions.Status.APPLIED, "setup: could not swap for " + type.getId());
			receive();
			helper.assertTrue(held == type, "setup: the swap reached the client as " + held);
		}

		void loseStand(boolean fullReset) {
			scene.power.applyDestructiveTransition(fullReset);
			receive();
		}

		void give(GameTestHelper helper, StandType type) {
			helper.assertTrue(StandPowerTransitions.insert(scene.power, new StandInstance(type)).status()
					== StandPowerTransitions.Status.APPLIED, "setup: could not give " + type.getId());
			receive();
		}

		void pressSummonKey() {
			hud = NoSummonStandType.standHudAfterSummonKey(scene.power, hud);
			scene.power.getPowerType().onUserSummonCommand(scene.user, scene.power);
			receive();
		}
	}

	private static final class Scene {
		final FakePlayer user;
		final RecordingConnection connection;
		final StandPower power;
		final EntityStandType standType;

		Scene(GameTestHelper helper, String name) {
			user = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), name));
			connection = new RecordingConnection(user);
			Vec3 position = Vec3.atCenterOf(helper.absolutePos(new BlockPos(2, 2, 2)));
			user.moveTo(position.x, position.y, position.z);
			helper.assertTrue(helper.getLevel().addFreshEntity(user), "setup: could not add the user");
			StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("star_platinum"));
			helper.assertTrue(type instanceof EntityStandType, "setup: Star Platinum is not registered");
			standType = (EntityStandType) type;
			power = PowerClass.STAND.attachGet(user);
			helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).status()
					== StandPowerTransitions.Status.APPLIED, "setup: could not grant Star Platinum");
			helper.assertTrue(standType.summon(user, power), "setup: the summon was refused");
			StandEntity stand = power.getSummonedStandEntity();
			helper.assertTrue(stand != null && stand.isAddedToLevel(), "setup: the Stand is not in the level");
		}

		int keepHudEvents() {
			int count = 0;
			for (Packet<?> packet : connection.packets) {
				if (packet instanceof ClientboundEntityEventPacket event && event.getEventId() == EntityEvents.KEEP_STAND_HUD) {
					count++;
				}
			}
			return count;
		}
	}

	private static final class RecordingConnection extends ServerGamePacketListenerImpl {
		final List<Packet<?>> packets = new ArrayList<>();

		RecordingConnection(ServerPlayer player) {
			super(player.getServer(), player.connection.getConnection(), player,
					CommonListenerCookie.createInitial(player.getGameProfile(), false));
		}

		@Override
		public void send(Packet<?> packet) {
			record(packet);
		}

		@Override
		public void send(Packet<?> packet, PacketSendListener listener) {
			record(packet);
		}

		private void record(Packet<?> packet) {
			if (packet instanceof ClientboundBundlePacket bundle) {
				bundle.subPackets().forEach(this::record);
			}
			else {
				packets.add(packet);
			}
		}
	}
}
