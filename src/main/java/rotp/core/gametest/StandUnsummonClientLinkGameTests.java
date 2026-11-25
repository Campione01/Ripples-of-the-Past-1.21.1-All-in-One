package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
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
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * The client knows its Stand is out from the server alone (TrSetStandEntityPacket: the Stand's id, 0 for none), and the
 * mouse-button rulings (StandAwayMouseButtons) read that state: a route that takes the Stand away without telling the
 * client would leave its buttons driving a Stand that is gone, and its bar showing them. Pass 4f's A3-R2 suspected one
 * (Epitaph's pull back); the logs showed every route clearing, and these tests keep it so. Every server route that takes
 * a summoned Stand away sends its user exactly one clear, with no fallback on the client: the summon key's recall, a
 * skill's or a rule's forced unsummon (Epitaph's pull back, the Disabler), the Stand removed some other way (killed,
 * discarded), its user gone to another dimension, its user unable to use the power (spectator), and the Stand taken by
 * /jojo_ripples stand remove.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandUnsummonClientLinkGameTests {
	private StandUnsummonClientLinkGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 200)
	public static void theSummonKeysRecallTellsTheClient(GameTestHelper helper) {
		Fixture fixture = new Fixture(helper, "RecallLink");
		try {
			StandEntity stand = fixture.summon();
			fixture.type.onUserSummonCommand(fixture.player, fixture.power);
			helper.assertTrue(stand.getCurStandAction() != null, "Setup: the summon key started no unsummon");
			helper.succeedWhen(() -> {
				helper.assertTrue(stand.isRemoved(), "The recall's unsummon has not ended yet");
				try {
					fixture.assertOneClear("the summon key's recall");
				}
				finally {
					fixture.close();
				}
			});
		}
		catch (RuntimeException | Error failure) {
			fixture.close();
			throw failure;
		}
	}

	@GameTest(template = "empty")
	public static void aForcedUnsummonTellsTheClient(GameTestHelper helper) {
		try (Fixture fixture = new Fixture(helper, "ForcedLink")) {
			StandEntity stand = fixture.summon();
			// the path of a skill or a rule that takes the Stand away (Epitaph's pull back, the Disabler)
			fixture.type.forceUnsummon(fixture.player, fixture.power);
			helper.assertTrue(stand.isRemoved() && !fixture.power.isSummoned(), "The forced unsummon left the Stand out");
			fixture.power.tick();
			fixture.assertOneClear("a forced unsummon");
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void aStandRemovedOtherwiseTellsTheClient(GameTestHelper helper) {
		try (Fixture fixture = new Fixture(helper, "RemovedLink")) {
			StandEntity stand = fixture.summon();
			stand.remove(Entity.RemovalReason.KILLED);
			helper.assertTrue(fixture.connection.links.isEmpty(), "Setup: the removal itself already told the client");
			fixture.power.tick();
			helper.assertTrue(!fixture.power.isSummoned(), "The user's tick kept a removed Stand summoned");
			fixture.power.tick();
			fixture.assertOneClear("a Stand removed otherwise");
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void aDimensionChangeTellsTheClient(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ServerLevel otherLevel = level.getServer().getLevel(level.dimension() == Level.NETHER ? Level.OVERWORLD : Level.NETHER);
		helper.assertTrue(otherLevel != null && otherLevel != level, "Setup: the test needs a second dimension");
		try (Fixture fixture = new Fixture(helper, "DimensionLink")) {
			StandEntity stand = fixture.summon();
			// the server side of ServerPlayer.changeDimension (its client packets need a real connection)
			level.removePlayerImmediately(fixture.player, Entity.RemovalReason.CHANGED_DIMENSION);
			fixture.player.revive();
			fixture.player.setServerLevel(otherLevel);
			otherLevel.addDuringTeleport(fixture.player);
			helper.assertTrue(fixture.player.level() == otherLevel && stand.level() == level && !stand.isRemoved(),
					"Setup: the user did not leave the Stand behind in the other dimension");
			fixture.power.tick();
			helper.assertTrue(stand.isRemoved() && !fixture.power.isSummoned(), "The Stand left behind stayed summoned");
			fixture.power.tick();
			fixture.assertOneClear("a dimension change");
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void losingTheUseOfThePowerTellsTheClient(GameTestHelper helper) {
		try (Fixture fixture = new Fixture(helper, "SpectatorLink")) {
			StandEntity stand = fixture.summon();
			fixture.player.setGameMode(GameType.SPECTATOR);
			helper.assertTrue(!fixture.power.canUsePower(), "Setup: a spectator can still use the power");
			fixture.power.tick();
			helper.assertTrue(stand.isRemoved() && !fixture.power.isSummoned(), "The spectator's tick left the Stand out");
			fixture.power.tick();
			fixture.assertOneClear("the power no longer usable");
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void theStandRemoveCommandTellsTheClient(GameTestHelper helper) {
		try (Fixture fixture = new Fixture(helper, "CommandLink")) {
			StandEntity stand = fixture.summon();
			helper.getLevel().getServer().getCommands().performPrefixedCommand(
					helper.getLevel().getServer().createCommandSourceStack().withSuppressedOutput().withPermission(4),
					JojoMod.MOD_ID + " stand remove " + fixture.player.getStringUUID());
			helper.assertTrue(!fixture.power.hasPower(), "/stand remove left the Stand power");
			helper.assertTrue(stand.isRemoved(), "/stand remove left the Stand out");
			fixture.power.tick();
			fixture.assertOneClear("/stand remove");
		}
		helper.succeed();
	}

	private static final class Fixture implements AutoCloseable {
		final GameTestHelper helper;
		final FakePlayer player;
		final StandPower power;
		final EntityStandType type;
		final RecordingConnection connection;

		Fixture(GameTestHelper helper, String name) {
			this.helper = helper;
			player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), name));
			connection = new RecordingConnection(player);
			player.connection = connection;
			Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
			player.moveTo(at.x, at.y, at.z);
			helper.assertTrue(helper.getLevel().addFreshEntity(player), "Setup: could not add the player");
			power = PowerClass.STAND.attachGet(player);
			helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(ModStands.STAR_PLATINUM.get())).status()
					== StandPowerTransitions.Status.APPLIED, "Setup: could not give Star Platinum");
			type = (EntityStandType) power.getPowerType();
		}

		StandEntity summon() {
			helper.assertTrue(type.summon(player, power), "Setup: could not summon Star Platinum");
			StandEntity stand = power.getSummonedStandEntity();
			helper.assertTrue(stand != null && stand.isAddedToLevel() && connection.links.equals(List.of(stand.getId())),
					"Setup: the summon did not tell the client of the added Stand: " + connection.links);
			connection.links.clear();
			return stand;
		}

		void assertOneClear(String route) {
			helper.assertTrue(connection.links.equals(List.of(0)),
					"After " + route + " the user's client was not told once that its Stand is gone: " + connection.links);
		}

		@Override
		public void close() {
			GameTestPlayers.discardAfterFailedSetup(player);
		}
	}

	private static final class RecordingConnection extends ServerGamePacketListenerImpl {
		final List<Integer> links = new ArrayList<>();

		RecordingConnection(FakePlayer player) {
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
			else if (packet instanceof ClientboundCustomPayloadPacket custom
					&& custom.payload() instanceof TrSetStandEntityPacket link && link.userId() == player.getId()) {
				links.add(link.standEntityId());
			}
		}
	}
}
