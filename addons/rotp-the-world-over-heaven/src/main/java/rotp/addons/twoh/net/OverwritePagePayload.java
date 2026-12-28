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
import net.minecraft.resources.ResourceLocation;
import rotp.addons.twoh.net.OverwriteWire.Process;

/**
 * @param touch the number of the press ({@link TouchPress#number}) that this page of what it met answers, and then of every
 *              page that goes on from it; {@link TouchPress#NO_FACTS} when he opened the book
 */
public record OverwritePagePayload(SessionNonce nonce, long expiresAt, ResourceLocation dimension, TargetRef initialRow,
        List<MarkRow> marks, List<DeadRow> dead, @Nullable CrosshairRow crosshair, boolean ownRealm,
        SelfRow self, @Nullable ItemSnapshot mainHand, @Nullable ItemSnapshot offHand, WorldView world,
        List<AuthoredState> authored, List<Process> processes, List<Preset> presets,
        @Nullable Operation armed, long souls, List<StandRow> stands, boolean renewal,
        List<RegisteredRow> registered, List<RestorableRow> restorable, int armedHoldSeconds, int touch)
        implements CustomPacketPayload {
    public static final Type<OverwritePagePayload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("overwrite_page"));

    public static final StreamCodec<FriendlyByteBuf, OverwritePagePayload> STREAM_CODEC = codec();

    private static StreamCodec<FriendlyByteBuf, OverwritePagePayload> codec() {
        var marksCodec = pagedList(MARK_ROW);
        var deadCodec = pagedList(DEAD_ROW);
        var crosshairCodec = nullable(CROSSHAIR);
        var mainHandCodec = nullable(ITEM);
        var authoredCodec = pagedList(AUTHORED_STATE);
        var processesCodec = pagedList(PROCESS);
        var presetsCodec = list(PRESET, PRESET_SLOTS);
        var armedCodec = nullable(OPERATION);
        var standsCodec = pagedList(STAND_ROW);
        var registeredCodec = pagedList(REGISTERED_ROW);
        var restorableCodec = pagedList(RESTORABLE_ROW);
        return StreamCodec.of((buf, value) -> {
            NONCE.encode(buf, value.nonce());
            LONG.encode(buf, value.expiresAt());
            ID.encode(buf, value.dimension());
            TARGET_REF.encode(buf, value.initialRow());
            marksCodec.encode(buf, value.marks());
            deadCodec.encode(buf, value.dead());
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
            BOOL.encode(buf, value.renewal());
            registeredCodec.encode(buf, value.registered());
            restorableCodec.encode(buf, value.restorable());
            INT.encode(buf, value.armedHoldSeconds());
            INT.encode(buf, value.touch());
        }, buf -> new OverwritePagePayload(
                NONCE.decode(buf), LONG.decode(buf), ID.decode(buf), TARGET_REF.decode(buf), marksCodec.decode(buf),
                deadCodec.decode(buf), crosshairCodec.decode(buf), BOOL.decode(buf), SELF_ROW.decode(buf),
                mainHandCodec.decode(buf), mainHandCodec.decode(buf), WORLD_VIEW.decode(buf),
                authoredCodec.decode(buf), processesCodec.decode(buf), presetsCodec.decode(buf),
                armedCodec.decode(buf), LONG.decode(buf), standsCodec.decode(buf), BOOL.decode(buf),
                registeredCodec.decode(buf), restorableCodec.decode(buf), INT.decode(buf), INT.decode(buf)));
    }

    public OverwritePagePayload {
        marks = List.copyOf(marks);
        dead = List.copyOf(dead);
        authored = List.copyOf(authored);
        processes = List.copyOf(processes);
        presets = List.copyOf(presets);
        stands = List.copyOf(stands);
        registered = List.copyOf(registered);
        restorable = List.copyOf(restorable);
    }

    public OverwritePagePayload(SessionNonce nonce, long expiresAt, ResourceLocation dimension, TargetRef initialRow,
            List<MarkRow> marks, List<DeadRow> dead, @Nullable CrosshairRow crosshair, boolean ownRealm,
            SelfRow self, @Nullable ItemSnapshot mainHand, @Nullable ItemSnapshot offHand, WorldView world,
            List<AuthoredState> authored, List<Process> processes, List<Preset> presets,
            @Nullable Operation armed, long souls, List<StandRow> stands, boolean renewal,
            List<RegisteredRow> registered, List<RestorableRow> restorable) {
        this(nonce, expiresAt, dimension, initialRow, marks, dead, crosshair, ownRealm, self, mainHand, offHand,
                world, authored, processes, presets, armed, souls, stands, renewal, registered, restorable, 0,
                TouchPress.NO_FACTS);
    }

    public OverwritePagePayload(SessionNonce nonce, long expiresAt, ResourceLocation dimension, TargetRef initialRow,
            List<MarkRow> marks, List<DeadRow> dead, @Nullable CrosshairRow crosshair, boolean ownRealm,
            SelfRow self, @Nullable ItemSnapshot mainHand, @Nullable ItemSnapshot offHand, WorldView world,
            List<AuthoredState> authored, List<Process> processes, List<Preset> presets,
            @Nullable Operation armed, long souls, List<StandRow> stands, boolean renewal) {
        this(nonce, expiresAt, dimension, initialRow, marks, dead, crosshair, ownRealm, self, mainHand, offHand,
                world, authored, processes, presets, armed, souls, stands, renewal, List.of(), List.of());
    }

    public OverwritePagePayload(SessionNonce nonce, long expiresAt, ResourceLocation dimension, TargetRef initialRow,
            List<MarkRow> marks, List<DeadRow> dead, @Nullable CrosshairRow crosshair, boolean ownRealm,
            SelfRow self, @Nullable ItemSnapshot mainHand, @Nullable ItemSnapshot offHand, WorldView world,
            List<AuthoredState> authored, List<Process> processes, List<Preset> presets,
            @Nullable Operation armed, long souls, List<StandRow> stands) {
        this(nonce, expiresAt, dimension, initialRow, marks, dead, crosshair, ownRealm, self, mainHand, offHand,
                world, authored, processes, presets, armed, souls, stands, false);
    }

    public OverwritePagePayload(SessionNonce nonce, long expiresAt, ResourceLocation dimension, TargetRef initialRow,
            List<MarkRow> marks, List<DeadRow> dead, @Nullable CrosshairRow crosshair, boolean ownRealm,
            SelfRow self, @Nullable ItemSnapshot mainHand, @Nullable ItemSnapshot offHand, WorldView world,
            List<AuthoredState> authored, List<Process> processes, List<Preset> presets,
            @Nullable Operation armed, long souls) {
        this(nonce, expiresAt, dimension, initialRow, marks, dead, crosshair, ownRealm, self, mainHand, offHand,
                world, authored, processes, presets, armed, souls, List.of());
    }

    @Override
    public Type<OverwritePagePayload> type() {
        return TYPE;
    }
}
