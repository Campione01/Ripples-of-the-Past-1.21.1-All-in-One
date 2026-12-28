package rotp.addons.rokakaka;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public record RokakakaStateSyncPayload(int entityId, byte[] zoneSeverities, byte neuroPetrification,
        byte tempLimbZone, byte rockDiseaseStage, boolean wallEyesFused, long pairingDeadline,
        boolean heartMoving, String partnerName, boolean partnerTranslated, boolean changes) implements CustomPacketPayload {
    static final Type<RokakakaStateSyncPayload> TYPE = new Type<>(RokakakaAddon.id("state"));
    static final StreamCodec<RegistryFriendlyByteBuf, RokakakaStateSyncPayload> CODEC = StreamCodec.of(
            (buf, packet) -> {
                buf.writeVarInt(packet.entityId);
                buf.writeBytes(packet.zoneSeverities);
                buf.writeByte(packet.neuroPetrification);
                buf.writeByte(packet.tempLimbZone);
                buf.writeByte(packet.rockDiseaseStage);
                buf.writeBoolean(packet.wallEyesFused);
                buf.writeLong(packet.pairingDeadline);
                buf.writeBoolean(packet.heartMoving);
                buf.writeUtf(packet.partnerName);
                buf.writeBoolean(packet.partnerTranslated);
                buf.writeBoolean(packet.changes);
            }, buf -> {
                int id = buf.readVarInt();
                byte[] zones = new byte[7];
                buf.readBytes(zones);
                return new RokakakaStateSyncPayload(id, zones, buf.readByte(), buf.readByte(),
                        buf.readByte(), buf.readBoolean(), buf.readLong(), buf.readBoolean(),
                        buf.readUtf(), buf.readBoolean(), buf.readBoolean());
            });

    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("2").playToClient(TYPE, CODEC, (packet, context) -> {
            if (context.player().level().getEntity(packet.entityId) instanceof LivingEntity subject) {
                packet.applyTo(subject);
            }
        });
    }

    static RokakakaStateSyncPayload of(LivingEntity subject) {
        return of(subject, false);
    }

    static RokakakaStateSyncPayload of(LivingEntity subject, boolean changes) {
        var state = RokakakaState.peek(subject);
        if (state == null) state = new RokakakaState();
        var fusion = subject.getExistingDataOrNull(RokakakaState.FUSION);
        return new RokakakaStateSyncPayload(subject.getId(), state.zoneSeverities.clone(),
                state.neuroPetrification, state.tempLimbZone, state.rockDiseaseStage, fusion != null && fusion.fused,
                state.pairingDeadlineGameTime, state.heartMoving(), fusion == null ? "" : fusion.partnerName().orElse(""),
                fusion != null && fusion.partnerTranslated, changes);
    }

    void applyTo(LivingEntity subject) {
        var state = RokakakaState.get(subject);
        int[] previous = changes ? new int[7] : null;
        if (changes) for (int i = 0; i < 7; i++) previous[i] = state.effective(i);
        System.arraycopy(zoneSeverities, 0, state.zoneSeverities, 0, 7);
        state.neuroPetrification = neuroPetrification;
        state.tempLimbZone = tempLimbZone;
        state.rockDiseaseStage = rockDiseaseStage;
        state.pairingDeadlineGameTime = pairingDeadline;
        state.heartMoving = heartMoving;
        var fusion = WallEyesFusionState.get(subject);
        fusion.fused = wallEyesFused;
        fusion.partner = partnerName.isEmpty() ? null : partnerName;
        fusion.partnerTranslated = fusion.partner != null && partnerTranslated;
        if (changes) for (int i = 0; i < 7; i++) changed(subject, i, previous[i], state.effective(i));
    }

    private static void changed(LivingEntity subject, int zone, int before, int after) {
        if (before != after) net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(
                new ExchangeFeedback.StageChange(subject, zone, before, after));
    }

    @Override public Type<RokakakaStateSyncPayload> type() { return TYPE; }
}
