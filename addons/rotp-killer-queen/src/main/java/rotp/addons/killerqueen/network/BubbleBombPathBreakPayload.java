package rotp.addons.killerqueen.network;

import java.util.UUID;
import java.util.function.Consumer;

import rotp.addons.killerqueen.KillerQueenAddon;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** The ordinary block-break effect, with its source for the local bubble-visibility calculation. */
public record BubbleBombPathBreakPayload(UUID bubble, BlockPos pos, int stateId) implements CustomPacketPayload {
    public static final Type<BubbleBombPathBreakPayload> TYPE = new Type<>(KillerQueenAddon.id("bubble_path_break"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BubbleBombPathBreakPayload> STREAM_CODEC =
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, BubbleBombPathBreakPayload::bubble,
                    BlockPos.STREAM_CODEC, BubbleBombPathBreakPayload::pos,
                    ByteBufCodecs.VAR_INT, BubbleBombPathBreakPayload::stateId, BubbleBombPathBreakPayload::new);

    private static Consumer<BubbleBombPathBreakPayload> clientHandler = ignored -> {};

    public static void setClientHandler(Consumer<BubbleBombPathBreakPayload> handler) {
        clientHandler = handler;
    }

    public static void handle(BubbleBombPathBreakPayload payload, IPayloadContext context) {
        clientHandler.accept(payload);
    }

    @Override
    public Type<BubbleBombPathBreakPayload> type() {
        return TYPE;
    }
}
