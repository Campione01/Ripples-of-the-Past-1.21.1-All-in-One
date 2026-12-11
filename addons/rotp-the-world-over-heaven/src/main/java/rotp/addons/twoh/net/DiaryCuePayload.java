package rotp.addons.twoh.net;

import java.util.ArrayList;
import java.util.List;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

public record DiaryCuePayload(int path, List<Integer> notes) implements CustomPacketPayload {
    public static final Type<DiaryCuePayload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("diary_cue"));
    private static final int MAX_NOTES = 4;
    private static final int LAST_NOTE = 10;

    public static final StreamCodec<FriendlyByteBuf, DiaryCuePayload> STREAM_CODEC = StreamCodec.of(
            (buffer, payload) -> {
                buffer.writeByte(payload.path());
                buffer.writeByte(payload.notes().size());
                for (int note : payload.notes()) {
                    buffer.writeByte(note);
                }
            },
            buffer -> {
                int path = buffer.readUnsignedByte();
                int size = buffer.readUnsignedByte();
                if (!validPath(path) || size < 1 || size > MAX_NOTES) {
                    throw new DecoderException("Invalid diary path or note count");
                }
                var notes = new ArrayList<Integer>(size);
                for (int index = 0; index < size; index++) {
                    int note = buffer.readUnsignedByte();
                    if (note < 1 || note > LAST_NOTE) {
                        throw new DecoderException("Invalid diary note");
                    }
                    notes.add(note);
                }
                return new DiaryCuePayload(path, notes);
            });

    public DiaryCuePayload {
        notes = List.copyOf(notes);
        if (!validPath(path) || notes.isEmpty() || notes.size() > MAX_NOTES
                || notes.stream().anyMatch(note -> note < 1 || note > LAST_NOTE)) {
            throw new IllegalArgumentException("Invalid diary progress cue");
        }
    }

    private static boolean validPath(int path) {
        return path == 0 || path == 1;
    }

    @Override
    public Type<DiaryCuePayload> type() {
        return TYPE;
    }
}
