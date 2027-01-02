package rotp.addons.twoh.net;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.race.RaceChange;
import rotp.addons.twoh.overwrite.race.RaceJobs;
import rotp.addons.twoh.overwrite.race.RaceOrder;
import rotp.addons.twoh.overwrite.race.RaceOverwrites.Code;
import rotp.addons.twoh.overwrite.race.RaceWeaknesses;
import rotp.core.api.entity.EntityWeaknesses;
import rotp.core.impl.powers.pillarman.PillarmanMode;

/** Race operations use the existing overwrite page's nonce and target rows. */
public final class RaceOverwritePayloads {
    private RaceOverwritePayloads() {}

    public enum Action { VIEW, PREVIEW, ARM, DISARM, DISCARD }
    public enum Phase { QUOTE, ARMED, DISARMED, START, UPDATE, END, CANCELLED, INTERRUPTED }

    /** {@code shownSouls}: the price on the page as he presses (ARM), -1 for none; what costs more by now is not written. */
    public record Request(SessionNonce nonce, TargetRef target, Action action, @Nullable RaceJobs.Edit edit,
                          @Nullable ResourceLocation archive, long shownSouls) implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(TheWorldOverHeavenAddon.id("overwrite_race_request"));
        public static final StreamCodec<FriendlyByteBuf, Request> STREAM_CODEC = StreamCodec.of(
                (buf, row) -> {
                    writeTarget(buf, row.nonce(), row.target());
                    buf.writeEnum(row.action());
                    switch (row.action()) {
                        case PREVIEW -> writeEdit(buf, row.edit());
                        case ARM -> {
                            writeEdit(buf, row.edit());
                            buf.writeLong(row.shownSouls());
                        }
                        case DISCARD -> buf.writeResourceLocation(row.archive());
                        case VIEW, DISARM -> {}
                    }
                }, buf -> {
                    var nonce = OverwriteWireCodecs.NONCE.decode(buf);
                    var target = OverwriteWireCodecs.TARGET_REF.decode(buf);
                    var action = buf.readEnum(Action.class);
                    return switch (action) {
                        case PREVIEW -> new Request(nonce, target, action, readEdit(buf), null);
                        case ARM -> new Request(nonce, target, action, readEdit(buf), null, buf.readLong());
                        case DISCARD -> new Request(nonce, target, action, null, buf.readResourceLocation());
                        case VIEW, DISARM -> new Request(nonce, target, action, null, null);
                    };
                });

        public Request {
            if ((action == Action.PREVIEW || action == Action.ARM) != (edit != null)
                    || (action == Action.DISCARD) != (archive != null)
                    || shownSouls < -1 || shownSouls >= 0 && action != Action.ARM) {
                throw new IllegalArgumentException("Invalid race overwrite request");
            }
        }

        public Request(SessionNonce nonce, TargetRef target, Action action, @Nullable RaceJobs.Edit edit,
                @Nullable ResourceLocation archive) {
            this(nonce, target, action, edit, archive, -1);
        }

