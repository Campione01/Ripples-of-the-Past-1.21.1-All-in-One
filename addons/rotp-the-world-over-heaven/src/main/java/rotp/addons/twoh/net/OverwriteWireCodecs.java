package rotp.addons.twoh.net;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;

import io.netty.handler.codec.DecoderException;
import io.netty.handler.codec.EncoderException;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.net.OverwriteWire.*;
import rotp.addons.twoh.net.OverwriteWire.Process;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Facts;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Rules;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Target;
import rotp.addons.twoh.overwrite.conversion.FormAnswers;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Handler;
import rotp.addons.twoh.worldrules.WorldRuleViews.PriceDefinition;
import rotp.addons.twoh.worldrules.WorldRuleViews.PricingSettings;
import rotp.addons.twoh.worldrules.WorldRuleViews.WorldEffect;
import rotp.addons.twoh.worldrules.WorldRuleViews.ZoneRestore;
import rotp.core.api.stand.WorldEffects;

final class OverwriteWireCodecs {
    static final int MAX_DEFINITIONS = 4_096;
    static final int MAX_STATES = 4_096;
    static final int MAX_REGISTRY_VALUES = 131_072;
    private static final int MAX_EFFECT_CHOICES = 256;
    private static final int MAX_JSON_LENGTH = 32_767;
    private static final int MAX_RULE_AVAILABILITY = 4_096;
    private static final int MAX_TEXT_LENGTH = 512;
    private static final int MAX_RULE_TRANSLATION_KEY_LENGTH = MAX_TEXT_LENGTH + "overwrite.rotp_twoh.rule..desc".length();

    static final StreamCodec<FriendlyByteBuf, Integer> INT =
            StreamCodec.of(FriendlyByteBuf::writeVarInt, FriendlyByteBuf::readVarInt);
    static final StreamCodec<FriendlyByteBuf, Long> LONG =
            StreamCodec.of(FriendlyByteBuf::writeVarLong, FriendlyByteBuf::readVarLong);
    static final StreamCodec<FriendlyByteBuf, Boolean> BOOL =
            StreamCodec.of(FriendlyByteBuf::writeBoolean, FriendlyByteBuf::readBoolean);
    static final StreamCodec<FriendlyByteBuf, Double> NUMBER =
            StreamCodec.of(OverwriteWireCodecs::writeFinite, OverwriteWireCodecs::readFinite);
    static final StreamCodec<FriendlyByteBuf, String> TEXT =
            StreamCodec.of((buf, value) -> buf.writeUtf(value, MAX_TEXT_LENGTH), buf -> buf.readUtf(MAX_TEXT_LENGTH));
    private static final StreamCodec<FriendlyByteBuf, String> RULE_TRANSLATION_KEY = StreamCodec.of(
            (buf, value) -> buf.writeUtf(value, MAX_RULE_TRANSLATION_KEY_LENGTH),
            buf -> buf.readUtf(MAX_RULE_TRANSLATION_KEY_LENGTH));
    static final StreamCodec<FriendlyByteBuf, ResourceLocation> ID =
            StreamCodec.of((buf, value) -> TEXT.encode(buf, value.toString()),
                    buf -> ResourceLocation.parse(TEXT.decode(buf)));
    static final StreamCodec<FriendlyByteBuf, BlockPos> POS =
            StreamCodec.of((buf, value) -> buf.writeBlockPos(value), buf -> buf.readBlockPos());
    static final StreamCodec<FriendlyByteBuf, Vec3> VECTOR = StreamCodec.of(
            (buf, value) -> {
                writeFinite(buf, value.x);
                writeFinite(buf, value.y);
                writeFinite(buf, value.z);
            },
            buf -> new Vec3(readFinite(buf), readFinite(buf), readFinite(buf)));
    private static final StreamCodec<FriendlyByteBuf, JsonObject> JSON =
            StreamCodec.of((buf, value) -> buf.writeUtf(value.toString(), MAX_JSON_LENGTH),
                    buf -> JsonParser.parseString(buf.readUtf(MAX_JSON_LENGTH)).getAsJsonObject());

