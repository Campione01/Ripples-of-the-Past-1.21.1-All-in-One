package rotp.addons.scarymonsters.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.tool.DinosaurTools;

public record DinosaurToolTuningPayload(double durability, double efficiency, double damage, double defense)
        implements CustomPacketPayload {
    public static final Type<DinosaurToolTuningPayload> TYPE = new Type<>(ScaryMonstersAddon.id("dinosaur_tool_tuning"));
    public static final StreamCodec<RegistryFriendlyByteBuf, DinosaurToolTuningPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.DOUBLE, DinosaurToolTuningPayload::durability,
            ByteBufCodecs.DOUBLE, DinosaurToolTuningPayload::efficiency,
            ByteBufCodecs.DOUBLE, DinosaurToolTuningPayload::damage,
            ByteBufCodecs.DOUBLE, DinosaurToolTuningPayload::defense,
            DinosaurToolTuningPayload::new);

    public static void send(ServerPlayer player) {
        var tuning = DinosaurTools.serverTuning();
        PacketDistributor.sendToPlayer(player, new DinosaurToolTuningPayload(tuning.durability(), tuning.efficiency(),
                tuning.damage(), tuning.defense()));
    }

    public static void handle(DinosaurToolTuningPayload payload, IPayloadContext context) {
        DinosaurTools.syncClientTuning(new DinosaurTools.Tuning(payload.durability, payload.efficiency, payload.damage, payload.defense));
    }

    @Override
    public Type<DinosaurToolTuningPayload> type() {
        return TYPE;
    }
}
