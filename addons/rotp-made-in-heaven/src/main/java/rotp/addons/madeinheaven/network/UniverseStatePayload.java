package rotp.addons.madeinheaven.network;

import java.util.UUID;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.addons.madeinheaven.state.CinematicKind;
import rotp.addons.madeinheaven.state.UniverseClientState;
import rotp.addons.madeinheaven.state.UniverseStage;
import rotp.addons.madeinheaven.state.UniverseView;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** The universe as clients see it: sent on login, on a change of dimension and on every change of stage. */
public record UniverseStatePayload(UniverseClientState.Snapshot snapshot) implements CustomPacketPayload {
    public static final Type<UniverseStatePayload> TYPE = new Type<>(MadeInHeavenAddon.id("universe_state"));
    public static final StreamCodec<RegistryFriendlyByteBuf, UniverseStatePayload> STREAM_CODEC =
            StreamCodec.of(UniverseStatePayload::write, UniverseStatePayload::read);

    public static UniverseStatePayload from(UniverseView view) {
        return new UniverseStatePayload(new UniverseClientState.Snapshot(
                view.epoch(),
                view.skySeed(),
                view.stage(),
                view.ownerUuid(),
                view.t0(),
                view.catchUpRunning(),
                view.catchUpPending(),
                view.cinematicKind(),
                view.cinematicStart(),
                view.catchUpProgress()));
    }

    private static void write(RegistryFriendlyByteBuf buffer, UniverseStatePayload payload) {
        UniverseClientState.Snapshot snapshot = payload.snapshot();
        buffer.writeVarInt(snapshot.epoch());
        buffer.writeLong(snapshot.skySeed());
        buffer.writeVarInt(snapshot.stage().ordinal());
        buffer.writeBoolean(snapshot.ownerUuid() != null);
        if (snapshot.ownerUuid() != null) {
            buffer.writeUUID(snapshot.ownerUuid());
        }
        buffer.writeLong(snapshot.t0());
        buffer.writeBoolean(snapshot.catchUpRunning());
        buffer.writeBoolean(snapshot.catchUpPending());
        buffer.writeVarInt(snapshot.cinematicKind().ordinal());
        buffer.writeLong(snapshot.cinematicStart());
        buffer.writeFloat(snapshot.catchUpProgress());
    }

    private static UniverseStatePayload read(RegistryFriendlyByteBuf buffer) {
        int epoch = buffer.readVarInt();
        long skySeed = buffer.readLong();
        UniverseStage stage = UniverseStage.byId(buffer.readVarInt());
        UUID owner = buffer.readBoolean() ? buffer.readUUID() : null;
        return new UniverseStatePayload(new UniverseClientState.Snapshot(
                epoch,
                skySeed,
                stage,
                owner,
                buffer.readLong(),
                buffer.readBoolean(),
                buffer.readBoolean(),
                CinematicKind.byId(buffer.readVarInt()),
                buffer.readLong(),
                buffer.readFloat()));
    }

    public static void handle(UniverseStatePayload payload, IPayloadContext context) {
        UniverseClientState.apply(payload.snapshot());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
