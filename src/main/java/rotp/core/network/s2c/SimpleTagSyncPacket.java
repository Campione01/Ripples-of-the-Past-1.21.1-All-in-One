package rotp.core.network.s2c;

import java.util.List;

import rotp.core.PacketsRegister;
import rotp.core.init.SimpleTagLoader;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** The server's ripples tags (SimpleTagKey) as they are after its data packs: sent at login and after each /reload. */
public record SimpleTagSyncPacket(List<TypeTags> types) implements CustomPacketPayload {
	public static final int MAX_TYPES = 64;
	public static final int MAX_TAGS_PER_TYPE = 1024;
	public static final int MAX_VALUES_PER_TAG = 8192;
	public static final int MAX_DIRECTORY_LENGTH = 256;
	private static CustomPacketPayload.Type<SimpleTagSyncPacket> type;

	public record TypeTags(String directory, List<TagValues> tags) {}

	public record TagValues(ResourceLocation tag, List<ResourceLocation> values) {}

	public static final StreamCodec<ByteBuf, TagValues> TAG_CODEC = StreamCodec.composite(
			ResourceLocation.STREAM_CODEC, TagValues::tag,
			ResourceLocation.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_VALUES_PER_TAG)), TagValues::values,
			TagValues::new);

	public static final StreamCodec<ByteBuf, TypeTags> TYPE_CODEC = StreamCodec.composite(
			ByteBufCodecs.stringUtf8(MAX_DIRECTORY_LENGTH), TypeTags::directory,
			TAG_CODEC.apply(ByteBufCodecs.list(MAX_TAGS_PER_TYPE)), TypeTags::tags,
			TypeTags::new);

	public static final StreamCodec<ByteBuf, SimpleTagSyncPacket> STREAM_CODEC =
			TYPE_CODEC.apply(ByteBufCodecs.<ByteBuf, TypeTags>list(MAX_TYPES))
			.map(SimpleTagSyncPacket::new, SimpleTagSyncPacket::types);

	public static class Handler implements PacketsRegister.PacketCodecHandler<SimpleTagSyncPacket> {

		public Handler(ResourceLocation packetId) {
			type = new CustomPacketPayload.Type<>(packetId);
		}

		@Override
		public Type<SimpleTagSyncPacket> type() {
			return type;
		}

		@Override
		public StreamCodec<? super RegistryFriendlyByteBuf, SimpleTagSyncPacket> reader() {
			return STREAM_CODEC;
		}

		@Override
		public void handle(SimpleTagSyncPacket payload, IPayloadContext context) {
			SimpleTagLoader.receive(payload, context.connection().isMemoryConnection());
		}

	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return type;
	}

}
