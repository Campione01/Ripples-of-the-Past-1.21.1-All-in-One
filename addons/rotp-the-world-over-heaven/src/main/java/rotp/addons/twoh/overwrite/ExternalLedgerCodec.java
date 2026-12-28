package rotp.addons.twoh.overwrite;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import rotp.addons.twoh.overwrite.OverwriteStates.StateRecord;
import rotp.core.api.overwrite.OperationSchema.InputKind;
import rotp.core.api.overwrite.OperationSchema.Intent;
import rotp.core.api.overwrite.OperationSchema.Label;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WritePlan.Participant;
import rotp.core.api.overwrite.WriteRequest;

/** Server save format. No native plan, entity handle, client index or provider-specific decoding. */
final class ExternalLedgerCodec {
    private static final Codec<List<String>> ARGUMENTS = Codec.STRING.listOf();
    private static final Codec<List<UUID>> LAYERS = UUIDUtil.CODEC.listOf();

    private ExternalLedgerCodec() {}

    static CompoundTag save(ExternalLedgerRecord row) {
        var tag = new CompoundTag();
        tag.putUUID("id", row.id());
        tag.putUUID("author", row.author());
        tag.putString("author_name", row.authorName());
        tag.putString("operation", row.operation().toString());
        tag.putString("handler", row.handler().toString());
        tag.putString("intent", row.intent().name());
        tag.putLong("souls_paid", row.paid());
        tag.putString("label", row.label().key());
        tag.put("arguments", ARGUMENTS.encodeStart(NbtOps.INSTANCE, row.label().arguments()).getOrThrow());
        tag.put("target", subject(row.target()));
        tag.putLong("anchor", row.anchor().asLong());
        tag.put("effective", parameters(row.effective()));
        var parts = new ListTag();
        for (Participant part : row.participants()) {
            var entry = subject(part.subject());
            entry.putString("conflict", part.conflictKey().toString());
            entry.putString("generation", part.generation());
            part.durationTicks().ifPresent(value -> entry.putLong("duration", value));
            parts.add(entry);
        }
        tag.put("participants", parts);
        tag.putLong("created", row.created());
        row.expires().ifPresent(value -> tag.putLong("expires", value));
        row.session().ifPresent(id -> tag.putUUID("session", id));
        tag.putInt("receipt_version", row.receipt().version());
        tag.put("receipt", row.receipt().data());
        if (row.suspended() != null) {
            tag.put("suspended", StateRecord.CODEC.encodeStart(NbtOps.INSTANCE, row.suspended()).getOrThrow());
        }
        if (!row.covered().isEmpty()) {
            tag.put("covered", LAYERS.encodeStart(NbtOps.INSTANCE, List.copyOf(row.covered())).getOrThrow());
        }
        return tag;
    }

    static ExternalLedgerRecord load(CompoundTag tag) {
        var parts = new ArrayList<Participant>();
        for (Tag value : tag.getList("participants", Tag.TAG_COMPOUND)) {
            var part = (CompoundTag) value;
            parts.add(new Participant(subject(part), id(part, "conflict"), text(part, "generation"),
                    optionalLong(part, "duration")));
        }
        require(tag, "receipt", Tag.TAG_COMPOUND);
        require(tag, "created", Tag.TAG_LONG);
        require(tag, "souls_paid", Tag.TAG_LONG);
        require(tag, "anchor", Tag.TAG_LONG);
        var label = new Label(text(tag, "label"), ARGUMENTS.parse(NbtOps.INSTANCE, tag.get("arguments")).getOrThrow());
        var suspended = tag.contains("suspended")
                ? StateRecord.CODEC.parse(NbtOps.INSTANCE, tag.get("suspended")).getOrThrow() : null;
        Set<UUID> covered = tag.contains("covered")
                ? Set.copyOf(LAYERS.parse(NbtOps.INSTANCE, tag.get("covered")).getOrThrow()) : Set.of();
        return new ExternalLedgerRecord(tag.getUUID("id"), tag.getUUID("author"), text(tag, "author_name"),
                id(tag, "operation"), id(tag, "handler"), Intent.valueOf(text(tag, "intent")), tag.getLong("souls_paid"),
                label, subject(tag.getCompound("target")), BlockPos.of(tag.getLong("anchor")),
                parameters(tag.getCompound("effective")), parts, tag.getLong("created"), optionalLong(tag, "expires"),
                uuid(tag, "session"), new Receipt(tag.getInt("receipt_version"), tag.getCompound("receipt")),
                suspended, covered);
    }

    static CompoundTag parameters(WriteRequest.Parameters parameters) {
        var tag = new CompoundTag();
        tag.putDouble("magnitude", parameters.magnitude());
        tag.putString("option", parameters.option());
        tag.putString("shape", parameters.shape());
        tag.putBoolean("permanent", parameters.permanent());
        var inputs = new CompoundTag();
        parameters.inputs().forEach((key, input) -> {
            var value = new CompoundTag();
            value.putString("kind", input.kind().name());
            switch (input) {
                case WriteRequest.Amount amount -> value.putDouble("value", amount.value());
                case WriteRequest.Text text -> value.putString("value", text.value());
                case WriteRequest.Flag flag -> value.putBoolean("value", flag.value());
                case WriteRequest.Selection choice -> value.putString("value", choice.key());
                case WriteRequest.RegistryId id -> value.putString("value", id.id().toString());
                case WriteRequest.Related ref -> value.put("value", subject(ref.subject()));
            }
            inputs.put(key, value);
        });
        tag.put("inputs", inputs);
        return tag;
    }

