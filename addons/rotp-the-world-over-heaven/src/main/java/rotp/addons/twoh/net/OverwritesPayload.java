package rotp.addons.twoh.net;

import static rotp.addons.twoh.net.OverwriteWireCodecs.*;

import java.util.List;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.net.OverwriteWire.*;
import rotp.addons.twoh.net.OverwriteWire.Process;

public record OverwritesPayload(List<AuthoredState> authored, List<StateOnSelf> onSelf, List<Process> processes) implements CustomPacketPayload {
    public static final Type<OverwritesPayload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("overwrites"));

    public static final StreamCodec<FriendlyByteBuf, OverwritesPayload> STREAM_CODEC = StreamCodec.composite(
            pagedList(AUTHORED_STATE), OverwritesPayload::authored,
            pagedList(STATE_ON_SELF), OverwritesPayload::onSelf,
            pagedList(PROCESS), OverwritesPayload::processes,
            OverwritesPayload::new);

    public OverwritesPayload {
        authored = List.copyOf(authored);
        onSelf = List.copyOf(onSelf);
        processes = List.copyOf(processes);
    }

    @Override
    public Type<OverwritesPayload> type() {
        return TYPE;
    }
}
