package rotp.core.impl.stands.boyiiman;

import java.util.ArrayList;
import java.util.List;

import rotp.core.PacketsRegister;
import rotp.core.network.NetworkPayloadValidation;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** The abilities a Boy II Man user holds, to him and those who see him, and those his own Stand lost, to him alone. */
public class BoyIIManTheftSyncPacket implements CustomPacketPayload {
	private static final int MAX_ENTRIES = BoyIIManTheft.MAX_STOLEN * 4;
	private static final int MAX_REF_LENGTH = 512;
	private static CustomPacketPayload.Type<BoyIIManTheftSyncPacket> type;

	private final int entityId;
	private final List<String> held;
	private final List<String> locked;

	public BoyIIManTheftSyncPacket(int entityId, List<String> held, List<String> locked) {
		this.entityId = entityId;
		this.held = List.copyOf(held);
		this.locked = List.copyOf(locked);
	}

	public BoyIIManTheftSyncPacket(RegistryFriendlyByteBuf buf) {
		this.entityId = buf.readVarInt();
		this.held = readList(buf);
		this.locked = readList(buf);
	}

	public void write(RegistryFriendlyByteBuf buf) {
		buf.writeVarInt(entityId);
		writeList(buf, held);
		writeList(buf, locked);
	}

	private static void writeList(RegistryFriendlyByteBuf buf, List<String> list) {
		NetworkPayloadValidation.requireOutboundCollectionSize(list.size(), MAX_ENTRIES, "Boy II Man ability");
		buf.writeVarInt(list.size());
		list.forEach(entry -> buf.writeUtf(entry, MAX_REF_LENGTH));
	}

	private static List<String> readList(RegistryFriendlyByteBuf buf) {
		int size = NetworkPayloadValidation.requireCollectionSize(buf.readVarInt(), MAX_ENTRIES, buf.readableBytes(),
				"Boy II Man ability");
		List<String> list = new ArrayList<>(size);
		for (int i = 0; i < size; i++) {
			list.add(buf.readUtf(MAX_REF_LENGTH));
		}
		return list;
	}

	public static class Handler implements PacketsRegister.PacketCodecHandler<BoyIIManTheftSyncPacket> {
		public static final StreamCodec<RegistryFriendlyByteBuf, BoyIIManTheftSyncPacket> STREAM_CODEC = StreamCodec.ofMember(
				BoyIIManTheftSyncPacket::write, BoyIIManTheftSyncPacket::new);

		public Handler(ResourceLocation packetId) {
			type = new CustomPacketPayload.Type<>(packetId);
		}

		@Override
		public Type<BoyIIManTheftSyncPacket> type() {
			return type;
		}

		@Override
		public StreamCodec<? super RegistryFriendlyByteBuf, BoyIIManTheftSyncPacket> reader() {
			return STREAM_CODEC;
		}

		@Override
		public void handle(BoyIIManTheftSyncPacket payload, IPayloadContext context) {
			if (context.player() != null && context.player().level().getEntity(payload.entityId) instanceof LivingEntity entity) {
				BoyIIManTheft.onClientSync(entity, payload.held, payload.locked, entity == context.player());
			}
		}
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return type;
	}
}
