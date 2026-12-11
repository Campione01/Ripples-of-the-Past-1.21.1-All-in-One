package rotp.addons.scarymonsters.network;

import java.util.UUID;

import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.tool.DinosaurToolManagement;

public record DinosaurToolActionPayload(UUID id, Action action) implements CustomPacketPayload {
    public enum Action { REMOVE, REVOKE }

    public static final Type<DinosaurToolActionPayload> TYPE = new Type<>(ScaryMonstersAddon.id("dinosaur_tool_action"));
    public static final StreamCodec<RegistryFriendlyByteBuf, DinosaurToolActionPayload> STREAM_CODEC =
            StreamCodec.of((buffer, payload) -> {
                UUIDUtil.STREAM_CODEC.encode(buffer, payload.id);
                buffer.writeEnum(payload.action);
            }, buffer -> new DinosaurToolActionPayload(UUIDUtil.STREAM_CODEC.decode(buffer), buffer.readEnum(Action.class)));

    public static void handle(DinosaurToolActionPayload payload, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player) DinosaurToolManagement.action(player, payload.id, payload.action);
    }

    @Override
    public Type<DinosaurToolActionPayload> type() {
        return TYPE;
    }
}
