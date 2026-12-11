package rotp.addons.twoh.net;

import rotp.addons.twoh.TheWorldOverHeavenAddon;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record TouchMarksPayload(int[] entityIds, long[] expiryGameTimes) implements CustomPacketPayload {
    public static final int MAX_MARKS = OverwriteWire.MAX_MARKS;
    public static final Type<TouchMarksPayload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("touch_marks"));
    public static final StreamCodec<FriendlyByteBuf, TouchMarksPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                if (payload.entityIds.length > MAX_MARKS) throw new IllegalArgumentException("Legacy mark packet too large");
                buf.writeVarIntArray(payload.entityIds);
                for (long time : payload.expiryGameTimes) {
                    buf.writeVarLong(time);
                }
            },
            buf -> {
                int[] entities = buf.readVarIntArray(MAX_MARKS);
                long[] times = new long[entities.length];
                for (int i = 0; i < times.length; i++) {
                    times[i] = buf.readVarLong();
                }
                return new TouchMarksPayload(entities, times);
            });

    public TouchMarksPayload {
        if (entityIds.length != expiryGameTimes.length) {
            throw new IllegalArgumentException("Invalid mark count");
        }
        entityIds = entityIds.clone();
        expiryGameTimes = expiryGameTimes.clone();
    }

    @Override
    public int[] entityIds() {
        return entityIds.clone();
    }

    @Override
    public long[] expiryGameTimes() {
        return expiryGameTimes.clone();
    }

    @Override
    public Type<TouchMarksPayload> type() {
        return TYPE;
    }
}
