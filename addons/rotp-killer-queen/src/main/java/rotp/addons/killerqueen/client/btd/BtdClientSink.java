package rotp.addons.killerqueen.client.btd;

import java.util.List;

import javax.annotation.Nullable;

import rotp.addons.killerqueen.btd.BitesTheDustClientSink;
import rotp.addons.killerqueen.network.BtdFlightPayload;
import rotp.addons.killerqueen.network.BtdSequencePayload;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * The client's end of Bites the Dust's payloads (HANDOFF-BTD-L.md): each one starts its look. Installed at client
 * setup; the handlers run on the client's main thread.
 */
@OnlyIn(Dist.CLIENT)
public final class BtdClientSink implements BitesTheDustClientSink {
    @Override
    public void sequence(int kind, int ticksToRewind, long fromDayTime, long toDayTime) {
        BtdLook.SequenceKind sequence = switch (kind) {
            case BtdSequencePayload.ACTIVATION -> BtdLook.SequenceKind.ACTIVATION;
            case BtdSequencePayload.DETONATION_HOST -> BtdLook.SequenceKind.DETONATION_HOST;
            case BtdSequencePayload.DEATH_PICTURE -> BtdLook.SequenceKind.DEATH_PICTURE;
            default -> null;
        };
        if (sequence != null) {
            BtdLook.startSequence(sequence, ticksToRewind, fromDayTime, toDayTime);
        }
    }

    @Override
    public void triggerCue(int hostId, int triggerId, int flightTicks, String skinId) {
        BtdWorldFx.tinyFlight(BtdWorldFx.TinyKind.TRIGGER, hostId, triggerId, flightTicks, skinId);
    }

    @Override
    public void targetCue(int ticks) {
        BtdLook.startTargetCue(ticks);
    }

    @Override
    public void blast(List<Vec3> places, float scale, boolean fated) {
        BtdWorldFx.blast(places, scale, fated);
    }

    @Override
    public void flight(int kind, int fromId, int toId, int ticks, String skinId) {
        switch (kind) {
            case BtdFlightPayload.LODGE, BtdFlightPayload.PRESS_ENTER -> {
                // ticks 0: the lodge was interrupted (3.2), Killer Queen is drawn whole again at once
                if (ticks <= 0) {
                    BtdLook.endFlight(fromId);
                }
                else {
                    BtdLook.startFlight(kind == BtdFlightPayload.LODGE
                            ? BtdLook.FlightKind.LODGE : BtdLook.FlightKind.PRESS_ENTER, fromId, toId, ticks);
                }
            }
            case BtdFlightPayload.RETURN ->
                    BtdWorldFx.tinyFlight(BtdWorldFx.TinyKind.RETURN, fromId, toId, ticks, skinId);
            case BtdFlightPayload.GUARD_OUT -> BtdWorldFx.ring(fromId);
            case BtdFlightPayload.GUARD_IN -> BtdWorldFx.ring(toId);
            default -> {}
        }
    }

    @Override
    public void press(int standId, int userId, int ticks) {
        BtdWorldFx.press(standId, userId, ticks, false);
    }

    @Override
    public void cracks(int entityId, int ticks) {
        BtdCracks.start(entityId, ticks);
    }

    @Override
    public void resumeCracks(int entityId, int elapsed, int duration) {
        BtdCracks.resume(entityId, elapsed, duration);
    }

    @Override
    public void hostHud(boolean lodged, float gaze, float stay, @Nullable String identityName) {
        BtdLook.hostHud(lodged, gaze, stay, identityName);
    }
}