    private static final StreamCodec<FriendlyByteBuf, Component> DISPLAY_NAME =
            StreamCodec.of(OverwriteWireCodecs::writeDisplayName, buf -> {
                boolean structured = BOOL.decode(buf);
                String value = TEXT.decode(buf);
                return structured ? ComponentSerialization.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(value))
                        .getOrThrow(DecoderException::new) : Component.literal(value);
            });

    static final StreamCodec<FriendlyByteBuf, SessionNonce> NONCE = StreamCodec.of(
            (buf, value) -> {
                buf.writeLong(value.high());
                buf.writeLong(value.low());
            },
            buf -> new SessionNonce(buf.readLong(), buf.readLong()));

    static final StreamCodec<FriendlyByteBuf, HoldKey> HOLD_KEY = StreamCodec.composite(
            enumCodec(HoldDomain.class), HoldKey::domain,
            ID, HoldKey::id,
            HoldKey::new);

    static final StreamCodec<FriendlyByteBuf, OverwriteOperationDefinition> DEFINITION = StreamCodec.of(
            (buf, value) -> {
                ID.encode(buf, value.id());
                JSON.encode(buf, value.toJson());
            },
            buf -> OverwriteOperationDefinition.fromJson(ID.decode(buf), JSON.decode(buf)));

    private OverwriteWireCodecs() {}

    static <T extends Enum<T>> StreamCodec<FriendlyByteBuf, T> enumCodec(Class<T> type) {
        T[] values = type.getEnumConstants();
        return StreamCodec.of((buf, value) -> buf.writeVarInt(value.ordinal()), buf -> {
            int ordinal = buf.readVarInt();
            if (ordinal < 0 || ordinal >= values.length) {
                throw new DecoderException("Invalid " + type.getSimpleName() + " ordinal " + ordinal);
            }
            return values[ordinal];
        });
    }

    static <T> StreamCodec<FriendlyByteBuf, T> nullable(StreamCodec<FriendlyByteBuf, T> element) {
        return StreamCodec.of((buf, value) -> {
            buf.writeBoolean(value != null);
            if (value != null) {
                element.encode(buf, value);
            }
        }, buf -> buf.readBoolean() ? element.decode(buf) : null);
    }

    /** Logical S2C rows, bounded on the wire by the enclosing page size.
     * Every entry writes at least one byte. Check that floor before allocating or decoding.
     */
    static <T> StreamCodec<FriendlyByteBuf, List<T>> pagedList(StreamCodec<FriendlyByteBuf, T> element) {
        return StreamCodec.of((buf, values) -> {
            buf.writeVarInt(values.size());
            for (T value : values) element.encode(buf, value);
        }, buf -> {
            int size = buf.readVarInt();
            if (size < 0 || size > buf.readableBytes()) {
                throw new DecoderException("Invalid paged overwrite list size " + size);
            }
            List<T> values = new ArrayList<>(Math.min(64, size));
            for (int i = 0; i < size; i++) values.add(element.decode(buf));
            return List.copyOf(values);
        });
    }

    static <T> StreamCodec<FriendlyByteBuf, List<T>> list(StreamCodec<FriendlyByteBuf, T> element, int max) {
        return StreamCodec.of((buf, values) -> {
            if (values.size() > max) {
                throw new EncoderException("Overwrite list exceeds " + max + " entries");
            }
            buf.writeVarInt(values.size());
            for (T value : values) {
                element.encode(buf, value);
            }
        }, buf -> {
            int size = buf.readVarInt();
            if (size < 0 || size > max) {
                throw new DecoderException("Invalid overwrite list size " + size + " (max " + max + ")");
            }
            List<T> values = new ArrayList<>(size);
            for (int index = 0; index < size; index++) {
                values.add(element.decode(buf));
            }
            return List.copyOf(values);
        });
    }

    private static <T> StreamCodec<FriendlyByteBuf, Set<T>> set(StreamCodec<FriendlyByteBuf, T> element, int max) {
        var codec = list(element, max);
        return StreamCodec.of((buf, values) -> codec.encode(buf, List.copyOf(values)),
                buf -> Set.copyOf(codec.decode(buf)));
    }

    private static void writeFinite(FriendlyByteBuf buf, double value) {
        if (!Double.isFinite(value)) {
            throw new EncoderException("Expected finite overwrite number");
        }
        buf.writeDouble(value);
    }

    private static double readFinite(FriendlyByteBuf buf) {
        double value = buf.readDouble();
        if (!Double.isFinite(value)) {
            throw new DecoderException("Expected finite overwrite number");
        }
        return value;
    }

    static final StreamCodec<FriendlyByteBuf, TargetRef> TARGET_REF = StreamCodec.composite(
            enumCodec(TargetKind.class), TargetRef::kind,
            INT, TargetRef::row,
            TargetRef::new);

    static final StreamCodec<FriendlyByteBuf, ResultRef> RESULT_REF = StreamCodec.composite(
            enumCodec(FormKind.class), ResultRef::kind,
            INT, ResultRef::registryIndex,
            INT, ResultRef::count,
            FormAnswers.STREAM_CODEC, ResultRef::answers,
            ResultRef::new);

    static final StreamCodec<FriendlyByteBuf, Operation> OPERATION = operationCodec();

    private static StreamCodec<FriendlyByteBuf, Operation> operationCodec() {
        var targetModeCodec = enumCodec(TargetMode.class);
        var resultCodec = nullable(RESULT_REF);
        return StreamCodec.of((buf, value) -> {
            INT.encode(buf, value.operationIndex());
            targetModeCodec.encode(buf, value.targetMode());
            NUMBER.encode(buf, value.magnitude());
            INT.encode(buf, value.shapeIndex());
            INT.encode(buf, value.optionIndex());
            BOOL.encode(buf, value.permanent());
            resultCodec.encode(buf, value.result());
            INT.encode(buf, value.recordIndex());
            POSITION_INPUT.encode(buf, value.positionInput());
            INT.encode(buf, value.secondMarkRow());
            OverwriteInputCodecs.INPUTS.encode(buf, value.inputs());
            OverwriteInputCodecs.OPTIONAL_UUID.encode(buf, value.quoteId());
        }, buf -> new Operation(INT.decode(buf), targetModeCodec.decode(buf), NUMBER.decode(buf),
                INT.decode(buf), INT.decode(buf), BOOL.decode(buf), resultCodec.decode(buf), INT.decode(buf),
                POSITION_INPUT.decode(buf), INT.decode(buf), OverwriteInputCodecs.INPUTS.decode(buf),
                OverwriteInputCodecs.OPTIONAL_UUID.decode(buf)));
    }

    private static final StreamCodec<FriendlyByteBuf, rotp.addons.twoh.overwrite.position.PositionInput> POSITION_INPUT =
            StreamCodec.of(OverwriteWireCodecs::encodePositionInput, OverwriteWireCodecs::decodePositionInput);

    private static void encodePositionInput(FriendlyByteBuf buf,
            rotp.addons.twoh.overwrite.position.PositionInput input) {
        switch (input) {
            case null -> buf.writeByte(0);
            case rotp.addons.twoh.overwrite.position.PositionInput.Default ignored -> buf.writeByte(0);
            case rotp.addons.twoh.overwrite.position.PositionInput.Crosshair ignored -> buf.writeByte(1);
            case rotp.addons.twoh.overwrite.position.PositionInput.Coordinates coordinates -> {
                buf.writeByte(2);
                buf.writeResourceLocation(coordinates.dimension());
                buf.writeVec3(coordinates.position());
            }
            case rotp.addons.twoh.overwrite.position.PositionInput.ReturnPoint point -> {
                buf.writeByte(3);
                buf.writeVarInt(point.slot());
                buf.writeBoolean(point.save());
            }
            case rotp.addons.twoh.overwrite.position.PositionInput.Throw thrown -> {
                buf.writeByte(4);
                buf.writeVec3(thrown.direction());
            }
        }
    }

    private static rotp.addons.twoh.overwrite.position.PositionInput decodePositionInput(FriendlyByteBuf buf) {
        return switch (buf.readUnsignedByte()) {
            case 0 -> null;
            case 1 -> rotp.addons.twoh.overwrite.position.PositionInput.Crosshair.INSTANCE;
            case 2 -> new rotp.addons.twoh.overwrite.position.PositionInput.Coordinates(
                    buf.readResourceLocation(), buf.readVec3());
            case 3 -> new rotp.addons.twoh.overwrite.position.PositionInput.ReturnPoint(buf.readVarInt(), buf.readBoolean());
            case 4 -> new rotp.addons.twoh.overwrite.position.PositionInput.Throw(buf.readVec3());
            default -> throw new io.netty.handler.codec.DecoderException("Unknown overwrite position input");
        };
    }

    static final StreamCodec<FriendlyByteBuf, Facts> AVAILABILITY_FACTS = availabilityFactsCodec();

    private static StreamCodec<FriendlyByteBuf, Facts> availabilityFactsCodec() {
        var targetCodec = enumCodec(Target.class);
        var statusCodec = enumCodec(Code.class);
        var targetStateOperationsCodec = set(ID, MAX_STATES);
        var authoredStateOperationsCodec = set(ID, MAX_STATES);
        return StreamCodec.of((buf, value) -> {
            targetCodec.encode(buf, value.target());
            BOOL.encode(buf, value.standUser());
            BOOL.encode(buf, value.boss());
            BOOL.encode(buf, value.hostilePlayerAllowed());
            statusCodec.encode(buf, value.status());
            BOOL.encode(buf, value.targetStateLimitReached());
            BOOL.encode(buf, value.authorStateLimitReached());
            targetStateOperationsCodec.encode(buf, value.targetStateOperations());
            authoredStateOperationsCodec.encode(buf, value.authoredStateOperations());
        }, buf -> new Facts(targetCodec.decode(buf), BOOL.decode(buf), BOOL.decode(buf), BOOL.decode(buf),
                statusCodec.decode(buf), BOOL.decode(buf), BOOL.decode(buf),
                targetStateOperationsCodec.decode(buf), authoredStateOperationsCodec.decode(buf)));
    }

    static final StreamCodec<FriendlyByteBuf, Rules> RULES = rulesCodec();

    private static StreamCodec<FriendlyByteBuf, Rules> rulesCodec() {
        var disabledOperationsCodec = set(TEXT, MAX_DEFINITIONS);
        var disabledOperationsOnPlayersCodec = set(TEXT, MAX_DEFINITIONS);
        return StreamCodec.of((buf, value) -> {
            BOOL.encode(buf, value.enabled());
            disabledOperationsCodec.encode(buf, value.disabledOperations());
            disabledOperationsOnPlayersCodec.encode(buf, value.disabledOperationsOnPlayers());
            BOOL.encode(buf, value.overwriteHostileOnPlayers());
            BOOL.encode(buf, value.allowPlayerErase());
            BOOL.encode(buf, value.allowBossErase());
            BOOL.encode(buf, value.allowBossCommands());
            BOOL.encode(buf, value.allowBossAllies());
            BOOL.encode(buf, value.allowBossRevive());
            BOOL.encode(buf, value.allowBlockOverwrite());
            BOOL.encode(buf, value.allowItemOverwrite());
            BOOL.encode(buf, value.allowProjectileOverwrite());
            BOOL.encode(buf, value.allowFormChange());
            BOOL.encode(buf, value.allowEnchantOverwrite());
            INT.encode(buf, value.enchantOverwriteMaxLevel());
            INT.encode(buf, value.formMaxSeconds());
        }, buf -> new Rules(BOOL.decode(buf), disabledOperationsCodec.decode(buf),
                disabledOperationsOnPlayersCodec.decode(buf), BOOL.decode(buf), BOOL.decode(buf),
                BOOL.decode(buf), BOOL.decode(buf), BOOL.decode(buf), BOOL.decode(buf), BOOL.decode(buf),
                BOOL.decode(buf), BOOL.decode(buf), BOOL.decode(buf), BOOL.decode(buf), INT.decode(buf), INT.decode(buf)));
    }

    static final StreamCodec<FriendlyByteBuf, TargetFacts> FACTS = StreamCodec.composite(
            AVAILABILITY_FACTS, TargetFacts::availability,
            BOOL, TargetFacts::player,
            BOOL, TargetFacts::humanoid,
            BOOL, TargetFacts::monster,
            NUMBER, TargetFacts::kindMassFactor,
            BOOL, TargetFacts::insideOwnRealm,
            TargetFacts::new);

    static final StreamCodec<FriendlyByteBuf, Effect> EFFECT = StreamCodec.composite(
            ID, Effect::id,
            INT, Effect::amplifier,
            Effect::new);

    private static final StreamCodec<FriendlyByteBuf, Component> THING = nullable(DISPLAY_NAME);

    static final StreamCodec<FriendlyByteBuf, StateRow> STATE = StreamCodec.of((buf, row) -> {
        INT.encode(buf, row.index());
        ID.encode(buf, row.operation());
        OPERATION.encode(buf, row.parameters());
        TEXT.encode(buf, row.authorName());
        LONG.encode(buf, row.restorePrice());
        BOOL.encode(buf, row.realmBound());
        LONG.encode(buf, row.expiresGameTime());
        THING.encode(buf, row.thing());
        THING.encode(buf, row.former());
    }, buf -> new StateRow(INT.decode(buf), ID.decode(buf), OPERATION.decode(buf), TEXT.decode(buf),
            LONG.decode(buf), BOOL.decode(buf), LONG.decode(buf), THING.decode(buf), THING.decode(buf)));

    private static final StreamCodec<FriendlyByteBuf, Somebody> SOMEBODY = nullable(StreamCodec.composite(
            OverwriteInputCodecs.UUID_CODEC, Somebody::id, DISPLAY_NAME, Somebody::name, Somebody::new));
    private static final StreamCodec<FriendlyByteBuf, Relations> RELATIONS = nullable(StreamCodec.of((buf, value) -> {
        SOMEBODY.encode(buf, value.master());
        SOMEBODY.encode(buf, value.foe());
        BOOL.encode(buf, value.canFight());
    }, buf -> new Relations(SOMEBODY.decode(buf), SOMEBODY.decode(buf), BOOL.decode(buf))));

    static final StreamCodec<FriendlyByteBuf, LivingSnapshot> LIVING = livingCodec();

    private static StreamCodec<FriendlyByteBuf, LivingSnapshot> livingCodec() {
        var effectsCodec = pagedList(EFFECT);
        var standNameCodec = nullable(TEXT);
        var ownerNameCodec = nullable(TEXT);
        var statesCodec = pagedList(STATE);
        var standTypeIdCodec = nullable(ID);
        var sealableCodec = pagedList(ID);
        return StreamCodec.of((buf, value) -> {
            DISPLAY_NAME.encode(buf, value.name());
            ID.encode(buf, value.type());
            NUMBER.encode(buf, value.health());
            NUMBER.encode(buf, value.maxHealth());
            NUMBER.encode(buf, value.armor());
            NUMBER.encode(buf, value.attack());
            NUMBER.encode(buf, value.speed());
            effectsCodec.encode(buf, value.effects());
            standNameCodec.encode(buf, value.standName());
            ownerNameCodec.encode(buf, value.ownerName());
            statesCodec.encode(buf, value.states());
            LONG.encode(buf, value.soulValue());
            standTypeIdCodec.encode(buf, value.standTypeId());
            sealableCodec.encode(buf, value.sealableAbilities());
            RELATIONS.encode(buf, value.relations());
            NUMBER.encode(buf, value.absorption());
        }, buf -> new LivingSnapshot(DISPLAY_NAME.decode(buf), ID.decode(buf), NUMBER.decode(buf), NUMBER.decode(buf),
                NUMBER.decode(buf), NUMBER.decode(buf), NUMBER.decode(buf), effectsCodec.decode(buf),
                standNameCodec.decode(buf), ownerNameCodec.decode(buf), statesCodec.decode(buf),
                LONG.decode(buf), standTypeIdCodec.decode(buf), sealableCodec.decode(buf), RELATIONS.decode(buf),
                NUMBER.decode(buf)));
    }

    private static final StreamCodec<FriendlyByteBuf, Code> RESTORE_STATUS = enumCodec(Code.class);
    static final StreamCodec<FriendlyByteBuf, MarkRow> MARK_ROW = markRowCodec();

    private static StreamCodec<FriendlyByteBuf, MarkRow> markRowCodec() {
        var pendingCodec = nullable(OPERATION);
        var traceDimensionCodec = nullable(ID);
        return StreamCodec.of((buf, value) -> {
            INT.encode(buf, value.row());
            INT.encode(buf, value.entityId());
            NUMBER.encode(buf, value.distance());
            VECTOR.encode(buf, value.direction());
            FACTS.encode(buf, value.facts());
            LIVING.encode(buf, value.snapshot());
            pendingCodec.encode(buf, value.pending());
            BOOL.encode(buf, value.favorite());
            traceDimensionCodec.encode(buf, value.traceDimension().orElse(null));
            if (value.traceDimension().isPresent()) {
                INT.encode(buf, value.traceSeconds());
                LONG.encode(buf, value.summonPrice());
            }
            BOOL.encode(buf, value.erased());
            RESTORE_STATUS.encode(buf, value.restoreStatus());
            BOOL.encode(buf, value.held());
        }, buf -> {
            int row = INT.decode(buf);
            int entityId = INT.decode(buf);
            double distance = NUMBER.decode(buf);
            Vec3 direction = VECTOR.decode(buf);
            var facts = FACTS.decode(buf);
            var snapshot = LIVING.decode(buf);
            var pending = pendingCodec.decode(buf);
            boolean favorite = BOOL.decode(buf);
            var dimension = traceDimensionCodec.decode(buf);
            int seconds = dimension == null ? 0 : INT.decode(buf);
            long price = dimension == null ? -1 : LONG.decode(buf);
            return new MarkRow(row, entityId, distance, direction, facts, snapshot, pending, favorite,
                    Optional.ofNullable(dimension), seconds, price, BOOL.decode(buf), RESTORE_STATUS.decode(buf),
                    BOOL.decode(buf));
        });
    }

    static final StreamCodec<FriendlyByteBuf, StandRow> STAND_ROW = standRowCodec();

    private static StreamCodec<FriendlyByteBuf, StandRow> standRowCodec() {
        var assignmentCodec = nullable(OPERATION);
        var statesCodec = pagedList(STATE);
        return StreamCodec.of((buf, value) -> {
            INT.encode(buf, value.row());
            INT.encode(buf, value.standEntityId());
            ID.encode(buf, value.standId());
            DISPLAY_NAME.encode(buf, value.standName());
            DISPLAY_NAME.encode(buf, value.userName());
            INT.encode(buf, value.resolveLevel());
            INT.encode(buf, value.maxResolveLevel());
            BOOL.encode(buf, value.summoned());
            assignmentCodec.encode(buf, value.assignment());
            statesCodec.encode(buf, value.states());
            LONG.encode(buf, value.markExpiresAt());
            BOOL.encode(buf, value.held());
        }, buf -> new StandRow(INT.decode(buf), INT.decode(buf), ID.decode(buf), DISPLAY_NAME.decode(buf),
                DISPLAY_NAME.decode(buf), INT.decode(buf), INT.decode(buf), BOOL.decode(buf),
                assignmentCodec.decode(buf), statesCodec.decode(buf), LONG.decode(buf), BOOL.decode(buf)));
    }

    static final StreamCodec<FriendlyByteBuf, DeadSnapshot> DEAD_SNAPSHOT = StreamCodec.composite(
            NUMBER, DeadSnapshot::health,
            NUMBER, DeadSnapshot::maxHealth,
            pagedList(EFFECT), DeadSnapshot::effects,
            nullable(TEXT), DeadSnapshot::ownerName,
            nullable(TEXT), DeadSnapshot::standName,
            DeadSnapshot::new);

    static final StreamCodec<FriendlyByteBuf, DeadRow> DEAD_ROW = deadRowCodec();

    private static StreamCodec<FriendlyByteBuf, DeadRow> deadRowCodec() {
        var categoryCodec = enumCodec(DeadCategory.class);
        var statusCodec = enumCodec(Code.class);
        var pendingCodec = nullable(OPERATION);
        return StreamCodec.of((buf, value) -> {
            INT.encode(buf, value.row());
            DISPLAY_NAME.encode(buf, value.name());
            ID.encode(buf, value.type());
            categoryCodec.encode(buf, value.category());
            LONG.encode(buf, value.secondsAgo());
            LONG.encode(buf, value.deathGameTime());
            ID.encode(buf, value.deathDimension());
            POS.encode(buf, value.deathPosition());
            DEAD_SNAPSHOT.encode(buf, value.snapshot());
            LONG.encode(buf, value.revivePrice());
            statusCodec.encode(buf, value.status());
            pendingCodec.encode(buf, value.pending());
        }, buf -> new DeadRow(INT.decode(buf), DISPLAY_NAME.decode(buf), ID.decode(buf), categoryCodec.decode(buf),
                LONG.decode(buf), LONG.decode(buf), ID.decode(buf), POS.decode(buf),
                DEAD_SNAPSHOT.decode(buf), LONG.decode(buf), statusCodec.decode(buf), pendingCodec.decode(buf)));
    }

    static final StreamCodec<FriendlyByteBuf, RegisteredRow> REGISTERED_ROW = StreamCodec.composite(
            INT, RegisteredRow::row,
            DISPLAY_NAME, RegisteredRow::name,
            ID, RegisteredRow::type,
            enumCodec(RegistrationState.class), RegisteredRow::state,
            BOOL, RegisteredRow::revivable,
            INT, RegisteredRow::deadRow,
            RegisteredRow::new);

    static final StreamCodec<FriendlyByteBuf, RestorableRow> RESTORABLE_ROW = StreamCodec.of((buf, row) -> {
        INT.encode(buf, row.row());
        DISPLAY_NAME.encode(buf, row.name());
        ID.encode(buf, row.type());
        ID.encode(buf, row.dimension());
        POS.encode(buf, row.position());
        LONG.encode(buf, row.restorePrice());
        RESTORE_STATUS.encode(buf, row.status());
    }, buf -> new RestorableRow(INT.decode(buf), DISPLAY_NAME.decode(buf), ID.decode(buf), ID.decode(buf),
            POS.decode(buf), LONG.decode(buf), RESTORE_STATUS.decode(buf)));

    static final StreamCodec<FriendlyByteBuf, SelfRow> SELF_ROW = StreamCodec.composite(
            FACTS, SelfRow::facts,
            LIVING, SelfRow::snapshot,
            nullable(OPERATION), SelfRow::pending,
            BOOL, SelfRow::ascended,
            SelfRow::new);

    static final StreamCodec<FriendlyByteBuf, Enchantment> ENCHANTMENT = StreamCodec.composite(
            ID, Enchantment::id,
            INT, Enchantment::level,
            Enchantment::new);

    private static final StreamCodec<FriendlyByteBuf, EffectChoice> EFFECT_CHOICE = StreamCodec.composite(
            ID, EffectChoice::effect,
            INT, EffectChoice::level,
            EffectChoice::new);
    private static final StreamCodec<FriendlyByteBuf, List<EffectChoice>> EFFECT_CHOICES =
            list(EFFECT_CHOICE, MAX_EFFECT_CHOICES);

    static final StreamCodec<FriendlyByteBuf, ItemEdit> ITEM_EDIT = StreamCodec.of((buf, edit) -> {
        TEXT.encode(buf, edit.mode());
        EFFECT_CHOICES.encode(buf, edit.effects());
        INT.encode(buf, edit.ticks());
        BOOL.encode(buf, edit.permanent());
        BOOL.encode(buf, edit.removeGrant());
        INT.encode(buf, edit.extraDurability());
        BOOL.encode(buf, edit.unbreakable());
        BOOL.encode(buf, edit.neverConsumed());
    }, buf -> new ItemEdit(TEXT.decode(buf), EFFECT_CHOICES.decode(buf), INT.decode(buf),
            BOOL.decode(buf), BOOL.decode(buf), INT.decode(buf), BOOL.decode(buf), BOOL.decode(buf)));

    private static final StreamCodec<FriendlyByteBuf, Grant> OPTIONAL_GRANT = nullable(StreamCodec.composite(
            EFFECT_CHOICES, Grant::effects,
            INT, Grant::ticks,
            INT, Grant::remainingTicks,
            Grant::new));
    private static final StreamCodec<FriendlyByteBuf, List<String>> NEVER_USES = list(TEXT, 4);

    private static final StreamCodec<FriendlyByteBuf, ItemProps> ITEM_PROPS = StreamCodec.of((buf, props) -> {
        OPTIONAL_GRANT.encode(buf, props.aura());
        OPTIONAL_GRANT.encode(buf, props.meal());
        LONG.encode(buf, props.mealPaid());
        INT.encode(buf, props.originalMax());
        INT.encode(buf, props.extraDurability());
        BOOL.encode(buf, props.unbreakable());
        LONG.encode(buf, props.unbreakablePrice());
        BOOL.encode(buf, props.neverConsumed());
        NEVER_USES.encode(buf, props.neverUses());
        LONG.encode(buf, props.neverConsumedBase());
    }, buf -> new ItemProps(OPTIONAL_GRANT.decode(buf), OPTIONAL_GRANT.decode(buf), LONG.decode(buf),
            INT.decode(buf), INT.decode(buf), BOOL.decode(buf), LONG.decode(buf), BOOL.decode(buf),
            NEVER_USES.decode(buf), LONG.decode(buf)));

    private static final StreamCodec<FriendlyByteBuf, EffectRule> EFFECT_RULE = StreamCodec.composite(
            ID, EffectRule::effect,
            INT, EffectRule::maxLevel,
            NUMBER, EffectRule::weight,
            EffectRule::new);
    private static final StreamCodec<FriendlyByteBuf, List<EffectRule>> EFFECT_RULES = list(EFFECT_RULE, MAX_DEFINITIONS);
    static final StreamCodec<FriendlyByteBuf, ItemRules> ITEM_RULES = StreamCodec.composite(
            EFFECT_RULES, ItemRules::aura,
            EFFECT_RULES, ItemRules::meal,
            INT, ItemRules::maxSeconds,
            INT, ItemRules::maxPerItem,
            NUMBER, ItemRules::permanentFactor,
            INT, ItemRules::durabilityFactor,
            ItemRules::new);

    static final StreamCodec<FriendlyByteBuf, ItemSnapshot> ITEM = itemCodec();

    private static StreamCodec<FriendlyByteBuf, ItemSnapshot> itemCodec() {
        var enchantmentsCodec = pagedList(ENCHANTMENT);
        var pendingCodec = nullable(OPERATION);
        var props = nullable(ITEM_PROPS);
        return StreamCodec.of((buf, value) -> {
            DISPLAY_NAME.encode(buf, value.name());
            ID.encode(buf, value.type());
            INT.encode(buf, value.count());
            INT.encode(buf, value.damage());
            INT.encode(buf, value.maxDamage());
            TEXT.encode(buf, value.rarity());
            enchantmentsCodec.encode(buf, value.enchantments());
            NUMBER.encode(buf, value.scarcity());
            pendingCodec.encode(buf, value.pending());
            props.encode(buf, value.props());
            ItemPicture.STREAM_CODEC.encode(buf, value.picture());
        }, buf -> new ItemSnapshot(DISPLAY_NAME.decode(buf), ID.decode(buf), INT.decode(buf), INT.decode(buf),
                INT.decode(buf), TEXT.decode(buf), enchantmentsCodec.decode(buf), NUMBER.decode(buf),
                pendingCodec.decode(buf), props.decode(buf), ItemPicture.STREAM_CODEC.decode(buf)));
    }

    static final StreamCodec<FriendlyByteBuf, ObjectSnapshot> OBJECT = objectCodec();

    private static StreamCodec<FriendlyByteBuf, ObjectSnapshot> objectCodec() {
        var statesCodec = pagedList(STATE);
        var itemCodec = nullable(ITEM);
        return StreamCodec.of((buf, value) -> {
            ID.encode(buf, value.type());
            NUMBER.encode(buf, value.destroySpeed());
            NUMBER.encode(buf, value.explosionResistance());
            NUMBER.encode(buf, value.scarcity());
            BOOL.encode(buf, value.hasBlockEntity());
            statesCodec.encode(buf, value.states());
            itemCodec.encode(buf, value.item());
        }, buf -> new ObjectSnapshot(ID.decode(buf), NUMBER.decode(buf), NUMBER.decode(buf),
                NUMBER.decode(buf), BOOL.decode(buf), statesCodec.decode(buf), itemCodec.decode(buf)));
    }

    static final StreamCodec<FriendlyByteBuf, CrosshairRow> CROSSHAIR = crosshairCodec();

    private static StreamCodec<FriendlyByteBuf, CrosshairRow> crosshairCodec() {
        var kindCodec = enumCodec(CrosshairKind.class);
        var positionCodec = nullable(POS);
        var pendingCodec = nullable(OPERATION);
        return StreamCodec.of((buf, value) -> {
            kindCodec.encode(buf, value.kind());
            DISPLAY_NAME.encode(buf, value.name());
            positionCodec.encode(buf, value.position());
            INT.encode(buf, value.entityId());
            NUMBER.encode(buf, value.distance());
            NUMBER.encode(buf, value.reachLimit());
            BOOL.encode(buf, value.present());
            FACTS.encode(buf, value.facts());
            OBJECT.encode(buf, value.snapshot());
            pendingCodec.encode(buf, value.pending());
        }, buf -> new CrosshairRow(kindCodec.decode(buf), DISPLAY_NAME.decode(buf), positionCodec.decode(buf),
                INT.decode(buf), NUMBER.decode(buf), NUMBER.decode(buf), BOOL.decode(buf), FACTS.decode(buf),
                OBJECT.decode(buf), pendingCodec.decode(buf)));
    }

    static final StreamCodec<FriendlyByteBuf, CrosshairStatus> CROSSHAIR_STATUS = StreamCodec.composite(
            NUMBER, CrosshairStatus::distance,
            BOOL, CrosshairStatus::present,
            nullable(OPERATION), CrosshairStatus::pending,
            pagedList(STATE), CrosshairStatus::states,
            CrosshairStatus::new);

    static final StreamCodec<FriendlyByteBuf, TargetDescriptor> TARGET = StreamCodec.composite(
            TARGET_REF, TargetDescriptor::target,
            INT, TargetDescriptor::entityId,
            DISPLAY_NAME, TargetDescriptor::name,
            nullable(POS), TargetDescriptor::position,
            TargetDescriptor::new);

    static final StreamCodec<FriendlyByteBuf, WorldOrder> WORLD_ORDER = StreamCodec.composite(
            INT, WorldOrder::ruleIndex,
            INT, WorldOrder::optionIndex,
            enumCodec(RuleScope.class), WorldOrder::scope,
            enumCodec(RuleForm.class), WorldOrder::form,
            INT, WorldOrder::radius,
            nullable(INT), WorldOrder::integerValue,
            WorldOrder::new);

    static final StreamCodec<FriendlyByteBuf, Preset> PRESET = StreamCodec.composite(
            INT, Preset::slot,
            OPERATION, Preset::operation,
            nullable(WORLD_ORDER), Preset::worldRule,
            nullable(ITEM_EDIT), Preset::itemEdit,
            INT, Preset::holdSeconds,
            Preset::new);

    static final StreamCodec<FriendlyByteBuf, ArmSkip> ARM_SKIP = StreamCodec.composite(
            TARGET_REF, ArmSkip::target,
            enumCodec(Code.class), ArmSkip::code,
            ArmSkip::new);

    static final StreamCodec<FriendlyByteBuf, ChargeEntry> CHARGE_ENTRY = StreamCodec.composite(
            INT, ChargeEntry::operationIndex,
            LONG, ChargeEntry::cost,
            TARGET, ChargeEntry::target,
            ChargeEntry::new);

    static final StreamCodec<FriendlyByteBuf, ChargeSkip> CHARGE_SKIP = StreamCodec.composite(
            TARGET, ChargeSkip::target,
            enumCodec(Code.class), ChargeSkip::code,
            nullable(NUMBER), ChargeSkip::number,
            ChargeSkip::new);

    static final StreamCodec<FriendlyByteBuf, ChargeResult> CHARGE_RESULT = StreamCodec.composite(
            TARGET, ChargeResult::target,
            enumCodec(ResultCode.class), ChargeResult::code,
            nullable(NUMBER), ChargeResult::number,
            ChargeResult::new);

    static final StreamCodec<FriendlyByteBuf, AuthoredState> AUTHORED_STATE = StreamCodec.composite(
            LONG, AuthoredState::id,
            ID, AuthoredState::operation,
            DISPLAY_NAME, AuthoredState::target,
            nullable(GlobalPos.STREAM_CODEC.cast()), AuthoredState::place,
            BOOL, AuthoredState::waiting,
            AuthoredState::new);

    static final StreamCodec<FriendlyByteBuf, StateOnSelf> STATE_ON_SELF = StreamCodec.composite(
            ID, StateOnSelf::operation,
            TEXT, StateOnSelf::option,
            TEXT, StateOnSelf::authorName,
            StateOnSelf::new);

    static final StreamCodec<FriendlyByteBuf, Process> PROCESS = StreamCodec.composite(
            LONG, Process::id,
            ID, Process::kind,
            LONG, Process::costPerSecond,
            INT, Process::elapsedSeconds,
            LONG, Process::remainingTicks,
            Process::new);

    static final StreamCodec<FriendlyByteBuf, WorldZone> WORLD_ZONE = worldZoneCodec();

    private static StreamCodec<FriendlyByteBuf, WorldZone> worldZoneCodec() {
        var scopeCodec = enumCodec(RuleScope.class);
        var centerCodec = nullable(POS);
        var formCodec = enumCodec(RuleForm.class);
        var valueCodec = nullable(INT);
        return StreamCodec.of((buf, value) -> {
            LONG.encode(buf, value.id());
            INT.encode(buf, value.ruleIndex());
            INT.encode(buf, value.optionIndex());
            scopeCodec.encode(buf, value.scope());
            centerCodec.encode(buf, value.center());
            INT.encode(buf, value.radius());
            TEXT.encode(buf, value.ownerName());
            formCodec.encode(buf, value.form());
            valueCodec.encode(buf, value.integerValue());
            LONG.encode(buf, value.holdEndsAt());
            BOOL.encode(buf, value.owned());
        }, buf -> new WorldZone(LONG.decode(buf), INT.decode(buf), INT.decode(buf), scopeCodec.decode(buf),
                centerCodec.decode(buf), INT.decode(buf), TEXT.decode(buf), formCodec.decode(buf), valueCodec.decode(buf),
                LONG.decode(buf), BOOL.decode(buf)));
    }

    static final StreamCodec<FriendlyByteBuf, WorldRuleAvailability> RULE_AVAILABILITY = StreamCodec.composite(
            INT, WorldRuleAvailability::ruleIndex,
            enumCodec(RuleScope.class), WorldRuleAvailability::scope,
            enumCodec(RuleForm.class), WorldRuleAvailability::form,
            enumCodec(Code.class), WorldRuleAvailability::status,
            nullable(INT), WorldRuleAvailability::currentValue,
            WorldRuleAvailability::new);

    private static final StreamCodec<FriendlyByteBuf, ZoneRestore> ZONE_RESTORE = StreamCodec.composite(
            LONG, ZoneRestore::zoneId,
            LONG, ZoneRestore::price,
            enumCodec(Code.class), ZoneRestore::status,
            BOOL, ZoneRestore::active,
            nullable(ID), ZoneRestore::dimension,
            ZoneRestore::new);

    private static final StreamCodec<FriendlyByteBuf, WorldEffects.Key> WORLD_EFFECT_KEY = StreamCodec.composite(
            TEXT, WorldEffects.Key::modId,
            TEXT, WorldEffects.Key::effectId,
            WorldEffects.Key::new);

    private static final StreamCodec<FriendlyByteBuf, WorldEffects.Magnitude> WORLD_EFFECT_MAGNITUDE = StreamCodec.composite(
            NUMBER, WorldEffects.Magnitude::value,
            TEXT, WorldEffects.Magnitude::unit,
            WorldEffects.Magnitude::new);

    private static final StreamCodec<FriendlyByteBuf, WorldEffects.Bounds> WORLD_EFFECT_BOUNDS = StreamCodec.composite(
            NUMBER, WorldEffects.Bounds::min,
            NUMBER, WorldEffects.Bounds::max,
            WorldEffects.Bounds::new);

    private static final StreamCodec<FriendlyByteBuf, WorldEffects.Magnitude> OPTIONAL_WORLD_MAGNITUDE =
            nullable(WORLD_EFFECT_MAGNITUDE);
    private static final StreamCodec<FriendlyByteBuf, WorldEffects.Bounds> OPTIONAL_WORLD_BOUNDS =
            nullable(WORLD_EFFECT_BOUNDS);

    private static final StreamCodec<FriendlyByteBuf, WorldEffect> WORLD_EFFECT = StreamCodec.of(
            (buf, effect) -> {
                WORLD_EFFECT_KEY.encode(buf, effect.key());
                TEXT.encode(buf, effect.type());
                TEXT.encode(buf, effect.ownerName());
                OPTIONAL_WORLD_MAGNITUDE.encode(buf, effect.magnitude());
                BOOL.encode(buf, effect.cancelable());
                BOOL.encode(buf, effect.alterable());
                OPTIONAL_WORLD_BOUNDS.encode(buf, effect.bounds());
            },
            buf -> new WorldEffect(WORLD_EFFECT_KEY.decode(buf), TEXT.decode(buf), TEXT.decode(buf),
                    OPTIONAL_WORLD_MAGNITUDE.decode(buf), BOOL.decode(buf), BOOL.decode(buf),
                    OPTIONAL_WORLD_BOUNDS.decode(buf)));

    private static final StreamCodec<FriendlyByteBuf, PricingSettings> WORLD_PRICING = StreamCodec.composite(
            NUMBER, PricingSettings::realmCostFactor,
            NUMBER, PricingSettings::costMultiplier,
            PricingSettings::new);

    static final StreamCodec<FriendlyByteBuf, PriceDefinition> WORLD_RULE_PRICE = StreamCodec.composite(
            ID, PriceDefinition::rule,
            enumCodec(Handler.class), PriceDefinition::handler,
            NUMBER, PriceDefinition::globalBaseCost,
            PriceDefinition::new);

    private static void writeDisplayName(FriendlyByteBuf buf, Component name) {
        // Literal names can use the whole text budget without JSON escaping.
        if (name.tryCollapseToString() == null) {
            if (writeStructuredDisplayName(buf, name)) return;
            if (name.getContents() instanceof TranslatableContents translation) {
                // A translation key can still fit after dropping oversized arguments or decoration.
                String key = translation.getKey();
                String fallback = translation.getFallback();
                if (fallback != null && writeStructuredDisplayName(buf, Component.translatableWithFallback(key, fallback))) {
                    return;
                }
                if (writeStructuredDisplayName(buf, Component.translatable(key))) return;
            }
        }
        BOOL.encode(buf, false);
        TEXT.encode(buf, name.getString(MAX_TEXT_LENGTH));
    }

    private static boolean writeStructuredDisplayName(FriendlyByteBuf buf, Component name) {
        var json = ComponentSerialization.CODEC.encodeStart(JsonOps.INSTANCE, name).result()
                .map(JsonElement::toString)
                .filter(encoded -> encoded.length() <= MAX_TEXT_LENGTH)
                .orElse(null);
        if (json == null) return false;
        BOOL.encode(buf, true);
        TEXT.encode(buf, json);
        return true;
    }

    static final StreamCodec<FriendlyByteBuf, WorldView> WORLD_VIEW = worldViewCodec();

    private static StreamCodec<FriendlyByteBuf, WorldView> worldViewCodec() {
        var zones = pagedList(WORLD_ZONE);
        var rules = list(RULE_AVAILABILITY, MAX_RULE_AVAILABILITY);
        var restores = pagedList(ZONE_RESTORE);
        var effects = pagedList(WORLD_EFFECT);
        var effectNames = pagedList(DISPLAY_NAME);
        var rows = pagedList(INT);
        return StreamCodec.of((buf, view) -> {
            zones.encode(buf, view.zones());
            rules.encode(buf, view.rules());
            INT.encode(buf, view.dimensionCount());
            restores.encode(buf, view.restores());
            effects.encode(buf, view.effects());
            INT.encode(buf, view.ownRules());
            WORLD_PRICING.encode(buf, view.pricing());
            effectNames.encode(buf, view.effectNames());
            LONG.encode(buf, view.catalogRevision());
            LONG.encode(buf, view.operationRevision());
            rows.encode(buf, view.zoneRows());
            rows.encode(buf, view.effectRows());
        }, buf -> new WorldView(zones.decode(buf), rules.decode(buf), INT.decode(buf), restores.decode(buf),
                effects.decode(buf), INT.decode(buf), WORLD_PRICING.decode(buf),
                effectNames.decode(buf), LONG.decode(buf), LONG.decode(buf), rows.decode(buf), rows.decode(buf)));
    }

    static final StreamCodec<FriendlyByteBuf, WorldRuleDefinition> WORLD_RULE = worldRuleCodec();

    private static StreamCodec<FriendlyByteBuf, WorldRuleDefinition> worldRuleCodec() {
        var optionsCodec = list(TEXT, MAX_DEFINITIONS);
        var scopesCodec = list(enumCodec(RuleScope.class), RuleScope.values().length);
        var formsCodec = list(enumCodec(RuleForm.class), RuleForm.values().length);
        var inputKindCodec = enumCodec(InputKind.class);
        var optionalTextCodec = nullable(TEXT);
        var boundsCodec = nullable(StreamCodec.composite(INT, IntegerBounds::min, INT, IntegerBounds::max,
                IntegerBounds::new));
        var defaultCodec = nullable(INT);
        return StreamCodec.of((buf, rule) -> {
            ID.encode(buf, rule.id());
            TEXT.encode(buf, rule.group());
            optionsCodec.encode(buf, rule.options());
            scopesCodec.encode(buf, rule.scopes());
            formsCodec.encode(buf, rule.forms());
            NUMBER.encode(buf, rule.baseCost());
            RULE_TRANSLATION_KEY.encode(buf, rule.nameKey());
            RULE_TRANSLATION_KEY.encode(buf, rule.descriptionKey());
            RULE_TRANSLATION_KEY.encode(buf, rule.groupKey());
            optionalTextCodec.encode(buf, rule.sourceModId());
            optionalTextCodec.encode(buf, rule.sourceDisplayName());
            optionalTextCodec.encode(buf, rule.rawGameRuleKey());
            inputKindCodec.encode(buf, rule.inputKind());
            boundsCodec.encode(buf, rule.integerBounds());
            defaultCodec.encode(buf, rule.defaultValue());
        }, buf -> new WorldRuleDefinition(ID.decode(buf), TEXT.decode(buf), optionsCodec.decode(buf),
                scopesCodec.decode(buf), formsCodec.decode(buf), NUMBER.decode(buf), RULE_TRANSLATION_KEY.decode(buf),
                RULE_TRANSLATION_KEY.decode(buf), RULE_TRANSLATION_KEY.decode(buf), optionalTextCodec.decode(buf),
                optionalTextCodec.decode(buf),
                optionalTextCodec.decode(buf), inputKindCodec.decode(buf), boundsCodec.decode(buf), defaultCodec.decode(buf)));
    }
}

