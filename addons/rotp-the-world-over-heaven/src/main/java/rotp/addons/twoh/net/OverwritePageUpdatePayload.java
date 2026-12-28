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
import rotp.addons.twoh.net.OverwriteWire.Process;

/** Indexed lists carry upserts and removals by stable session row indices. */
public record OverwritePageUpdatePayload(SessionNonce nonce, List<MarkRow> marks, List<Integer> removedMarks, List<DeadRow> dead,
        List<Integer> removedDead, @Nullable CrosshairStatus crosshair, boolean ownRealm, SelfRow self,
        @Nullable ItemSnapshot mainHand, @Nullable ItemSnapshot offHand, WorldView world,
        List<AuthoredState> authored, List<Process> processes, List<Preset> presets,
        @Nullable Operation armed, long souls, List<StandRow> stands, List<Integer> removedStands, long expiresAt,
        boolean replaceAuthored, List<RegisteredRow> registered, List<Integer> removedRegistered,
        List<RestorableRow> restorable, List<Integer> removedRestorable, int armedHoldSeconds)
        implements CustomPacketPayload {
    public static final Type<OverwritePageUpdatePayload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("overwrite_page_update"));

    public static final StreamCodec<FriendlyByteBuf, OverwritePageUpdatePayload> STREAM_CODEC = codec();

    private static StreamCodec<FriendlyByteBuf, OverwritePageUpdatePayload> codec() {
        var marksCodec = pagedList(MARK_ROW);
        var removedMarksCodec = pagedList(INT);
        var deadCodec = pagedList(DEAD_ROW);
        var removedDeadCodec = pagedList(INT);
        var crosshairCodec = nullable(CROSSHAIR_STATUS);
        var mainHandCodec = nullable(ITEM);
        var authoredCodec = pagedList(AUTHORED_STATE);
        var processesCodec = pagedList(PROCESS);
        var presetsCodec = list(PRESET, PRESET_SLOTS);
        var armedCodec = nullable(OPERATION);
        var standsCodec = pagedList(STAND_ROW);
        var removedStandsCodec = pagedList(INT);
        var registeredCodec = pagedList(REGISTERED_ROW);
        var restorableCodec = pagedList(RESTORABLE_ROW);
        var removedRowsCodec = pagedList(INT);
        return StreamCodec.of((buf, value) -> {
            NONCE.encode(buf, value.nonce());
            marksCodec.encode(buf, value.marks());
            removedMarksCodec.encode(buf, value.removedMarks());
            deadCodec.encode(buf, value.dead());
            removedDeadCodec.encode(buf, value.removedDead());
            crosshairCodec.encode(buf, value.crosshair());
            BOOL.encode(buf, value.ownRealm());
            SELF_ROW.encode(buf, value.self());
            mainHandCodec.encode(buf, value.mainHand());
            mainHandCodec.encode(buf, value.offHand());
            WORLD_VIEW.encode(buf, value.world());
            authoredCodec.encode(buf, value.authored());
            processesCodec.encode(buf, value.processes());
            presetsCodec.encode(buf, value.presets());
            armedCodec.encode(buf, value.armed());
            LONG.encode(buf, value.souls());
            standsCodec.encode(buf, value.stands());
            removedStandsCodec.encode(buf, value.removedStands());
            LONG.encode(buf, value.expiresAt());
            BOOL.encode(buf, value.replaceAuthored());
            registeredCodec.encode(buf, value.registered());
            removedRowsCodec.encode(buf, value.removedRegistered());
            restorableCodec.encode(buf, value.restorable());
            removedRowsCodec.encode(buf, value.removedRestorable());
            INT.encode(buf, value.armedHoldSeconds());
        }, buf -> new OverwritePageUpdatePayload(
                NONCE.decode(buf), marksCodec.decode(buf), removedMarksCodec.decode(buf), deadCodec.decode(buf),
                removedDeadCodec.decode(buf), crosshairCodec.decode(buf), BOOL.decode(buf), SELF_ROW.decode(buf),
                mainHandCodec.decode(buf), mainHandCodec.decode(buf), WORLD_VIEW.decode(buf),
                authoredCodec.decode(buf), processesCodec.decode(buf), presetsCodec.decode(buf),
                armedCodec.decode(buf), LONG.decode(buf), standsCodec.decode(buf), removedStandsCodec.decode(buf),
                LONG.decode(buf), BOOL.decode(buf), registeredCodec.decode(buf), removedRowsCodec.decode(buf),
                restorableCodec.decode(buf), removedRowsCodec.decode(buf), INT.decode(buf)));
    }

    public OverwritePageUpdatePayload {
        marks = List.copyOf(marks);
        removedMarks = List.copyOf(removedMarks);
        dead = List.copyOf(dead);
        removedDead = List.copyOf(removedDead);
        authored = List.copyOf(authored);
        processes = List.copyOf(processes);
        presets = List.copyOf(presets);
        stands = List.copyOf(stands);
        removedStands = List.copyOf(removedStands);
        registered = List.copyOf(registered);
        removedRegistered = List.copyOf(removedRegistered);
        restorable = List.copyOf(restorable);
        removedRestorable = List.copyOf(removedRestorable);
    }

    public OverwritePageUpdatePayload(SessionNonce nonce, List<MarkRow> marks, List<Integer> removedMarks,
            List<DeadRow> dead, List<Integer> removedDead, @Nullable CrosshairStatus crosshair, boolean ownRealm,
            SelfRow self, @Nullable ItemSnapshot mainHand, @Nullable ItemSnapshot offHand, WorldView world,
            List<AuthoredState> authored, List<Process> processes, List<Preset> presets,
            @Nullable Operation armed, long souls, List<StandRow> stands, List<Integer> removedStands, long expiresAt,
            boolean replaceAuthored, List<RegisteredRow> registered, List<Integer> removedRegistered,
            List<RestorableRow> restorable, List<Integer> removedRestorable) {
        this(nonce, marks, removedMarks, dead, removedDead, crosshair, ownRealm, self, mainHand, offHand, world,
                authored, processes, presets, armed, souls, stands, removedStands, expiresAt, replaceAuthored,
                registered, removedRegistered, restorable, removedRestorable, 0);
    }

    public OverwritePageUpdatePayload(SessionNonce nonce, List<MarkRow> marks, List<Integer> removedMarks,
            List<DeadRow> dead, List<Integer> removedDead, @Nullable CrosshairStatus crosshair, boolean ownRealm,
            SelfRow self, @Nullable ItemSnapshot mainHand, @Nullable ItemSnapshot offHand, WorldView world,
            List<AuthoredState> authored, List<Process> processes, List<Preset> presets,
            @Nullable Operation armed, long souls, List<StandRow> stands, List<Integer> removedStands, long expiresAt,
            boolean replaceAuthored) {
        this(nonce, marks, removedMarks, dead, removedDead, crosshair, ownRealm, self, mainHand, offHand, world,
                authored, processes, presets, armed, souls, stands, removedStands, expiresAt, replaceAuthored,
                List.of(), List.of(), List.of(), List.of());
    }

    public OverwritePageUpdatePayload(SessionNonce nonce, List<MarkRow> marks, List<Integer> removedMarks,
            List<DeadRow> dead, List<Integer> removedDead, @Nullable CrosshairStatus crosshair, boolean ownRealm,
            SelfRow self, @Nullable ItemSnapshot mainHand, @Nullable ItemSnapshot offHand, WorldView world,
            List<AuthoredState> authored, List<Process> processes, List<Preset> presets,
            @Nullable Operation armed, long souls, List<StandRow> stands, List<Integer> removedStands, long expiresAt) {
        this(nonce, marks, removedMarks, dead, removedDead, crosshair, ownRealm, self, mainHand, offHand, world,
                authored, processes, presets, armed, souls, stands, removedStands, expiresAt, true);
    }

    public OverwritePageUpdatePayload(SessionNonce nonce, List<MarkRow> marks, List<Integer> removedMarks,
            List<DeadRow> dead, List<Integer> removedDead, @Nullable CrosshairStatus crosshair, boolean ownRealm,
            SelfRow self, @Nullable ItemSnapshot mainHand, @Nullable ItemSnapshot offHand, WorldView world,
            List<AuthoredState> authored, List<Process> processes, List<Preset> presets,
            @Nullable Operation armed, long souls, List<StandRow> stands, List<Integer> removedStands) {
        this(nonce, marks, removedMarks, dead, removedDead, crosshair, ownRealm, self, mainHand, offHand, world,
                authored, processes, presets, armed, souls, stands, removedStands, 0L);
    }

    public OverwritePageUpdatePayload(SessionNonce nonce, List<MarkRow> marks, List<Integer> removedMarks,
            List<DeadRow> dead, List<Integer> removedDead, @Nullable CrosshairStatus crosshair, boolean ownRealm,
            SelfRow self, @Nullable ItemSnapshot mainHand, @Nullable ItemSnapshot offHand, WorldView world,
            List<AuthoredState> authored, List<Process> processes, List<Preset> presets,
            @Nullable Operation armed, long souls) {
        this(nonce, marks, removedMarks, dead, removedDead, crosshair, ownRealm, self, mainHand, offHand, world,
                authored, processes, presets, armed, souls, List.of(), List.of(), 0L);
    }

    @Override
    public Type<OverwritePageUpdatePayload> type() {
        return TYPE;
    }
}
