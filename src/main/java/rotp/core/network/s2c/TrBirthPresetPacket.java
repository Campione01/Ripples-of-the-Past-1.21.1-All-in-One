package rotp.core.network.s2c;

import java.util.List;

import rotp.core.PacketsRegister;
import rotp.core.api.creature.BirthOrder;
import rotp.core.client.creature.ClientBirthPresets;
import rotp.core.subsystems.creature.CommanderState;
import rotp.core.util.functions_network.NetworkUtil;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** The birth orders the server keeps for its player under a profile (none: he has none). */
public record TrBirthPresetPacket(ResourceLocation profile, List<BirthOrder> orders) implements CustomPacketPayload {
    private static CustomPacketPayload.Type<TrBirthPresetPacket> type;

    public TrBirthPresetPacket {
        orders = List.copyOf(orders);
    }

    public static class Handler implements PacketsRegister.PacketCodecHandler<TrBirthPresetPacket> {
        public Handler(ResourceLocation packetId) {
            type = new CustomPacketPayload.Type<>(packetId);
        }

        @Override
        public Type<TrBirthPresetPacket> type() {
            return type;
        }

        @Override
        public StreamCodec<? super RegistryFriendlyByteBuf, TrBirthPresetPacket> reader() {
            return STREAM_CODEC;
        }

        public static final StreamCodec<RegistryFriendlyByteBuf, TrBirthPresetPacket> STREAM_CODEC = StreamCodec.ofMember(
                TrBirthPresetPacket::write, TrBirthPresetPacket::new);

        @Override
        public void handle(TrBirthPresetPacket payload, IPayloadContext context) {
            ClientBirthPresets.set(payload.profile, payload.orders);
        }
    }

    public TrBirthPresetPacket(RegistryFriendlyByteBuf buf) {
        this(buf.readResourceLocation(), NetworkUtil.readCollection(buf, BirthOrder::read, CommanderState.MAX_PRESET));
    }

    public void write(RegistryFriendlyByteBuf buf) {
        buf.writeResourceLocation(profile);
        NetworkUtil.writeCollection(buf, orders, (out, order) -> order.write(out), CommanderState.MAX_PRESET);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return type;
    }
}
