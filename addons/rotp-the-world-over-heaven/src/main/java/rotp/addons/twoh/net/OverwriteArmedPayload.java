package rotp.addons.twoh.net;

import static rotp.addons.twoh.net.OverwriteWireCodecs.*;
import static rotp.addons.twoh.net.OverwriteWire.*;

import java.util.List;
import javax.annotation.Nullable;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.net.OverwriteWire.*;


public record OverwriteArmedPayload(@Nullable Operation armed, int presetSlot, List<Assignment> assignments,
        long total, List<ArmSkip> skipped) implements CustomPacketPayload {
    public static final Type<OverwriteArmedPayload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("overwrite_armed"));

    public static final StreamCodec<FriendlyByteBuf, OverwriteArmedPayload> STREAM_CODEC = StreamCodec.composite(
            nullable(OPERATION), OverwriteArmedPayload::armed,
            INT, OverwriteArmedPayload::presetSlot,
            pagedList(ASSIGNMENT), OverwriteArmedPayload::assignments,
            LONG, OverwriteArmedPayload::total,
            list(ARM_SKIP, MAX_BATCH_MARKS), OverwriteArmedPayload::skipped,
            OverwriteArmedPayload::new);

    public OverwriteArmedPayload {
        assignments = List.copyOf(assignments);
        skipped = List.copyOf(skipped);
    }

    public OverwriteArmedPayload(@Nullable Operation armed, int presetSlot, List<Assignment> assignments, long total) {
        this(armed, presetSlot, assignments, total, List.of());
    }

    @Override
    public Type<OverwriteArmedPayload> type() {
        return TYPE;
    }
}