    static WriteRequest.Parameters parameters(CompoundTag tag) {
        require(tag, "magnitude", Tag.TAG_DOUBLE);
        require(tag, "permanent", Tag.TAG_BYTE);
        require(tag, "inputs", Tag.TAG_COMPOUND);
        var inputs = new HashMap<String, WriteRequest.Input>();
        var values = tag.getCompound("inputs");
        for (String key : values.getAllKeys()) {
            var data = values.getCompound(key);
            WriteRequest.Input input = switch (InputKind.valueOf(text(data, "kind"))) {
                case NUMBER -> {
                    require(data, "value", Tag.TAG_DOUBLE);
                    yield new WriteRequest.Amount(data.getDouble("value"));
                }
                case TEXT -> new WriteRequest.Text(text(data, "value"));
                case FLAG -> {
                    require(data, "value", Tag.TAG_BYTE);
                    yield new WriteRequest.Flag(data.getBoolean("value"));
                }
                case CHOICE -> new WriteRequest.Selection(text(data, "value"));
                case REGISTRY_ID -> new WriteRequest.RegistryId(id(data, "value"));
                case SUBJECT -> new WriteRequest.Related(subject(data.getCompound("value")));
            };
            inputs.put(key, input);
        }
        return new WriteRequest.Parameters(tag.getDouble("magnitude"), text(tag, "option"), text(tag, "shape"),
                tag.getBoolean("permanent"), inputs);
    }

    private static CompoundTag subject(SubjectRef subject) {
        var tag = new CompoundTag();
        tag.putString("kind", subject.kind().name());
        tag.putString("dimension", subject.dimension().toString());
        switch (subject) {
            case SubjectRef.Entity entity -> tag.putUUID("entity", entity.entityId());
            case SubjectRef.Stand stand -> {
                tag.putUUID("user", stand.userId());
                tag.putString("stand", stand.standId().toString());
                stand.slot().ifPresent(slot -> tag.putInt("slot", slot));
                stand.manifestation().ifPresent(id -> tag.putUUID("manifestation", id));
                stand.action().ifPresent(id -> tag.putUUID("action", id));
            }
            case SubjectRef.Item item -> {
                tag.putUUID("holder", item.holder());
                tag.putString("location", item.location());
                tag.putString("item", item.itemId().toString());
                item.nativeId().ifPresent(id -> tag.putUUID("native_id", id));
            }
            case SubjectRef.Area area -> {
                tag.putLong("origin", area.origin().asLong());
                area.field().ifPresent(id -> tag.putString("field", id.toString()));
            }
        }
        return tag;
    }

    private static SubjectRef subject(CompoundTag tag) {
        var kind = SubjectRef.Kind.valueOf(text(tag, "kind"));
        var dimension = id(tag, "dimension");
        if (tag.contains("entity")) return new SubjectRef.Entity(kind, dimension, tag.getUUID("entity"));
        return switch (kind) {
            case STAND -> new SubjectRef.Stand(dimension, tag.getUUID("user"), id(tag, "stand"),
                    tag.contains("slot") ? OptionalInt.of(tag.getInt("slot")) : OptionalInt.empty(),
                    uuid(tag, "manifestation"), uuid(tag, "action"));
            case HELD_ITEM, ITEM_ENTITY -> new SubjectRef.Item(kind, dimension, tag.getUUID("holder"),
                    text(tag, "location"), id(tag, "item"), uuid(tag, "native_id"));
            case AREA -> {
                require(tag, "origin", Tag.TAG_LONG);
                yield new SubjectRef.Area(dimension, BlockPos.of(tag.getLong("origin")),
                        tag.contains("field") ? Optional.of(id(tag, "field")) : Optional.empty());
            }
            default -> throw new IllegalArgumentException("Missing entity identity");
        };
    }

    private static void require(CompoundTag tag, String key, int type) {
        if (!tag.contains(key, type)) throw new IllegalArgumentException("Invalid overwrite field " + key);
    }

    private static String text(CompoundTag tag, String key) {
        require(tag, key, Tag.TAG_STRING);
        return tag.getString(key);
    }

    private static ResourceLocation id(CompoundTag tag, String key) {
        ResourceLocation id = ResourceLocation.tryParse(text(tag, key));
        if (id == null) throw new IllegalArgumentException("Invalid resource ID for " + key);
        return id;
    }

    private static OptionalLong optionalLong(CompoundTag tag, String key) {
        if (!tag.contains(key)) return OptionalLong.empty();
        require(tag, key, Tag.TAG_LONG);
        return OptionalLong.of(tag.getLong(key));
    }

    private static Optional<UUID> uuid(CompoundTag tag, String key) {
        return tag.contains(key) ? Optional.of(tag.getUUID(key)) : Optional.empty();
    }
}
