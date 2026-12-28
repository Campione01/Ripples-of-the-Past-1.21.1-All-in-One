package rotp.addons.twoh.overwrite;

import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.OperationSchema.Field;
import rotp.core.api.overwrite.OperationSchema.InputKind;
import rotp.core.api.overwrite.OperationSchema.Intent;
import rotp.core.api.overwrite.OperationSchema.Magnitude;
import rotp.core.api.overwrite.OperationSchema.Mode;
import rotp.core.api.overwrite.OperationSchema.SelfAccess;
import rotp.core.api.overwrite.SubjectRef;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

import static rotp.addons.twoh.overwrite.OverwriteOperationDefinition.*;

/** The server supplies public, typed capabilities on the ordinary definition wire. No callbacks cross it. */
final class ExternalDefinitionSchema {
    static final Set<String> PARAMETERS = Set.of("external_handler", "version", "inputs", "option_intents",
            "option_costs", "presentation");
    private static final Set<String> MODE_FIELDS = Set.of("targets", "intent", "self_access", "magnitude", "shapes", "inputs");
    private static final Set<String> INPUT_FIELDS = Set.of("kind", "required", "range", "choices");
    private static final Set<String> RANGE_FIELDS = Set.of("min", "max", "step", "unit");

    private ExternalDefinitionSchema() {}

    static void validate(OverwriteOperationDefinition definition, JsonObject params) {
        ResourceLocation handler = definition.externalHandler();
        if (!handler.getNamespace().equals(definition.id().getNamespace()) || definition.wave() != 2
                || params.has("version") && wholeNumber(params.get("version"), "version") != 1) {
            throw new IllegalArgumentException("Expected an owner-local wave 2 external operation, version 1");
        }
        checkKey(handler.toString());
        checkKey(definition.id().toString());
        definition.options().forEach(ExternalDefinitionSchema::checkKey);
        var targets = new HashSet<SubjectRef.Kind>();
        for (var target : definition.targets()) targets.add(SubjectRef.Kind.valueOf(target.name()));
        if (targets.contains(SubjectRef.Kind.AREA) && definition.realmPrice() != RealmPrice.NONE) {
            throw new IllegalArgumentException("World fields require realm_price none");
        }
        if (params.has("presentation")) {
            var presentation = readObject(params.get("presentation"), "presentation");
            onlyFields(presentation, Set.of("name_key", "description_key"), "presentation");
            presentation.entrySet().forEach(e -> checkKey(readString(e.getValue(), e.getKey())));
        }

        OperationSchema schema = definition.externalSchema();
        if (params.has("option_intents")) {
            var intents = readObject(params.get("option_intents"), "option_intents");
            onlyFields(intents, Set.copyOf(definition.options()), "option_intents");
            intents.entrySet().forEach(entry -> {
                var intent = enumValue(Intent.class, readString(entry.getValue(), entry.getKey()));
                if (schema != null && (schema.modes().get(entry.getKey()) == null
                        || schema.modes().get(entry.getKey()).intent() != intent)) {
                    throw new IllegalArgumentException("Incorrect intent for " + entry.getKey());
                }
            });
        }
        var inputs = params.has("inputs") ? readInputs(readObject(params.get("inputs"), "inputs")) : null;
        if (schema == null) return;

        var options = definition.options().isEmpty() ? Set.of("") : Set.copyOf(definition.options());
        if (!definition.id().equals(schema.operationId()) || !definition.kind().name().equals(schema.kind().name())
                || !options.equals(schema.modes().keySet())) {
            throw new IllegalArgumentException("Operation ID, kind or options differ from " + handler);
        }
        var nativeTargets = new HashSet<SubjectRef.Kind>();
        var nativeShapes = new HashSet<String>();
        for (Mode mode : schema.modes().values()) {
            nativeTargets.addAll(mode.targets());
            nativeShapes.addAll(mode.shapes());
            if (inputs != null && !inputs.equals(mode.inputs())) {
                throw new IllegalArgumentException("Inputs differ from " + handler);
            }
            validateInputs(mode.inputs());
            mode.magnitude().ifPresent(range -> checkKey(range.unit()));
            if (definition.magnitude() != null) validateMagnitude(definition.magnitude(), mode);
        }
        if (!targets.equals(nativeTargets) || !nativeShapes.equals(new HashSet<>(definition.shapes().stream()
                .map(OverwriteOperationDefinition::key).toList()))) {
            throw new IllegalArgumentException("Targets or shapes differ from " + handler);
        }
        if (definition.toJson().toString().length() > 32_767) {
            throw new IllegalArgumentException("External operation exceeds the definition wire limit");
        }
    }