        @Override public Type<Request> type() { return TYPE; }
    }

    public record Status(SessionNonce nonce, TargetRef target, Phase phase, Code code, long souls,
                         boolean affordable, boolean archived, boolean beneficial,
                         Map<RaceOrder.Field, Double> values) implements CustomPacketPayload {
        public static final Type<Status> TYPE = new Type<>(TheWorldOverHeavenAddon.id("overwrite_race_status"));
        public static final StreamCodec<FriendlyByteBuf, Status> STREAM_CODEC = StreamCodec.of(
                (buf, row) -> {
                    writeTarget(buf, row.nonce(), row.target());
                    buf.writeEnum(row.phase()).writeEnum(row.code());
                    buf.writeVarLong(row.souls());
                    buf.writeBoolean(row.affordable()).writeBoolean(row.archived()).writeBoolean(row.beneficial());
                    writeValues(buf, row.values());
                }, buf -> new Status(OverwriteWireCodecs.NONCE.decode(buf), OverwriteWireCodecs.TARGET_REF.decode(buf),
                        buf.readEnum(Phase.class), buf.readEnum(Code.class), buf.readVarLong(),
                        buf.readBoolean(), buf.readBoolean(), buf.readBoolean(), readValues(buf)));

        public Status { values = Map.copyOf(values); }
        @Override public Type<Status> type() { return TYPE; }
    }

    public record Details(SessionNonce nonce, TargetRef target, RaceJobs.TargetData data) implements CustomPacketPayload {
        public static final Type<Details> TYPE = new Type<>(TheWorldOverHeavenAddon.id("overwrite_race_details"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Details> STREAM_CODEC = StreamCodec.of(
                (buf, row) -> {
                    writeTarget(buf, row.nonce(), row.target());
                    var data = row.data();
                    buf.writeResourceLocation(data.current());
                    buf.writeCollection(data.held(), FriendlyByteBuf::writeResourceLocation);
                    buf.writeCollection(data.destinations(), FriendlyByteBuf::writeResourceLocation);
                    buf.writeCollection(data.archives(), (out, archive) -> {
                        out.writeResourceLocation(archive.power());
                        writeValues(out, archive.values());
                    });
                    buf.writeVarInt(data.weaknesses().size());
                    for (var weakness : data.weaknesses()) {
                        buf.writeResourceLocation(weakness.id());
                        ComponentSerialization.STREAM_CODEC.encode(buf, weakness.name());
                        buf.writeVarInt(weakness.grades().size());
                        for (var grade : weakness.grades()) {
                            buf.writeResourceLocation(grade.id());
                            ComponentSerialization.STREAM_CODEC.encode(buf, grade.name());
                        }
                        writeId(buf, weakness.current());
                    }
                    buf.writeCollection(data.restores(), RaceOverwritePayloads::writeEdit);
                    buf.writeMap(data.trainings(), FriendlyByteBuf::writeResourceLocation, RaceOverwritePayloads::writeValues);
                    buf.writeMap(data.along(), FriendlyByteBuf::writeResourceLocation,
                            (out, powers) -> out.writeCollection(powers, FriendlyByteBuf::writeResourceLocation));
                    buf.writeCollection(data.standSlots(), (out, slot) -> writeStandTraining(buf, slot));
                }, buf -> {
                    var nonce = OverwriteWireCodecs.NONCE.decode(buf);
                    var target = OverwriteWireCodecs.TARGET_REF.decode(buf);
                    var current = buf.readResourceLocation();
                    var held = buf.readList(FriendlyByteBuf::readResourceLocation);
                    var destinations = buf.readList(FriendlyByteBuf::readResourceLocation);
                    var archives = buf.readList(in -> new RaceJobs.Archive(in.readResourceLocation(), readValues(in)));
                    var weaknesses = new java.util.ArrayList<RaceWeaknesses.Entry>();
                    for (int index = 0, count = buf.readVarInt(); index < count; index++) {
                        var id = buf.readResourceLocation();
                        var name = ComponentSerialization.STREAM_CODEC.decode(buf);
                        var grades = new java.util.ArrayList<EntityWeaknesses.Grade>();
                        for (int grade = 0, size = buf.readVarInt(); grade < size; grade++) {
                            grades.add(new EntityWeaknesses.Grade(buf.readResourceLocation(),
                                    ComponentSerialization.STREAM_CODEC.decode(buf)));
                        }
                        weaknesses.add(new RaceWeaknesses.Entry(id, name, List.copyOf(grades), readId(buf)));
                    }
                    var data = new RaceJobs.TargetData(current, held, destinations, archives, List.copyOf(weaknesses),
                            buf.readList(RaceOverwritePayloads::readEdit),
                            buf.readMap(FriendlyByteBuf::readResourceLocation, RaceOverwritePayloads::readValues),
                            buf.readMap(FriendlyByteBuf::readResourceLocation, in -> in.readList(FriendlyByteBuf::readResourceLocation)),
                            buf.readList(in -> readStandTraining(buf)));
                    return new Details(nonce, target, data);
                });

        @Override public Type<Details> type() { return TYPE; }
    }

    private static void writeStandTraining(RegistryFriendlyByteBuf buf, RaceJobs.StandTraining row) {
        buf.writeVarInt(row.slot());
        buf.writeResourceLocation(row.power());
        buf.writeVarInt(row.xp());
        buf.writeBoolean(row.resolve() != null);
        if (row.resolve() != null) {
            buf.writeVarInt(row.resolve().level());
            buf.writeDouble(row.resolve().gaugePercent());
        }
        buf.writeCollection(row.abilities(), (out, ability) -> {
            out.writeUtf(ability.ability(), 512);
            out.writeUtf(ability.trainingKey(), 512);
            out.writeDouble(ability.percent());
            out.writeBoolean(ability.writable());
            out.writeVarInt(ability.timeStopTicks());
        });
    }

    private static RaceJobs.StandTraining readStandTraining(RegistryFriendlyByteBuf buf) {
        int slot = buf.readVarInt();
        var power = buf.readResourceLocation();
        int xp = buf.readVarInt();
        var resolve = buf.readBoolean() ? new RaceJobs.ResolveTraining(buf.readVarInt(), buf.readDouble()) : null;
        var abilities = buf.readList(in -> new RaceJobs.AbilityTraining(
                in.readUtf(512), in.readUtf(512), in.readDouble(), in.readBoolean(), in.readVarInt()));
        return new RaceJobs.StandTraining(slot, power, xp, resolve, abilities);
    }

    private static void writeTarget(FriendlyByteBuf buf, SessionNonce nonce, TargetRef target) {
        OverwriteWireCodecs.NONCE.encode(buf, nonce);
        OverwriteWireCodecs.TARGET_REF.encode(buf, target);
    }

    private static void writeEdit(FriendlyByteBuf buf, RaceJobs.Edit edit) {
        switch (edit) {
            case RaceJobs.Train action -> {
                var order = action.order();
                buf.writeByte(0);
                buf.writeEnum(order.operation());
                writeId(buf, order.powerId());
                buf.writeVarInt(order.slot()).writeUtf(order.ability(), 512);
                writeValues(buf, order.values());
            }
            case RaceJobs.Swap action -> {
                var order = action.order();
                buf.writeByte(1);
                writeId(buf, order.expected());
                writeId(buf, order.destination());
                buf.writeBoolean(order.fullVampire()).writeByte(order.pillarStage());
                buf.writeEnum(order.mode()).writeBoolean(order.permanent()).writeBoolean(order.alone());
            }
            case RaceJobs.Suppress action -> {
                buf.writeByte(2);
                buf.writeResourceLocation(action.order().weakness()).writeResourceLocation(action.order().grade())
                        .writeBoolean(action.order().permanent());
            }
            case RaceJobs.RestoreTraining action -> {
                buf.writeByte(3);
                buf.writeEnum(action.operation());
            }
            case RaceJobs.RestoreRace ignored -> buf.writeByte(4);
            case RaceJobs.RestoreWeakness action -> {
                buf.writeByte(5);
                buf.writeResourceLocation(action.weakness());
            }
        }
    }

    private static RaceJobs.Edit readEdit(FriendlyByteBuf buf) {
        return switch (buf.readUnsignedByte()) {
            case 0 -> new RaceJobs.Train(new RaceOrder(buf.readEnum(RaceOrder.Operation.class), readId(buf),
                    buf.readVarInt(), buf.readUtf(512), readValues(buf)));
            case 1 -> new RaceJobs.Swap(new RaceChange.Order(readId(buf), readId(buf), buf.readBoolean(),
                    buf.readUnsignedByte(), buf.readEnum(PillarmanMode.class), buf.readBoolean(), buf.readBoolean()));
            case 2 -> new RaceJobs.Suppress(new RaceWeaknesses.Order(buf.readResourceLocation(), buf.readResourceLocation(),
                    buf.readBoolean()));
            case 3 -> new RaceJobs.RestoreTraining(buf.readEnum(RaceOrder.Operation.class));
            case 4 -> new RaceJobs.RestoreRace();
            case 5 -> new RaceJobs.RestoreWeakness(buf.readResourceLocation());
            default -> throw new DecoderException("Unknown race overwrite operation");
        };
    }

    private static void writeId(FriendlyByteBuf buf, @Nullable ResourceLocation id) {
        buf.writeOptional(Optional.ofNullable(id), FriendlyByteBuf::writeResourceLocation);
    }

    private static @Nullable ResourceLocation readId(FriendlyByteBuf buf) {
        return buf.readOptional(FriendlyByteBuf::readResourceLocation).orElse(null);
    }

    private static void writeValues(FriendlyByteBuf buf, Map<RaceOrder.Field, Double> values) {
        buf.writeByte(values.size());
        values.forEach((field, value) -> buf.writeEnum(field).writeDouble(value));
    }

    private static Map<RaceOrder.Field, Double> readValues(FriendlyByteBuf buf) {
        int count = buf.readUnsignedByte();
        if (count > RaceOrder.Field.values().length) throw new DecoderException("Too many race value fields");
        var values = new EnumMap<RaceOrder.Field, Double>(RaceOrder.Field.class);
        for (int index = 0; index < count; index++) {
            var field = buf.readEnum(RaceOrder.Field.class);
            double value = buf.readDouble();
            if (!Double.isFinite(value) || values.putIfAbsent(field, value) != null) {
                throw new DecoderException("Invalid race value field");
            }
        }
        return Map.copyOf(values);
    }
}
