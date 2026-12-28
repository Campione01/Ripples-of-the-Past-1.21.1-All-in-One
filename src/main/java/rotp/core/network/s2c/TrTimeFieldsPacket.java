package rotp.core.network.s2c;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.core.api.time.TimeFields.Geometry;
import rotp.core.api.time.TimeFields.Shape;
import rotp.core.api.time.TimeFields.Visual;
import rotp.core.core.JojoMod;
import rotp.core.network.NetworkPayloadValidation;
import rotp.core.subsystems.time.TimeFieldMirror;

/** One ordered page of a dimension's replacement snapshot. A partial snapshot never replaces the visible one. */
public record TrTimeFieldsPacket(ResourceKey<Level> dimension, long session, long generation, long tick,
		int page, boolean last, List<Visual> fields) implements CustomPacketPayload {
	public static final Type<TrTimeFieldsPacket> TYPE = new Type<>(JojoMod.resLoc("time_fields"));
	public static final StreamCodec<RegistryFriendlyByteBuf, TrTimeFieldsPacket> STREAM_CODEC =
			StreamCodec.ofMember(TrTimeFieldsPacket::write, TrTimeFieldsPacket::read);
	public static final int PAGE_SIZE = 4;
	public static final int MAX_CHUNKS = 8192;

	public TrTimeFieldsPacket {
		NetworkPayloadValidation.requireOutboundGeneration(session, "time field session");
		NetworkPayloadValidation.requireOutboundGeneration(generation, "time field snapshot");
		NetworkPayloadValidation.requireOutboundCollectionSize(fields.size(), PAGE_SIZE, "time fields");
		if (page < 0 || !last && fields.size() != PAGE_SIZE) throw new IllegalArgumentException("Invalid field page");
		fields = List.copyOf(fields);
	}

	@Override
	public Type<TrTimeFieldsPacket> type() {
		return TYPE;
	}

	private void write(RegistryFriendlyByteBuf buf) {
		buf.writeResourceKey(dimension);
		buf.writeVarLong(session);
		buf.writeVarLong(generation);
		buf.writeLong(tick);
		buf.writeVarInt(page);
		buf.writeBoolean(last);
		buf.writeVarInt(fields.size());
		for (Visual field : fields) {
			buf.writeResourceLocation(field.source());
			buf.writeBoolean(field.stop());
			if (field.stop()) buf.writeVarLong(field.segmentId());
			else buf.writeUUID(field.fieldId());
			Geometry geometry = field.geometry();
			buf.writeEnum(geometry.shape());
			buf.writeDouble(geometry.centerX());
			buf.writeDouble(geometry.centerZ());
			buf.writeDouble(geometry.radius());
			buf.writeVarInt(NetworkPayloadValidation.requireOutboundCollectionSize(
					geometry.chunks().size(), MAX_CHUNKS, "time field chunks"));
			for (long chunk : geometry.chunks()) buf.writeLong(chunk);
			buf.writeFloat(field.rate());
			buf.writeLong(field.startTick());
			buf.writeLong(field.endTick());
			buf.writeVarInt(field.fadeTicks());
			buf.writeBoolean(field.absolute());
			buf.writeBoolean(field.fading());
		}
	}

	private static TrTimeFieldsPacket read(RegistryFriendlyByteBuf buf) {
		ResourceKey<Level> dimension = buf.readResourceKey(Registries.DIMENSION);
		long session = NetworkPayloadValidation.requireGeneration(buf.readVarLong(), "time field session");
		long generation = NetworkPayloadValidation.requireGeneration(buf.readVarLong(), "time field snapshot");
		long tick = buf.readLong();
		int page = buf.readVarInt();
		boolean last = buf.readBoolean();
		int count = NetworkPayloadValidation.requireCollectionSize(buf.readVarInt(), PAGE_SIZE, "time fields");
		List<Visual> fields = new ArrayList<>(count);
		for (int i = 0; i < count; i++) {
			ResourceLocation source = buf.readResourceLocation();
			boolean stop = buf.readBoolean();
			long segment = stop ? buf.readVarLong() : 0;
			UUID id = stop ? null : buf.readUUID();
			Shape shape = buf.readEnum(Shape.class);
			double x = buf.readDouble(), z = buf.readDouble(), radius = buf.readDouble();
			int size = NetworkPayloadValidation.requireCollectionSize(buf.readVarInt(), MAX_CHUNKS,
					buf.readableBytes() / Long.BYTES, "time field chunks");
			Set<Long> chunks = new HashSet<>();
			for (int j = 0; j < size; j++) chunks.add(buf.readLong());
			fields.add(new Visual(source, id, segment, new Geometry(shape, x, z, radius, chunks),
					buf.readFloat(), buf.readLong(), buf.readLong(), buf.readVarInt(), buf.readBoolean(), buf.readBoolean()));
		}
		return new TrTimeFieldsPacket(dimension, session, generation, tick, page, last, fields);
	}

	public static void handle(TrTimeFieldsPacket packet, IPayloadContext context) {
		TimeFieldMirror.receive(context.player().level(), packet);
	}
}
