package rotp.core.gametest;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;

import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.phantom.PacketBytes;
import rotp.core.api.phantom.PhantomMoment;
import rotp.core.api.phantom.PhantomMoments;
import rotp.core.core.JojoMod;
import rotp.core.network.s2c.PhantomMomentPayload;
import rotp.core.network.s2c.PhantomWithdrawPayload;

/**
 * The server half of rotp.core.api.phantom (R773, lane KC-FATE item PHANTOM): a moment's packets survive their bytes, and
 * PhantomMoments#show sends a moment to its viewer alone, whole, or refuses. A moment shown under an id and a source is
 * taken back from that viewer by either (lane HISTORY).
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PhantomMomentGameTests {
	private static final String BATCH = "jojo_ripples_phantom_moments";

	private PhantomMomentGameTests() {}

	private static Pig pig(GameTestHelper helper) {
		Pig pig = EntityType.PIG.create(helper.getLevel());
		helper.assertTrue(pig != null, "Setup: no pig");
		Vec3 at = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
		pig.moveTo(at.x, at.y, at.z, 30.0F, 0.0F);
		pig.setCustomName(Component.literal("phantom-pig"));
		return pig;
	}

	private static List<Packet<?>> clip(Pig pig) {
		List<SynchedEntityData.DataValue<?>> values = pig.getEntityData().getNonDefaultValues();
		return List.of(
				new ClientboundAddEntityPacket(pig.getId(), pig.getUUID(), pig.getX(), pig.getY(), pig.getZ(), pig.getXRot(),
						pig.getYRot(), pig.getType(), 0, Vec3.ZERO, pig.getYHeadRot()),
				new ClientboundTeleportEntityPacket(pig),
				new ClientboundSetEntityDataPacket(pig.getId(), values != null ? values : List.of()));
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void aMomentsPacketsSurviveTheirBytes(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Pig pig = pig(helper);
		List<Packet<?>> packets = clip(pig);
		byte[] bytes = PacketBytes.encodeAll(packets, level.registryAccess());
		List<Packet<? super ClientGamePacketListener>> back = PacketBytes.decode(bytes, level.registryAccess());
		helper.assertTrue(back.size() == 3, "3 packets came back as " + back.size());
		helper.assertTrue(back.get(0) instanceof ClientboundAddEntityPacket add && add.getId() == pig.getId()
				&& add.getUUID().equals(pig.getUUID()) && add.getType() == EntityType.PIG
				&& Math.abs(add.getX() - pig.getX()) < 1.0E-9D && Math.abs(add.getZ() - pig.getZ()) < 1.0E-9D,
				"the add packet came back as " + back.get(0));
		helper.assertTrue(back.get(1) instanceof ClientboundTeleportEntityPacket move && move.getId() == pig.getId()
				&& Math.abs(move.getX() - pig.getX()) < 1.0E-9D && Math.abs(move.getY() - pig.getY()) < 1.0E-9D,
				"the move came back as " + back.get(1));
		helper.assertTrue(back.get(2) instanceof ClientboundSetEntityDataPacket data && data.id() == pig.getId()
				&& data.packedItems().size() == ((ClientboundSetEntityDataPacket) packets.get(2)).packedItems().size()
				&& !data.packedItems().isEmpty(), "the synced data came back as " + back.get(2));
		// A bundle is taken apart into its parts.
		@SuppressWarnings("unchecked")
		List<Packet<? super ClientGamePacketListener>> parts = (List<Packet<? super ClientGamePacketListener>>) (List<?>) packets;
		helper.assertTrue(PacketBytes.decode(PacketBytes.encode(new ClientboundBundlePacket(parts), level.registryAccess()),
				level.registryAccess()).size() == 3, "a bundle was not written as its parts");
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void showSendsTheMomentToItsViewerAloneAndWhole(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Recorded viewer = Recorded.make(helper, "phantom-viewer");
		Recorded other = Recorded.make(helper, "phantom-other");
		Pig pig = pig(helper);
		GameProfile profile = new GameProfile(UUID.randomUUID(), "phantom-subject");
		profile.getProperties().put("textures", new Property("textures", "c2tpbg==", "c2lnbg=="));
		List<byte[]> ticks = new ArrayList<>();
		for (Packet<?> packet : clip(pig)) {
			ticks.add(PacketBytes.encode(packet, level.registryAccess()));
		}
		PhantomMoment moment = new PhantomMoment(profile.getId(), level.dimension(), pig.position(), profile, ticks, 1);
		helper.assertTrue(PhantomMoments.show(viewer.player, moment, PhantomMoments.GOLD, 80), "show refused a moment of the"
				+ " viewer's level in the gold look");
		List<PhantomMomentPayload> sent = viewer.connection.payloads();
		helper.assertTrue(sent.size() == 1 && other.connection.payloads().isEmpty(), "the viewer was sent " + sent.size()
				+ " moments and another player " + other.connection.payloads().size());
		// What the client reads: the payload through its codec.
		RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
		PhantomMomentPayload read;
		try {
			PhantomMomentPayload.STREAM_CODEC.encode(buffer, sent.get(0));
			read = PhantomMomentPayload.STREAM_CODEC.decode(buffer);
		}
		finally {
			buffer.release();
		}
		PhantomMoment came = read.moment();
		boolean sameTicks = came.ticks().size() == ticks.size();
		for (int index = 0; sameTicks && index < ticks.size(); index++) {
			sameTicks = Arrays.equals(came.tick(index), ticks.get(index));
		}
		helper.assertTrue(sameTicks && came.momentTick() == 1 && came.subject().equals(profile.getId())
				&& came.dimension().equals(level.dimension()) && came.place().distanceTo(pig.position()) < 1.0E-9D,
				"the moment's bytes, its tick or its place changed on the way");
		helper.assertTrue(came.profile() != null && came.profile().getId().equals(profile.getId())
				&& came.profile().getName().equals("phantom-subject") && came.profile().getProperties().containsKey("textures")
				&& came.profile().getProperties().get("textures").iterator().next().value().equals("c2tpbg=="),
				"the moment's game profile changed on the way: " + came.profile());
		helper.assertTrue(read.look().equals(PhantomMoments.GOLD) && read.leadTicks() == 80, "the look or the lead changed: "
				+ read.look() + ", " + read.leadTicks());
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void showRefusesALookThatIsNotRegistered(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Recorded viewer = Recorded.make(helper, "phantom-refused");
		Pig pig = pig(helper);
		List<byte[]> ticks = List.of(PacketBytes.encode(clip(pig).get(0), level.registryAccess()));
		PhantomMoment moment = new PhantomMoment(pig.getUUID(), level.dimension(), pig.position(), null, ticks, 0);
		boolean unknown = PhantomMoments.show(viewer.player, moment, JojoMod.resLoc("no_such_look_of_a_test"), 60);
		boolean noLead = PhantomMoments.show(viewer.player, moment, PhantomMoments.GOLD, 0);
		boolean elsewhere = PhantomMoments.show(viewer.player,
				new PhantomMoment(pig.getUUID(), level.dimension() == Level.NETHER ? Level.OVERWORLD : Level.NETHER, pig.position(),
						null, ticks, 0), PhantomMoments.GOLD, 60);
		helper.assertTrue(!unknown && !noLead && !elsewhere && viewer.connection.payloads().isEmpty(), "show answered "
				+ unknown + " for a look that is not registered, " + noLead + " for no lead and " + elsewhere + " for another"
				+ " level, and sent " + viewer.connection.payloads().size() + " moments");
		boolean known = PhantomMoments.show(viewer.player, moment, PhantomMoments.GOLD, 60);
		helper.assertTrue(known && viewer.connection.payloads().size() == 1, "show refused a whole moment in the gold look");
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void aMomentIsTakenBackByItsIdOrItsSourceFromItsViewerAlone(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Recorded viewer = Recorded.make(helper, "phantom-taken-back");
		Recorded other = Recorded.make(helper, "phantom-not-told");
		Pig pig = pig(helper);
		List<byte[]> ticks = List.of(PacketBytes.encode(clip(pig).get(0), level.registryAccess()));
		PhantomMoment moment = new PhantomMoment(pig.getUUID(), level.dimension(), pig.position(), null, ticks, 0);
		UUID id = UUID.randomUUID();
		UUID source = UUID.randomUUID();
		helper.assertTrue(PhantomMoments.show(viewer.player, moment, PhantomMoments.GOLD, 60, id, source)
				&& PhantomMoments.show(viewer.player, moment, PhantomMoments.GOLD, 60), "show refused a whole moment");
		helper.assertTrue(PhantomMoments.withdraw(viewer.player, id) && PhantomMoments.withdrawAll(viewer.player, source),
				"a withdrawal refused a viewer who is there");
		List<PhantomMomentPayload> shown = viewer.connection.payloads();
		List<PhantomWithdrawPayload> taken = viewer.connection.withdrawals();
		helper.assertTrue(shown.size() == 2 && taken.size() == 2 && other.connection.payloads().isEmpty()
				&& other.connection.withdrawals().isEmpty(), "the viewer was sent " + shown.size() + " moments and " + taken.size()
				+ " withdrawals, another player " + other.connection.withdrawals().size());
		// What the client reads: the three payloads through their codecs.
		RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
		PhantomMomentPayload named;
		PhantomWithdrawPayload one;
		PhantomWithdrawPayload all;
		try {
			PhantomMomentPayload.STREAM_CODEC.encode(buffer, shown.get(0));
			PhantomWithdrawPayload.STREAM_CODEC.encode(buffer, taken.get(0));
			PhantomWithdrawPayload.STREAM_CODEC.encode(buffer, taken.get(1));
			named = PhantomMomentPayload.STREAM_CODEC.decode(buffer);
			one = PhantomWithdrawPayload.STREAM_CODEC.decode(buffer);
			all = PhantomWithdrawPayload.STREAM_CODEC.decode(buffer);
			helper.assertTrue(buffer.readableBytes() == 0, "a payload left " + buffer.readableBytes() + " bytes unread");
		}
		finally {
			buffer.release();
		}
		helper.assertTrue(named.id().equals(id) && named.source().equals(source) && named.leadTicks() == 60,
				"the moment's id or source changed on the way: " + named.id() + ", " + named.source());
		helper.assertTrue(one.id().equals(id) && !one.bySource() && all.id().equals(source) && all.bySource(),
				"the withdrawals changed on the way: " + one + ", " + all);
		helper.assertTrue(shown.get(1).source().equals(PhantomMoments.NO_SOURCE) && !shown.get(1).id().equals(id),
				"a moment shown with no id got " + shown.get(1).id() + " under " + shown.get(1).source());
		// A viewer who is gone is sent nothing.
		viewer.player.setRemoved(Entity.RemovalReason.DISCARDED);
		helper.assertTrue(!PhantomMoments.withdraw(viewer.player, id) && !PhantomMoments.withdrawAll(viewer.player, source)
				&& viewer.connection.withdrawals().size() == 2, "a withdrawal was sent to a viewer who is gone");
		helper.succeed();
	}

	/** A fake player whose connection keeps what the server sends it. Never added to the level. */
	private record Recorded(FakePlayer player, RecordingConnection connection) {
		static Recorded make(GameTestHelper helper, String name) {
			FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), name));
			Vec3 at = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
			player.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
			RecordingConnection connection = new RecordingConnection(player);
			player.connection = connection;
			return new Recorded(player, connection);
		}
	}

	private static final class RecordingConnection extends ServerGamePacketListenerImpl {
		private final List<Packet<?>> packets = new ArrayList<>();

		RecordingConnection(FakePlayer player) {
			super(player.getServer(), player.connection.getConnection(), player,
					CommonListenerCookie.createInitial(player.getGameProfile(), false));
		}

		List<PhantomMomentPayload> payloads() {
			List<PhantomMomentPayload> found = new ArrayList<>();
			for (Packet<?> packet : packets) {
				if (packet instanceof ClientboundCustomPayloadPacket custom && custom.payload() instanceof PhantomMomentPayload moment) {
					found.add(moment);
				}
			}
			return found;
		}

		List<PhantomWithdrawPayload> withdrawals() {
			List<PhantomWithdrawPayload> found = new ArrayList<>();
			for (Packet<?> packet : packets) {
				if (packet instanceof ClientboundCustomPayloadPacket custom && custom.payload() instanceof PhantomWithdrawPayload taken) {
					found.add(taken);
				}
			}
			return found;
		}

		@Override
		public void send(Packet<?> packet) {
			packets.add(packet);
		}

		@Override
		public void send(Packet<?> packet, PacketSendListener listener) {
			send(packet);
		}
	}
}
