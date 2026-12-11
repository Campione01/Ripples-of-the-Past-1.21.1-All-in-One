package rotp.addons.scarymonsters.network;

import java.util.List;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.tool.ToolRow;

public record DinosaurToolsPayload(int used, int cap, int nextRise, List<ToolRow> rows) implements CustomPacketPayload {
    public static final int MAX_ROWS = 64;
    public static final String NETWORK_VERSION = "11";
    public static final Type<DinosaurToolsPayload> TYPE = new Type<>(ScaryMonstersAddon.id("dinosaur_tools"));
    public static final StreamCodec<RegistryFriendlyByteBuf, DinosaurToolsPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, DinosaurToolsPayload::used,
            ByteBufCodecs.VAR_INT, DinosaurToolsPayload::cap,
            ByteBufCodecs.VAR_INT, DinosaurToolsPayload::nextRise,
            ToolRow.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_ROWS)), DinosaurToolsPayload::rows,
            DinosaurToolsPayload::new);

    private static volatile DinosaurToolsPayload latest;

    public DinosaurToolsPayload {
        rows = List.copyOf(rows);
        if (rows.size() > MAX_ROWS) throw new IllegalArgumentException("More than " + MAX_ROWS + " dinosaurized tools");
    }

    public static void handle(DinosaurToolsPayload payload, IPayloadContext context) {
        latest = payload;
    }

    public static DinosaurToolsPayload latest() {
        return latest;
    }

    public static void clear() {
        latest = null;
    }

    @Override
    public Type<DinosaurToolsPayload> type() {
        return TYPE;
    }
}
