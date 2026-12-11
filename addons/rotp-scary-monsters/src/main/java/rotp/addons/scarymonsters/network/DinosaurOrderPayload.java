package rotp.addons.scarymonsters.network;

import java.util.ArrayList;
import java.util.List;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.command.DinosaurCommand;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.OrderParam;

/**
 * The order panel's order: the network ids of the dinosaurs picked, the order, and the stance for a Stance order. The
 * server keeps only the user's own dinosaurs; its answer goes to him with a fresh roster.
 */
public record DinosaurOrderPayload(List<Integer> ids, ResourceLocation order, String mode) implements CustomPacketPayload {
    public static final Type<DinosaurOrderPayload> TYPE = new Type<>(ScaryMonstersAddon.id("dinosaur_order"));
    public static final StreamCodec<RegistryFriendlyByteBuf, DinosaurOrderPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public DinosaurOrderPayload decode(RegistryFriendlyByteBuf buffer) {
            int count = buffer.readVarInt();
            if (count < 0 || count > CreatureOrders.MAX_CREATURES_PER_ORDER) {
                throw new DecoderException("Too many dinosaurs in one order: " + count);
            }
            List<Integer> ids = new ArrayList<>(count);
            for (int index = 0; index < count; index++) ids.add(buffer.readVarInt());
            return new DinosaurOrderPayload(List.copyOf(ids), buffer.readResourceLocation(),
                    buffer.readUtf(OrderParam.MAX_MODE_LENGTH));
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buffer, DinosaurOrderPayload payload) {
            buffer.writeVarInt(payload.ids().size());
            for (int id : payload.ids()) buffer.writeVarInt(id);
            buffer.writeResourceLocation(payload.order());
            buffer.writeUtf(payload.mode(), OrderParam.MAX_MODE_LENGTH);
        }
    };

    public static void handle(DinosaurOrderPayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) return;
        player.displayClientMessage(DinosaurCommand.order(player, payload.ids(), payload.order(), payload.mode()).message(),
                true);
        DinosaurRosterPayload.send(player);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
