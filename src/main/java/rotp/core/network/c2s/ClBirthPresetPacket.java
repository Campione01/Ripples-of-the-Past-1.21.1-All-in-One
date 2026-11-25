package rotp.core.network.c2s;

import java.util.List;

import rotp.core.PacketsRegister;
import rotp.core.api.creature.BirthOrder;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.OrderResult;
import rotp.core.network.s2c.TrBirthPresetPacket;
import rotp.core.subsystems.creature.CommanderState;
import rotp.core.util.functions_network.NetworkUtil;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * The birth orders (創生後指令) a player picks for his next creatures under a profile; the server checks and keeps them
 * (CreatureOrders#setBirthPreset) and answers with what it kept.
 */
public record ClBirthPresetPacket(ResourceLocation profile, List<BirthOrder> orders) implements CustomPacketPayload {
    private static CustomPacketPayload.Type<ClBirthPresetPacket> type;

    public ClBirthPresetPacket {
        orders = List.copyOf(orders);
    }

    public static class Handler implements PacketsRegister.PacketCodecHandler<ClBirthPresetPacket> {
        public Handler(ResourceLocation packetId) {
            type = new CustomPacketPayload.Type<>(packetId);
        }

        @Override
        public Type<ClBirthPresetPacket> type() {
            return type;
        }

        @Override
        public StreamCodec<? super RegistryFriendlyByteBuf, ClBirthPresetPacket> reader() {
            return STREAM_CODEC;
        }

        public static final StreamCodec<RegistryFriendlyByteBuf, ClBirthPresetPacket> STREAM_CODEC = StreamCodec.ofMember(
                ClBirthPresetPacket::write, ClBirthPresetPacket::new);

        @Override
        public void handle(ClBirthPresetPacket payload, IPayloadContext context) {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            String refusal = CreatureOrders.setBirthPreset(player, payload.profile, payload.orders);
            if (refusal != null) {
                player.displayClientMessage(Component.translatable(OrderResult.refused(refusal).refusalKey()), true);
                // his client shows what the server kept
                PacketDistributor.sendToPlayer(player, new TrBirthPresetPacket(payload.profile,
                        CommanderState.get(player).presets(payload.profile)));
            }
        }
    }

    public ClBirthPresetPacket(RegistryFriendlyByteBuf buf) {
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
