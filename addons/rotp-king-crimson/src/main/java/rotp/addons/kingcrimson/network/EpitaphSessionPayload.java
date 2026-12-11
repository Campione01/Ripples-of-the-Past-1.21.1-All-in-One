package rotp.addons.kingcrimson.network;

import javax.annotation.Nullable;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.client.epitaph.EpitaphClientSession;
import rotp.addons.kingcrimson.epitaph.EpitaphMode;
import rotp.addons.kingcrimson.epitaph.api.FateVisions;

/**
 * Tells the one who foresees that his prediction began, that its phantom phase is over, and that it ended. With the
 * beginning come its mode, how far it reaches and how long its phantoms run, whether their sounds are heard, and the
 * ids of the bodies that are held to their tracks: alone on the server they live slower while the phantoms run, and
 * so do their animations. A vision of fate is told to every player of its cluster the same way, with its look; a
 * prediction of Epitaph has none.
 */
public record EpitaphSessionPayload(int session, Kind kind, EpitaphMode mode, int foresightTicks, int phaseTicks,
        boolean sounds, int[] bodies, @Nullable FateVisions.Look fateLook) implements CustomPacketPayload {
    public enum Kind {
        BEGIN,
        PHASE_OVER,
        END
    }

    private static final int MAX_BODIES = 4096;
    private static final FateVisions.Look[] LOOKS = FateVisions.Look.values();

    public static final Type<EpitaphSessionPayload> TYPE = new Type<>(KingCrimsonAddon.id("epitaph_session"));
    public static final StreamCodec<RegistryFriendlyByteBuf, EpitaphSessionPayload> STREAM_CODEC =
            StreamCodec.ofMember(EpitaphSessionPayload::encode, EpitaphSessionPayload::decode);

    public EpitaphSessionPayload {
        bodies = bodies.clone();
    }

    /** Of a prediction of Epitaph. */
    public EpitaphSessionPayload(int session, Kind kind, EpitaphMode mode, int foresightTicks, int phaseTicks, boolean sounds,
            int[] bodies) {
        this(session, kind, mode, foresightTicks, phaseTicks, sounds, bodies, null);
    }

    public static EpitaphSessionPayload of(int session, Kind kind) {
        return new EpitaphSessionPayload(session, kind, EpitaphMode.SOLO_SLOW, 0, 0, false, new int[0]);
    }

    @Override
    public int[] bodies() {
        return bodies.clone();
    }

    private void encode(RegistryFriendlyByteBuf buffer) {
        buffer.writeVarInt(session);
        buffer.writeEnum(kind);
        buffer.writeEnum(mode);
        buffer.writeVarInt(foresightTicks);
        buffer.writeVarInt(phaseTicks);
        buffer.writeBoolean(sounds);
        buffer.writeVarIntArray(bodies);
        buffer.writeByte(fateLook == null ? 0 : fateLook.ordinal() + 1);
    }

    private static EpitaphSessionPayload decode(RegistryFriendlyByteBuf buffer) {
        int session = buffer.readVarInt();
        Kind kind = buffer.readEnum(Kind.class);
        EpitaphMode mode = buffer.readEnum(EpitaphMode.class);
        int foresight = buffer.readVarInt();
        int phase = buffer.readVarInt();
        boolean sounds = buffer.readBoolean();
        int[] bodies = buffer.readVarIntArray(MAX_BODIES);
        int look = buffer.readUnsignedByte();
        return new EpitaphSessionPayload(session, kind, mode, foresight, phase, sounds, bodies,
                look == 0 ? null : LOOKS[Math.min(look, LOOKS.length) - 1]);
    }

    public static void handle(EpitaphSessionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> EpitaphClientSession.accept(payload));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
