package rotp.addons.twoh.net;

import static rotp.addons.twoh.net.OverwriteWireCodecs.*;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.net.OverwriteWire.FxKind;
import rotp.addons.twoh.net.OverwriteWire.ResultRef;
import rotp.addons.twoh.net.OverwriteWire.TargetDescriptor;

import rotp.core.api.power.PowerEffectImmunity.Kind;

public record OverwriteFxPayload(FxKind kind, String group, int casterEntityId, List<TargetDescriptor> targets, double sizeHint,
        @Nullable ResultRef result, boolean targetWarning, Vec3 casterDirection, List<OverwriteFxPayload.OperationFx> operations,
        int totalTicks, long startGameTime)
        implements CustomPacketPayload {
    public static final Type<OverwriteFxPayload> TYPE = new Type<>(TheWorldOverHeavenAddon.id("overwrite_fx"));
    public static final int MAX_RETURNING_DROPS = 256;

    public enum AttributeDelta { NONE, INCREASE, DECREASE }

    /** targetIndex points into this payload's targets list. */
    public record OperationFx(int targetIndex, ResourceLocation operationId, AttributeDelta attributeDelta,
            List<Integer> returningDropEntityIds) {
        public OperationFx {
            if (targetIndex < 0) {
                throw new IllegalArgumentException("Negative overwrite FX target index");
            }
            returningDropEntityIds = List.copyOf(returningDropEntityIds);
        }
    }

    private static final StreamCodec<FriendlyByteBuf, OperationFx> OPERATION_FX = StreamCodec.composite(
            INT, OperationFx::targetIndex,
            ID, OperationFx::operationId,
            enumCodec(AttributeDelta.class), OperationFx::attributeDelta,
            list(INT, MAX_RETURNING_DROPS), OperationFx::returningDropEntityIds,
            OperationFx::new);

    public static final StreamCodec<FriendlyByteBuf, OverwriteFxPayload> STREAM_CODEC = codec();

    private static StreamCodec<FriendlyByteBuf, OverwriteFxPayload> codec() {
        var kindCodec = enumCodec(FxKind.class);
        var targetsCodec = pagedList(TARGET);
        var resultCodec = nullable(RESULT_REF);
        var operationsCodec = pagedList(OPERATION_FX);
        return StreamCodec.of((buf, value) -> {
            kindCodec.encode(buf, value.kind());
            if (value.kind() == FxKind.CONTACT_NEGATED) {
                buf.writeByte(value.contactKind().ordinal());
            } else {
                TEXT.encode(buf, value.group());
            }
            INT.encode(buf, value.casterEntityId());
            targetsCodec.encode(buf, value.targets());
            NUMBER.encode(buf, value.sizeHint());
            resultCodec.encode(buf, value.result());
            BOOL.encode(buf, value.targetWarning());
            VECTOR.encode(buf, value.casterDirection());
            operationsCodec.encode(buf, value.operations());
            INT.encode(buf, value.totalTicks());
            LONG.encode(buf, value.startGameTime());
        }, buf -> {
            FxKind kind = kindCodec.decode(buf);
            String group = kind == FxKind.CONTACT_NEGATED ? readContactKind(buf).name() : TEXT.decode(buf);
            return new OverwriteFxPayload(
                kind, group, INT.decode(buf), targetsCodec.decode(buf), NUMBER.decode(buf),
                resultCodec.decode(buf), BOOL.decode(buf), VECTOR.decode(buf), operationsCodec.decode(buf),
                INT.decode(buf), LONG.decode(buf));
        });
    }

    public OverwriteFxPayload {
        if (totalTicks < 0 || startGameTime < 0) {
            throw new IllegalArgumentException("Negative overwrite charge timing");
        }
        if (kind == FxKind.CONTACT_NEGATED && Kind.valueOf(group) == Kind.RESTORE) {
            throw new IllegalArgumentException("RESTORE cannot be negated");
        }
        targets = List.copyOf(targets);
        operations = List.copyOf(operations);
        for (OperationFx operation : operations) {
            if (operation.targetIndex() >= targets.size()) {
                throw new IllegalArgumentException("Overwrite FX target index exceeds target list");
            }
        }
    }

    public OverwriteFxPayload(FxKind kind, String group, int casterEntityId, List<TargetDescriptor> targets, double sizeHint,
            @Nullable ResultRef result, boolean targetWarning, Vec3 casterDirection, List<OperationFx> operations) {
        this(kind, group, casterEntityId, targets, sizeHint, result, targetWarning, casterDirection, operations, 0, 0);
    }

    public OverwriteFxPayload(FxKind kind, String group, int casterEntityId, List<TargetDescriptor> targets, double sizeHint,
            @Nullable ResultRef result, boolean targetWarning, Vec3 casterDirection) {
        this(kind, group, casterEntityId, targets, sizeHint, result, targetWarning, casterDirection, List.of());
    }

    /** CONTACT_NEGATED puts the C12 category on the wire in one byte. */
    public Kind contactKind() {
        return Kind.valueOf(group);
    }

    private static Kind readContactKind(FriendlyByteBuf buffer) {
        int kind = buffer.readUnsignedByte();
        if (kind >= Kind.RESTORE.ordinal()) {
            throw new IllegalArgumentException("Invalid negated power effect: " + kind);
        }
        return Kind.values()[kind];
    }

    @Override
    public Type<OverwriteFxPayload> type() {
        return TYPE;
    }
}
