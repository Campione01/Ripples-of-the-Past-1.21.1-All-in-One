package rotp.core.subsystems.fate.clip;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import javax.annotation.Nullable;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

import rotp.core.api.fate.FateClip;

import net.minecraft.core.RegistryAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.ProtocolInfo;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundAnimatePacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundHurtAnimationPacket;
import net.minecraft.network.protocol.game.ClientboundRotateHeadPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.protocol.game.GameProtocols;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.connection.ConnectionType;

/**
 * Writes a clip for a client. The rewind made the entities and players of the clip anew with new ids, and a phantom
 * is nobody's entity anyway: every packet is built again about the phantom's id, a place as a teleport to it. The
 * bytes are the game protocol's own (each packet with its length before it), the form the phantom pipeline applies.
 */
public final class ClipEncoder {
	private static RegistryAccess boundTo;
	private static StreamCodec<ByteBuf, Packet<? super ClientGamePacketListener>> codec;

	private ClipEncoder() {}

	private static StreamCodec<ByteBuf, Packet<? super ClientGamePacketListener>> codec(RegistryAccess registries) {
		if (codec == null || boundTo != registries) {
			ProtocolInfo<ClientGamePacketListener> protocol = GameProtocols.CLIENTBOUND_TEMPLATE
					.bind(RegistryFriendlyByteBuf.decorator(registries, ConnectionType.NEOFORGE));
			codec = protocol.codec();
			boundTo = registries;
		}
		return codec;
	}

	public static FateClip.Encoded encode(FateClip clip, int phantomId, RegistryAccess registries) {
		FateClip.Pose first = clip.atNode();
		for (FateClip.Frame frame : clip.frames()) {
			if (frame.pose() != null) {
				first = frame.pose();
				break;
			}
		}
		List<Packet<?>> spawn = new ArrayList<>(2);
		spawn.add(new ClientboundAddEntityPacket(phantomId, UUID.randomUUID(), first.x(), first.y(), first.z(), first.xRot(),
				first.yRot(), clip.entityType(), 0, Vec3.ZERO, first.headYRot()));
		if (!clip.data().isEmpty()) {
			spawn.add(new ClientboundSetEntityDataPacket(phantomId, clip.data()));
		}
		Map<Integer, List<Packet<?>>> byTick = new TreeMap<>();
		for (FateClip.Frame frame : clip.frames()) {
			List<Packet<?>> packets = byTick.computeIfAbsent(frame.tick(), tick -> new ArrayList<>(2));
			if (frame.pose() != null) {
				packets.add(teleport(phantomId, frame.pose()));
				packets.add(head(phantomId, frame.pose()));
			}
			if (frame.packet() != null) {
				Packet<?> rekeyed = rekey(frame.packet(), phantomId);
				if (rekeyed != null) {
					packets.add(rekeyed);
				}
			}
		}
		List<FateClip.EncodedFrame> frames = new ArrayList<>(byTick.size());
		byTick.forEach((tick, packets) -> {
			if (!packets.isEmpty()) {
				frames.add(new FateClip.EncodedFrame(tick, bytes(packets, registries)));
			}
		});
		return new FateClip.Encoded(phantomId, bytes(spawn, registries), frames);
	}

	private static Packet<?> teleport(int id, FateClip.Pose pose) {
		FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer(32));
		try {
			buffer.writeVarInt(id);
			buffer.writeDouble(pose.x());
			buffer.writeDouble(pose.y());
			buffer.writeDouble(pose.z());
			buffer.writeByte(packDegrees(pose.yRot()));
			buffer.writeByte(packDegrees(pose.xRot()));
			buffer.writeBoolean(pose.onGround());
			return ClientboundTeleportEntityPacket.STREAM_CODEC.decode(buffer);
		}
		finally {
			buffer.release();
		}
	}

	private static Packet<?> head(int id, FateClip.Pose pose) {
		FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer(8));
		try {
			buffer.writeVarInt(id);
			buffer.writeByte(packDegrees(pose.headYRot()));
			return ClientboundRotateHeadPacket.STREAM_CODEC.decode(buffer);
		}
		finally {
			buffer.release();
		}
	}

	// an angle as the protocol's byte
	private static byte packDegrees(float degrees) {
		return (byte) Mth.floor(degrees * 256.0F / 360.0F);
	}

	// the same packet about another entity; null for a kind the ring does not keep
	@Nullable
	private static Packet<?> rekey(Packet<?> packet, int id) {
		if (packet instanceof ClientboundSetEntityDataPacket data) {
			return new ClientboundSetEntityDataPacket(id, data.packedItems());
		}
		if (packet instanceof ClientboundSetEquipmentPacket equipment) {
			return new ClientboundSetEquipmentPacket(id, equipment.getSlots());
		}
		if (packet instanceof ClientboundHurtAnimationPacket hurt) {
			return new ClientboundHurtAnimationPacket(id, hurt.yaw());
		}
		if (packet instanceof ClientboundAnimatePacket animate) {
			FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer(8));
			try {
				buffer.writeVarInt(id);
				buffer.writeByte(animate.getAction());
				return ClientboundAnimatePacket.STREAM_CODEC.decode(buffer);
			}
			finally {
				buffer.release();
			}
		}
		if (packet instanceof ClientboundEntityEventPacket event) {
			FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer(8));
			try {
				buffer.writeInt(id);
				buffer.writeByte(event.getEventId());
				return ClientboundEntityEventPacket.STREAM_CODEC.decode(buffer);
			}
			finally {
				buffer.release();
			}
		}
		return null;
	}

	@SuppressWarnings("unchecked")
	private static byte[] bytes(List<Packet<?>> packets, RegistryAccess registries) {
		ByteBuf all = Unpooled.buffer();
		ByteBuf one = Unpooled.buffer();
		try {
			for (Packet<?> packet : packets) {
				one.clear();
				codec(registries).encode(one, (Packet<? super ClientGamePacketListener>) packet);
				all.writeInt(one.readableBytes());
				all.writeBytes(one);
			}
			byte[] bytes = new byte[all.readableBytes()];
			all.readBytes(bytes);
			return bytes;
		}
		finally {
			one.release();
			all.release();
		}
	}

	/** The packets of an encoded run, for a reader on the server side (a test). */
	public static List<Packet<? super ClientGamePacketListener>> decode(byte[] bytes, RegistryAccess registries) {
		List<Packet<? super ClientGamePacketListener>> packets = new ArrayList<>();
		ByteBuf all = Unpooled.wrappedBuffer(bytes);
		try {
			while (all.readableBytes() >= 4) {
				int length = all.readInt();
				packets.add(codec(registries).decode(all.readSlice(length)));
			}
			return packets;
		}
		finally {
			all.release();
		}
	}
}
