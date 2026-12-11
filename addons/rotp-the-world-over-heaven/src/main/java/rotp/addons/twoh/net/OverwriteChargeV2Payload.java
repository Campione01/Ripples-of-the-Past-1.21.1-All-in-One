package rotp.addons.twoh.net;

import static rotp.addons.twoh.net.OverwriteWireCodecs.*;
import static rotp.addons.twoh.net.OverwriteWire.*;

import java.util.List;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.net.OverwriteWire.*;


public record OverwriteChargeV2Payload(ChargePhase phase, boolean batch, List<ChargeEntry> entries, long cost, int requiredTicks,
        int heldTicks, boolean affordable, List<ChargeSkip> skipped, List<ChargeResult> results) implements CustomPacketPayload {
    public static final Type<OverwriteChargeV2Payload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("overwrite_charge"));

    public static final StreamCodec<FriendlyByteBuf, OverwriteChargeV2Payload> STREAM_CODEC = codec();

    private static StreamCodec<FriendlyByteBuf, OverwriteChargeV2Payload> codec() {
        var phaseCodec = enumCodec(ChargePhase.class);
        var entriesCodec = pagedList(CHARGE_ENTRY);
        var skippedCodec = pagedList(CHARGE_SKIP);
        var resultsCodec = pagedList(CHARGE_RESULT);
        return StreamCodec.of((buf, value) -> {
            phaseCodec.encode(buf, value.phase());
            BOOL.encode(buf, value.batch());
            entriesCodec.encode(buf, value.entries());
            LONG.encode(buf, value.cost());
            INT.encode(buf, value.requiredTicks());
            INT.encode(buf, value.heldTicks());
            BOOL.encode(buf, value.affordable());
            skippedCodec.encode(buf, value.skipped());
            resultsCodec.encode(buf, value.results());
        }, buf -> new OverwriteChargeV2Payload(
                phaseCodec.decode(buf), BOOL.decode(buf), entriesCodec.decode(buf), LONG.decode(buf), INT.decode(buf),
                INT.decode(buf), BOOL.decode(buf), skippedCodec.decode(buf), resultsCodec.decode(buf)));
    }

    public OverwriteChargeV2Payload {
        entries = List.copyOf(entries);
        skipped = List.copyOf(skipped);
        results = List.copyOf(results);
    }

    OverwriteChargePayload asLegacy() {
        int mode = entries.isEmpty() ? 0 : entries.getFirst().operationIndex();
        int[] entityIds = entries.stream().mapToInt(entry -> entry.target().entityId()).filter(id -> id >= 0).toArray();
        return new OverwriteChargePayload(mode, cost, requiredTicks, heldTicks, affordable, entityIds,
                phase == ChargePhase.END);
    }

    @Override
    public Type<OverwriteChargeV2Payload> type() {
        return TYPE;
    }
}
