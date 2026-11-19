package rotp.core.subsystems.fate.clip;

import java.util.ArrayList;
import java.util.List;

import io.netty.buffer.Unpooled;

import rotp.core.api.fate.FateClip;
import rotp.core.api.phantom.PacketBytes;
import rotp.core.api.phantom.PhantomMoment;

import net.minecraft.core.RegistryAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundRotateHeadPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Writes a clip as a phantom moment: an entry a tick, each the packets of that tick in the game protocol's own bytes.
 * The first entry adds the subject where the clip begins, with its synced data; a place the ring kept becomes a
 * teleport to it. Entity ids stay the recorded ones: the client's phantom world answers a clip's lookups with its own
 * phantoms only.
 */
public final class ClipEncoder {
	private static final byte[] NOTHING = new byte[0];

	private ClipEncoder() {}

	public static PhantomMoment moment(FateClip clip, RegistryAccess registries) {
		int after = 0;
		for (FateClip.Frame frame : clip.frames()) {
			after = Math.max(after, Math.min(FateClip.TICKS_AFTER, frame.tick()));
		}
		int size = FateClip.TICKS_BEFORE + 1 + after;
		List<List<Packet<?>>> byTick = new ArrayList<>(size);
		for (int index = 0; index < size; index++) {
			byTick.add(null);
		}
		int id = clip.entityId();
		FateClip.Pose start = clip.start();
		List<Packet<?>> first = new ArrayList<>(4);
		first.add(new ClientboundAddEntityPacket(id, clip.subject(), start.x(), start.y(), start.z(), start.xRot(), start.yRot(),
				clip.entityType(), 0, Vec3.ZERO, start.headYRot()));
		if (!clip.data().isEmpty()) {
			first.add(new ClientboundSetEntityDataPacket(id, clip.data()));
		}
		byTick.set(0, first);
		for (FateClip.Frame frame : clip.frames()) {
			int index = frame.tick() + FateClip.TICKS_BEFORE;
			if (index < 0 || index >= size) {
				continue;
			}
			List<Packet<?>> packets = byTick.get(index);
			if (packets == null) {
				packets = new ArrayList<>(2);
				byTick.set(index, packets);
			}
			if (frame.pose() != null) {
				packets.add(teleport(id, frame.pose()));
				packets.add(head(id, frame.pose()));
			}
			if (frame.packet() != null) {
				packets.add(frame.packet());
			}
		}
		List<byte[]> ticks = new ArrayList<>(size);
		for (List<Packet<?>> packets : byTick) {
			ticks.add(packets == null ? NOTHING : PacketBytes.encodeAll(packets, registries));
		}
		FateClip.Pose at = clip.atNode();
		return new PhantomMoment(clip.subject(), clip.dimension(), new Vec3(at.x(), at.y(), at.z()), clip.profile(), ticks,
				FateClip.TICKS_BEFORE);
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
}
