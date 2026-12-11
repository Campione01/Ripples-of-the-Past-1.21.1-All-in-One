package rotp.addons.twoh.net;

import static rotp.addons.twoh.net.OverwriteWireCodecs.BOOL;
import static rotp.addons.twoh.net.OverwriteWireCodecs.INT;
import static rotp.addons.twoh.net.OverwriteWireCodecs.pagedList;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

/** A reset replaces the previous marks. A delta removes ids, then upserts the supplied marks. */
public record TouchMarksV2Payload(List<TouchMarksV2Payload.Mark> marks, List<Integer> removedIds,
        boolean reset, boolean marksEnabled) implements CustomPacketPayload {
    public static final Type<TouchMarksV2Payload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("touch_marks"));

    public record Mark(int entityId, boolean pending, boolean realmBound) {}

    private static final StreamCodec<FriendlyByteBuf, Mark> MARK = StreamCodec.composite(
            INT, Mark::entityId,
            BOOL, Mark::pending,
            BOOL, Mark::realmBound,
            Mark::new);

    public static final StreamCodec<FriendlyByteBuf, TouchMarksV2Payload> STREAM_CODEC = StreamCodec.composite(
            pagedList(MARK), TouchMarksV2Payload::marks,
            pagedList(INT), TouchMarksV2Payload::removedIds,
            BOOL, TouchMarksV2Payload::reset,
            BOOL, TouchMarksV2Payload::marksEnabled,
            TouchMarksV2Payload::new);

    public TouchMarksV2Payload {
        marks = List.copyOf(marks);
        removedIds = List.copyOf(removedIds);
    }

    public TouchMarksV2Payload(List<Mark> marks) {
        this(marks, List.of(), true, true);
    }

    TouchMarksPayload asLegacy(LinkedHashSet<Integer> known) {
        if (reset) {
            known.clear();
        }
        removedIds.forEach(known::remove);
        for (Mark mark : marks) {
            known.add(mark.entityId());
        }
        int[] entityIds = known.stream().mapToInt(Integer::intValue).toArray();
        long[] expiries = new long[entityIds.length];
        Arrays.fill(expiries, Long.MAX_VALUE);
        return new TouchMarksPayload(entityIds, expiries);
    }

    @Override
    public Type<TouchMarksV2Payload> type() {
        return TYPE;
    }
}
