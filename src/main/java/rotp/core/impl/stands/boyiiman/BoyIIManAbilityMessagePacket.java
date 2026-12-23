package rotp.core.impl.stands.boyiiman;

import java.util.Optional;

import rotp.core.PacketsRegister;
import rotp.core.impl.stands.boyiiman.BoyIIManTheft.StolenRef;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Tells a player which ability a match took or gave back. The reader's client names the ability: many Stands have their
 * abilities' names in their skins only, which a dedicated server does not load.
 */
public record BoyIIManAbilityMessagePacket(Message message, StolenRef ability, Optional<Component> thief)
		implements CustomPacketPayload {
	private static CustomPacketPayload.Type<BoyIIManAbilityMessagePacket> type;

	public static final StreamCodec<RegistryFriendlyByteBuf, BoyIIManAbilityMessagePacket> STREAM_CODEC = StreamCodec.ofMember(
			BoyIIManAbilityMessagePacket::write, BoyIIManAbilityMessagePacket::new);

	public enum Message {
		STOLEN_THIEF("ability_stolen_thief"),
		STOLEN_VICTIM("ability_stolen_victim"),
		RETURNED_VICTIM("ability_returned_victim"),
		RETURNED_THIEF("ability_returned_thief");

		private final String key;

		Message(String key) {
			this.key = key;
		}
	}

	private BoyIIManAbilityMessagePacket(RegistryFriendlyByteBuf buf) {
		this(buf.readEnum(Message.class), new StolenRef(buf.readResourceLocation(), buf.readUtf()),
				ComponentSerialization.OPTIONAL_STREAM_CODEC.decode(buf));
	}

	private void write(RegistryFriendlyByteBuf buf) {
		buf.writeEnum(message);
		buf.writeResourceLocation(ability.standId());
		buf.writeUtf(ability.name());
		ComponentSerialization.OPTIONAL_STREAM_CODEC.encode(buf, thief);
	}

	/** The line as {@code reader} sees it; on the reader's client, where the skins are. */
	public Component text(LivingEntity reader) {
		Component name = ability.displayName(reader);
		return thief.isPresent()
				? Component.translatable(BoyIIManMatches.KEY + message.key, name, thief.get())
				: Component.translatable(BoyIIManMatches.KEY + message.key, name);
	}

	public static class Handler implements PacketsRegister.PacketCodecHandler<BoyIIManAbilityMessagePacket> {
		public Handler(ResourceLocation packetId) {
			type = new CustomPacketPayload.Type<>(packetId);
		}

		@Override
		public Type<BoyIIManAbilityMessagePacket> type() {
			return type;
		}

		@Override
		public StreamCodec<? super RegistryFriendlyByteBuf, BoyIIManAbilityMessagePacket> reader() {
			return STREAM_CODEC;
		}

		@Override
		public void handle(BoyIIManAbilityMessagePacket payload, IPayloadContext context) {
			Player reader = context.player();
			if (reader != null) {
				reader.displayClientMessage(payload.text(reader), false);
			}
		}
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return type;
	}
}