    /** Packs can narrow a native range but may never move a step off the provider's grid. */
    private static void validateMagnitude(OverwriteOperationDefinition.Magnitude requested, Mode mode) {
        var range = mode.magnitude().orElseThrow(() -> new IllegalArgumentException("Unexpected external magnitude"));
        double multiple = requested.step() / range.step();
        if (!requested.unit().equals(range.unit()) || !range.accepts(requested.min())
                || !range.accepts(requested.max()) || !range.accepts(requested.defaultValue())
                || !Double.isFinite(multiple) || multiple < 1 || Math.abs(multiple - Math.rint(multiple)) > 1e-9) {
            throw new IllegalArgumentException("Magnitude range, step or unit outside the native schema");
        }
    }

    private static void checkKey(String key) {
        if (key.isBlank() || key.length() > 512) throw new IllegalArgumentException("Invalid external key");
    }

    private static void validateInputs(Map<String, Field> fields) {
        if (fields.size() > 32) throw new IllegalArgumentException("Too many named inputs");
        fields.forEach((name, field) -> {
            checkKey(name);
            field.range().ifPresent(range -> checkKey(range.unit()));
            field.choices().forEach(ExternalDefinitionSchema::checkKey);
        });
    }

    static OperationSchema read(ResourceLocation id, Kind kind, JsonObject json) {
        onlyFields(json, Set.of("receipt_version", "modes"), "schema");
        var modes = new HashMap<String, Mode>();
        readObject(json.get("modes"), "modes").entrySet().forEach(entry -> {
            var mode = readObject(entry.getValue(), entry.getKey());
            onlyFields(mode, MODE_FIELDS, "mode");
            modes.put(entry.getKey(), new Mode(Set.copyOf(readList(mode.get("targets"), "targets",
                    name -> enumValue(SubjectRef.Kind.class, name))),
                    enumValue(Intent.class, readString(mode.get("intent"), "intent")),
                    enumValue(SelfAccess.class, readString(mode.get("self_access"), "self_access")),
                    readRange(mode, "magnitude"), Set.copyOf(optionalList(mode, "shapes", Function.identity())),
                    readInputs(readObject(mode.get("inputs"), "inputs"))));
        });
        return new OperationSchema(id, wholeNumber(json.get("receipt_version"), "receipt_version"),
                OperationSchema.Kind.valueOf(kind.name()), modes);
    }

    private static Map<String, Field> readInputs(JsonObject inputs) {
        var result = new HashMap<String, Field>();
        inputs.entrySet().forEach(entry -> {
            var field = readObject(entry.getValue(), entry.getKey());
            onlyFields(field, INPUT_FIELDS, "input");
            result.put(entry.getKey(), new Field(enumValue(InputKind.class, readString(field.get("kind"), "kind")),
                    readBoolean(field.get("required"), "required"), readRange(field, "range"),
                    Set.copyOf(optionalList(field, "choices", Function.identity()))));
        });
        validateInputs(result);
        return result;
    }

    private static Optional<Magnitude> readRange(JsonObject parent, String field) {
        if (!parent.has(field)) return Optional.empty();
        var range = readObject(parent.get(field), field);
        onlyFields(range, RANGE_FIELDS, field);
        return Optional.of(new Magnitude(number(range.get("min"), "min"), number(range.get("max"), "max"),
                number(range.get("step"), "step"), readString(range.get("unit"), "unit")));
    }

    static JsonObject write(OperationSchema schema) {
        var json = new JsonObject();
        json.addProperty("receipt_version", schema.receiptVersion());
        var modes = new JsonObject();
        schema.modes().forEach((option, mode) -> {
            var value = new JsonObject();
            value.add("targets", writeList(mode.targets().stream().map(OverwriteOperationDefinition::key).sorted().toList()));
            value.addProperty("intent", key(mode.intent()));
            value.addProperty("self_access", key(mode.selfAccess()));
            mode.magnitude().ifPresent(range -> value.add("magnitude", writeRange(range)));
            value.add("shapes", writeList(mode.shapes().stream().sorted().toList()));
            var inputs = new JsonObject();
            mode.inputs().forEach((name, field) -> {
                var input = new JsonObject();
                input.addProperty("kind", key(field.kind()));
                input.addProperty("required", field.required());
                field.range().ifPresent(range -> input.add("range", writeRange(range)));
                input.add("choices", writeList(field.choices().stream().sorted().toList()));
                inputs.add(name, input);
            });
            value.add("inputs", inputs);
            modes.add(option, value);
        });
        json.add("modes", modes);
        return json;
    }

    private static JsonObject writeRange(Magnitude range) {
        var value = new JsonObject();
        value.addProperty("min", range.min());
        value.addProperty("max", range.max());
        value.addProperty("step", range.step());
        value.addProperty("unit", range.unit());
        return value;
    }
}
