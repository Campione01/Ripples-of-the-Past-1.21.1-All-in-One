package rotp.core.gametest;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;

import com.mojang.authlib.GameProfile;

import rotp.core.api.entity.EntityStateRestore;
import rotp.core.api.history.ProofItems;
import rotp.core.client.input.controlscheme.BarWheelRules;
import rotp.core.core.EventHandler;
import rotp.core.core.JojoMod;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.network.s2c.TrPowerTypePacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.playerpower.PlayerPowerType;
import rotp.core.powersystem.playerpower.packet.ClChoosePlayerPowerPacket;
import rotp.core.powersystem.standpower.type.NoSummonStandType.StandHud;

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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * A power got while the bar of another one is open leaves that bar as it is, and the user's client and the server agree on it
 * however late they hear of each other. The server's side is the game's own, its packets included; the client's is a
 * PlayerPower whose user stands on a client.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NewPowerBesideOpenBarGameTests {
	private static final StandHud OTHER_BAR = BarWheelRules.hudAfterChoice(StandHud.NONE, PowerClass.PLAYER_POWER, false);
	private static final StandHud STAND_BAR = BarWheelRules.hudAfterChoice(StandHud.NONE, PowerClass.STAND, false);
	private static final String PROXY = "rotp/core/client/ClientProxy";

	private NewPowerBesideOpenBarGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void theOpenBarStaysAndTheServerHearsOfIt(GameTestHelper helper) {
		scene(helper, OTHER_BAR, s -> {
			s.server.setPowerType(vampirism());
			s.hearServer();
			s.shows(hamon(), "Hamon's bar went as its user became a vampire");
			helper.assertTrue(s.client.told.size() == 1, "the server is told " + s.client.told.size() + " times which power stays");
			s.settle();
			s.agree(hamon(), hamon(), vampirism());
		});
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void withAnotherBarOrNoneTheNewPowerIsTheChosenOne(GameTestHelper helper) {
		for (StandHud hud : List.of(StandHud.NONE, STAND_BAR)) {
			scene(helper, hud, s -> {
				s.server.setPowerType(vampirism());
				s.settle();
				s.agree(vampirism(), hamon(), vampirism());
				helper.assertTrue(s.choicesMade == 0, "the client chose by itself with " + hud);
			});
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aPowerThatBecomesAnotherHandsItsBarOn(GameTestHelper helper) {
		scene(helper, OTHER_BAR, s -> {
			s.server.givePower(vampirism());
			s.settle();
			s.server.replacePower(hamon(), pillarMan());
			s.settle();
			s.agree(pillarMan(), pillarMan(), vampirism());
			helper.assertTrue(s.choicesMade == 0, "the client chose a power that is gone, or one it had already");
		});
		helper.succeed();
	}

	/** All of it on the server before it hears a word of the client. */
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void twoNewPowersAtOnceDoNotPartTheTwoSides(GameTestHelper helper) {
		scene(helper, OTHER_BAR, s -> {
			s.server.setPowerType(vampirism());
			s.server.setPowerType(pillarMan());
			s.hearServer();
			s.shows(hamon(), "the second new power took Hamon's bar");
			s.settle();
			s.agree(hamon(), hamon(), vampirism(), pillarMan());
		});
		// one that brings another along: the second list names a power as the chosen one that the client has just heard of
		scene(helper, OTHER_BAR, s -> {
			s.server.setPowerType(vampirism());
			s.server.givePower(pillarMan());
			s.hearServer();
			s.shows(hamon(), "the power brought along took Hamon's bar");
			s.settle();
			s.agree(hamon(), hamon(), vampirism(), pillarMan());
		});
		scene(helper, OTHER_BAR, s -> {
			s.server.setPowerType(vampirism());
			s.hearServer();
			s.server.takePower(hamon());
			s.settle();
			s.agree(vampirism(), vampirism());
		});
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void theServersOwnChoiceOfAHeldPowerCounts(GameTestHelper helper) {
		scene(helper, OTHER_BAR, s -> {
			s.server.setPowerType(vampirism());
			s.settle();
			s.server.choosePower(vampirism());
			s.settle();
			s.agree(vampirism(), hamon(), vampirism());
			helper.assertTrue(s.choicesMade == 1, "the client undid the server's choice of a power it held");
		});
		helper.succeed();
	}

	/** Reading a player's saved data makes their power anew on the server, while their client keeps its own. */
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aRewindLeavesTheTwoSidesInStep(GameTestHelper helper) {
		scene(helper, OTHER_BAR, s -> {
			s.server.setPowerType(vampirism());
			EntityStateRestore.Snapshot before = EntityStateRestore.capture(s.user);
			s.settle();
			s.agree(hamon(), hamon(), vampirism());

			s.rewindTo(before);
			s.settle();
			s.agree(vampirism(), hamon(), vampirism());
			s.server.choosePower(hamon());
			s.settle();
			s.agree(hamon(), hamon(), vampirism());
			helper.assertTrue(s.choicesMade == 1, "the client chose by itself after a rewind");
		});
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aNewBodyStartsWithoutAChoiceOnBothSides(GameTestHelper helper) {
		scene(helper, OTHER_BAR, s -> {
			s.server.setPowerType(vampirism());
			s.settle();
			s.respawn();
			helper.assertTrue(s.sent.held.stream().allMatch(named -> named.choicesHeard() == 0),
					"the server counts the choices of a client's player that is gone");
			s.settle();
			s.agree(hamon(), hamon(), vampirism());
			s.server.choosePower(vampirism());
			s.settle();
			s.agree(vampirism(), hamon(), vampirism());
		});
		helper.succeed();
	}

	/** The dedicated server reads the client's classes without loading them. */
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void thePacketGoesByTheOpenBar(GameTestHelper helper) {
		String handler = "rotp/core/network/s2c/TrPowerTypePacket$Handler";
		helper.assertTrue(calls(handler, "handle", "rotp/core/powersystem/playerpower/PlayerPower", "heldNamedByServer")
				&& calls(handler, "handle", PROXY, "hasPlayerPowerBarOpen")
				&& calls(PROXY, "hasPlayerPowerBarOpen", "rotp/core/client/input/InputHandler", "getStandHud"),
				"What the server says is held does not meet the open bar");
		helper.succeed();
	}


	private static void scene(GameTestHelper helper, StandHud hud, Consumer<Scene> play) {
		Scene scene = new Scene(helper, hud);
		try {
			play.accept(scene);
		}
		finally {
			scene.user.discard();
		}
	}

	/** A user of Hamon on both sides, the bar open or not. */
	private static final class Scene {
		private final GameTestHelper helper;
		private final StandHud hud;
		private FakePlayer user;
		private Recorder sent;
		private PlayerPower server;
		private OwnClient client;
		private int choicesMade;

		private Scene(GameTestHelper helper, StandHud hud) {
			this.helper = helper;
			this.hud = hud;
			join(new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "NewPower")));
			server.setPowerType(hamon());
			settle();
			agree(hamon(), hamon());
			helper.assertTrue(choicesMade == 0, "the first power is a choice of the client");
		}

		/** This player in the level, with a client that has just heard of them. */
		private void join(FakePlayer player) {
			user = player;
			Vec3 pos = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
			user.moveTo(pos.x, pos.y, pos.z, 0.0F, 0.0F);
			sent = new Recorder(user);
			user.connection = sent;
			helper.assertTrue(helper.getLevel().addFreshEntity(user), "Could not add the user");
			server = PowerClass.PLAYER_POWER.attachGet(user);
			client = new OwnClient(new OnClient(helper.getLevel()));
			sent.held.clear();
		}

		/** As King Crimson's Epitaph pulls a player back. */
		private void rewindTo(EntityStateRestore.Snapshot before) {
			EntityStateRestore.restore(user, before, ProofItems.STAY);
			server = PowerClass.PLAYER_POWER.attachGet(user);
			EventHandler.syncAttachedData(user);
		}

		/** The game makes the player anew on both sides, here without a death. */
		private void respawn() {
			FakePlayer old = user;
			FakePlayer fresh = new FakePlayer(helper.getLevel(), old.getGameProfile());
			NeoForge.EVENT_BUS.post(new PlayerEvent.Clone(fresh, old, false));
			old.discard();
			join(fresh);
			EventHandler.syncAttachedData(user);
		}

		private void hearServer() {
			List<TrPowerTypePacket> heard = List.copyOf(sent.held);
			sent.held.clear();
			for (TrPowerTypePacket packet : heard) {
				client.heldNamedByServer(packet.held(), packet.choicesHeard(), hud.toggle() == PowerClass.PLAYER_POWER);
			}
		}

		private void hearClient() {
			List<ClChoosePlayerPowerPacket> heard = List.copyOf(client.told);
			client.told.clear();
			choicesMade += heard.size();
			IPayloadContext context = (IPayloadContext) Proxy.newProxyInstance(IPayloadContext.class.getClassLoader(),
					new Class<?>[] { IPayloadContext.class }, (proxy, method, args) -> {
						if (method.getName().equals("player")) {
							return user;
						}
						throw new UnsupportedOperationException(method.getName());
					});
			heard.forEach(packet -> new ClChoosePlayerPowerPacket.Handler(JojoMod.resLoc("cl_choose_player_power")).handle(packet, context));
		}

		private void settle() {
			int rounds = 0;
			while (!sent.held.isEmpty() || !client.told.isEmpty()) {
				helper.assertTrue(rounds++ < 3, "the two sides do not stop telling each other what is chosen");
				hearServer();
				hearClient();
			}
		}

		private void shows(PlayerPowerType<?> type, String otherwise) {
			helper.assertTrue(BarWheelRules.shown(hud, false, null, client).equals(new BarWheelRules.Choice(PowerClass.PLAYER_POWER, type.getId())),
					otherwise + ": " + BarWheelRules.shown(hud, false, null, client));
		}

		private void agree(PlayerPowerType<?> main, PlayerPowerType<?>... types) {
			for (PlayerPower side : List.of(server, client)) {
				helper.assertTrue(side.getPowerType() == main && side.heldTypes().equals(List.of(types)), (side == server ? "the server" : "the client")
						+ " has " + side.getPowerType() + " chosen of " + side.heldTypes() + " instead of " + main + " of " + List.of(types));
			}
		}
	}

	private static final class OwnClient extends PlayerPower {
		private final List<ClChoosePlayerPowerPacket> told = new ArrayList<>();

		private OwnClient(LivingEntity user) {
			super(user);
		}

		@Override
		protected void tellServer(ClChoosePlayerPowerPacket choice) {
			told.add(choice);
		}
	}

	/** Its level says no more than that it is a client's. */
	private static final class OnClient extends FakePlayer {
		private final Level clientLevel;

		private OnClient(ServerLevel level) {
			super(level, new GameProfile(UUID.randomUUID(), "NewPowerClient"));
			try {
				Class<?> unsafe = Class.forName("sun.misc.Unsafe");
				Field instance = unsafe.getDeclaredField("theUnsafe");
				instance.setAccessible(true);
				clientLevel = (Level) unsafe.getMethod("allocateInstance", Class.class).invoke(instance.get(null), ServerLevel.class);
				Field clientSide = Level.class.getDeclaredField("isClientSide");
				clientSide.setAccessible(true);
				clientSide.setBoolean(clientLevel, true);
			}
			catch (ReflectiveOperationException e) {
				throw new IllegalStateException("Fixture: no level of a client", e);
			}
		}

		@Override
		public Level level() {
			return clientLevel != null ? clientLevel : super.level();
		}
	}

	private static final class Recorder extends ServerGamePacketListenerImpl {
		private final List<TrPowerTypePacket> held = new ArrayList<>();

		private Recorder(FakePlayer player) {
			super(player.getServer(), player.connection.getConnection(), player,
					CommonListenerCookie.createInitial(player.getGameProfile(), false));
		}

		@Override
		public void send(Packet<?> packet) {
			if (packet instanceof ClientboundBundlePacket bundle) {
				bundle.subPackets().forEach(this::send);
			}
			else if (packet instanceof ClientboundCustomPayloadPacket custom && custom.payload() instanceof TrPowerTypePacket named
					&& named.entityId() == player.getId()) {
				held.add(named);
			}
		}

		@Override
		public void send(Packet<?> packet, PacketSendListener listener) {
			send(packet);
		}
	}

	private static boolean calls(String type, String method, String owner, String called) {
		try (InputStream in = NewPowerBesideOpenBarGameTests.class.getResourceAsStream("/" + type + ".class")) {
			if (in == null) {
				throw new IllegalStateException("Missing class file " + type);
			}
			ClassNode node = new ClassNode();
			new ClassReader(in).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
			return node.methods.stream().filter(candidate -> candidate.name.equals(method))
					.flatMap(candidate -> Arrays.stream(candidate.instructions.toArray()))
					.anyMatch(insn -> insn instanceof MethodInsnNode call && call.owner.equals(owner) && call.name.equals(called));
		}
		catch (IOException e) {
			throw new IllegalStateException("Could not read " + type, e);
		}
	}

	private static PlayerPowerType<?> hamon() {
		return ModPlayerPowers.HAMON.get();
	}

	private static PlayerPowerType<?> vampirism() {
		return ModPlayerPowers.VAMPIRISM.get();
	}

	private static PlayerPowerType<?> pillarMan() {
		return ModPlayerPowers.PILLAR_MAN.get();
	}
}
