package rotp.addons.twoh.overwrite;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.server.packs.resources.Resource;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.CorpsePower;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.gametest.TwohOverwriteDefinitionGameTests.MemoryPack;
import rotp.addons.twoh.net.OverwriteClientPayloads.Arm;
import rotp.addons.twoh.net.OverwriteDefsPayload;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.limits.CorpseLimitsPayload;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.OperationSchema.Field;
import rotp.core.api.overwrite.OperationSchema.InputKind;
import rotp.core.api.overwrite.OperationSchema.Intent;
import rotp.core.api.overwrite.OperationSchema.Kind;
import rotp.core.api.overwrite.OperationSchema.Magnitude;
import rotp.core.api.overwrite.OperationSchema.Mode;
import rotp.core.api.overwrite.OperationSchema.SelfAccess;
import rotp.core.api.overwrite.OverwriteProvider;
import rotp.core.api.overwrite.OverwriteProviders;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.RestoreContext;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WriteRequest;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.stream.Collectors;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ExternalDefinitionGameTests {
    private static final FileToIdConverter FILES = FileToIdConverter.json("rotp_twoh/overwrite_ops");
    private static final ResourceLocation EDIT = ResourceLocation.parse("example:edit");
    private static final ResourceLocation FIELD = ResourceLocation.parse("example:field");
    private static final ResourceLocation HANDLER = ResourceLocation.parse("example:owner");
    private static final ResourceLocation LIMITS = ResourceLocation.parse("example:rotp_twoh/corpse_limits/demo.json");
    private static final String EDIT_JSON = """
            {"group":"vital","handler":"external","kind":"state","wave":2,"targets":["self"],"beneficial":true,
             "base_cost":15,"category":"living","options":["tune","boost"],
             "magnitude":{"min":-6,"max":0,"step":2,"default":-2,"reference":2,"exponent":1,"unit":"ticks"},
             "params":{"external_handler":"example:owner","option_costs":{"boost":7},
                       "option_intents":{"tune":"beneficial","boost":"hostile"}}}
            """;
    private static final String FIELD_JSON = """
            {"group":"world","handler":"external","kind":"event","wave":2,"targets":["area"],
             "base_cost":0,"category":"world","realm_price":"none","params":{"external_handler":"example:owner"}}
            """;
    private static final String LIMITS_JSON = """
            {"example:edit":{"base":{"max_targets":1},"parts":{"heart":{"chance":25}},
             "peak":{"chance":100},"gates":{"boost":{"part":"right_eye"}}},
             "example:field":{"base":{"duration_ticks":300}}}
            """;

    private ExternalDefinitionGameTests() {}

    /** Compare raw files with the actual bindings, so a loader diagnostic cannot silently shrink the catalogue. */
    @GameTest(template = "empty")
    public static void shippedExternalFilesHaveOneProviderAndTier(GameTestHelper helper) {
        var manager = helper.getLevel().getServer().getResourceManager();
        var loaded = OverwriteDefinitions.current();
        var advertised = new HashSet<ResourceLocation>();
        for (var registration : loaded.providers().registrations().values()) {
            for (var schema : registration.schemas().values()) {
                helper.assertTrue(advertised.add(schema.operationId()),
                        "Duplicate advertised operation " + schema.operationId());
            }
        }
        var tiers = new HashMap<ResourceLocation, Integer>();
        FileToIdConverter.json("rotp_twoh/corpse_limits").listMatchingResourceStacks(manager).forEach((path, stack) -> {
            for (var resource : stack) {
                for (var name : json(path, resource).keySet()) {
                    var id = name.contains(":") ? ResourceLocation.parse(name)
                            : ResourceLocation.fromNamespaceAndPath(path.getNamespace(), name);
                    tiers.merge(id, 1, Integer::sum);
                }
            }
        });
        var shipped = new HashSet<ResourceLocation>();
        FILES.listMatchingResourceStacks(manager).forEach((path, stack) -> {
            var id = FILES.fileToId(path);
            for (var resource : stack) {
                var file = json(path, resource);
                if (!advertised.contains(id) && TheWorldOverHeavenAddon.MOD_ID.equals(id.getNamespace())
                        && !"external".equalsIgnoreCase(file.get("handler").getAsString())) continue;
                var raw = OverwriteOperationDefinition.fromJson(id, file);
                var definition = loaded.operation(id);
                var registration = loaded.binding(id);
                helper.assertTrue(shipped.add(id) && raw.handler() == Handler.EXTERNAL && raw.enabled()
                                && registration != null && registration.handlerId().equals(raw.externalHandler())
                                && registration.owner().equals(id.getNamespace()) && loaded.limits().contains(id)
                                && tiers.getOrDefault(id, 0) == 1,
                        "Missing or duplicate external file, handler or tier for " + id + " at " + path);
                var schema = registration.schemas().get(id);
                helper.assertTrue(schema != null && schema.equals(loaded.schema(id)) && raw.bind(schema).equals(definition),
                        "Loaded definition differs from registration or file " + id + " at " + path);
                schema.modes().forEach((option, mode) -> checkMode(helper, loaded, definition, option, mode));
            }
        });
        helper.assertTrue(shipped.equals(advertised), "Raw external files " + shipped + " differ from " + advertised);
        checkSync(helper, loaded, OverwriteDefinitions.revision());
        var custody = shipped.stream().filter(id -> id.getNamespace().equals("rotp_d4c"))
                .map(ResourceLocation::getPath).collect(Collectors.toSet());
        helper.assertTrue(custody.equals(ModList.get().isLoaded("rotp_d4c")
                        ? Set.of("sbr/spring_sight", "sbr/companion_parts", "sbr/companion_direction",
                                "sbr/restore_companion_blessings", "sbr/vessel_link") : Set.of()),
                "Unexpected custody catalogue " + custody);
        helper.succeed();
    }

    private static JsonObject json(ResourceLocation file, Resource resource) {
        try (var reader = resource.openAsReader()) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        } catch (IOException | RuntimeException failure) {
            throw new IllegalArgumentException("Invalid raw resource " + file, failure);
        }
    }

    private static void checkMode(GameTestHelper helper, OverwriteDefinitions.Snapshot loaded,
            OverwriteOperationDefinition definition, String option, Mode mode) {
        var inputs = new HashMap<String, WriteRequest.Input>();
        mode.inputs().forEach((name, field) -> inputs.put(name, switch (field.kind()) {
            case NUMBER -> new WriteRequest.Amount(field.range().map(Magnitude::min).orElse(0.0));
            case TEXT -> new WriteRequest.Text("007");
            case FLAG -> new WriteRequest.Flag(true);
            case CHOICE -> new WriteRequest.Selection(field.choices().stream().findFirst().orElse("choice"));
            case REGISTRY_ID -> new WriteRequest.RegistryId(EDIT);
            case SUBJECT -> new WriteRequest.Related(new SubjectRef.Area(
                    ResourceLocation.withDefaultNamespace("overworld"), BlockPos.ZERO, Optional.empty()));
        }));
        double amount = definition.magnitude() == null ? mode.magnitude().map(Magnitude::min).orElse(0.0)
                : definition.defaultMagnitude();
        var parameters = new WriteRequest.Parameters(amount, option, "", true, inputs);
        var id = definition.id();
        for (var target : mode.targets()) {
            helper.assertTrue(loaded.schema(id).accepts(target, parameters)
                            && definition.acceptsParameters(amount, option, ""),
                    "Unusable external mode " + id + " / " + option + " / " + target);
        }
        boolean world = mode.targets().contains(SubjectRef.Kind.AREA);
        var operation = new Operation(loaded.indexOf(id), world ? TargetMode.WORLD : TargetMode.CROSSHAIR,
                amount, -1, definition.options().indexOf(option), true, null, -1, null, -1, inputs);
        var request = new Arm(new SessionNonce(1, 2),
                new TargetRef(world ? TargetKind.WORLD : TargetKind.CROSSHAIR, -1), operation, -1);
        roundTrip(helper, Arm.STREAM_CODEC, request, "Operation inputs " + id + " / " + option);
    }

    private static void checkSync(GameTestHelper helper, OverwriteDefinitions.Snapshot loaded, long revision) {
        var definitions = new OverwriteDefsPayload(loaded.operations(), List.of(),
                OverwriteAvailability.Rules.DEFAULT,
                List.of(), null, 123, revision);
        var tiers = new HashMap<ResourceLocation, TwohCorpseLimits.Limits>();
        for (var operation : loaded.operations()) {
            if (operation.handler() == Handler.EXTERNAL && operation.enabled()) {
                tiers.put(operation.id(), loaded.limits().forParts(operation.id(), Set.of(CorpsePower.RIGHT_EYE)));
            }
        }
        roundTrip(helper, OverwriteDefsPayload.STREAM_CODEC, definitions, "Definition generation " + revision);
        roundTrip(helper, CorpseLimitsPayload.STREAM_CODEC, new CorpseLimitsPayload(tiers), "External tier limits");
    }

    private static <T> void roundTrip(GameTestHelper helper, StreamCodec<FriendlyByteBuf, T> codec, T value, String label) {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            codec.encode(buffer, value);
            helper.assertTrue(value.equals(codec.decode(buffer)) && !buffer.isReadable(), label + " did not round-trip");
        } finally {
            buffer.release();
        }
    }

    @GameTest(template = "empty")
    public static void reloadBindsOneSnapshotAndPublishesTiersTogether(GameTestHelper helper) {
        var registrations = registered();
        var captures = new AtomicInteger();
        var publication = new OverwriteDefinitions.Publication();
        var base = new MemoryPack("base", Map.of(FILES.idToFile(EDIT), EDIT_JSON,
                FILES.idToFile(FIELD), FIELD_JSON, LIMITS, LIMITS_JSON));
        var errors = new ArrayList<String>();
        OverwriteDefinitions.Snapshot first;
        try (var manager = new MultiPackResourceManager(PackType.SERVER_DATA, List.of(base))) {
            first = OverwriteDefinitions.read(manager, OverwriteTuning.DEFAULT, errors::add, () -> {
                captures.incrementAndGet();
                return registrations;
            });
        }
        helper.assertTrue(captures.get() == 1 && first.providers() == registrations
                        && first.binding(EDIT) != null && first.binding(FIELD) == first.binding(EDIT) && errors.isEmpty(),
                "The two files must use one captured registry " + errors);
        publication.stage(first);
        publication.commit();
        checkSync(helper, first, publication.active.revision());
        var operation = first.operation(EDIT);
        var decoded = OverwriteDefinitions.Snapshot.fromJson(JsonParser.parseString(first.toJson().toString()).getAsJsonObject());
        helper.assertTrue(first.operations().equals(decoded.operations()) && decoded.binding(EDIT) == null
                        && decoded.schema(EDIT).equals(first.schema(EDIT)) && decoded.providers().registrations().isEmpty(),
                "Public schema must round-trip without live providers");
        first.operations().forEach(definition -> definition.externalSchema().modes().forEach((option, mode) ->
                checkMode(helper, first, definition, option, mode)));
        helper.assertTrue(operation.acceptsParameters(-4, "tune", "") && !operation.acceptsParameters(-3, "tune", "")
                        && operation.isBeneficial(-4, "tune") && !operation.isBeneficial(-4, "boost")
                        && operation.optionBaseCost("boost") == 7 && operation.optionBaseCost("tune") == 15,
                "Signed steps, per-mode intent or base cost lost");
        var held = Set.of(TwohCorpseLimits.part("heart"));
        var normal = first.limits().tierView(EDIT, held, false);
        var free = first.limits().tierView(EDIT, held, true);
        helper.assertTrue(!normal.allows("boost") && normal.number("chance", 0) == 25
                        && first.limits().tierView(EDIT, Set.of(CorpsePower.RIGHT_EYE), false).allows("boost")
                        && free.unrestricted() && free.allows("boost") && free.number("chance", 0) == 100
                        && normal.heldParts().equals(held) && free.heldParts().equals(held),
                "Unrestricted tuning must preserve actual custody");
        var override = new MemoryPack("override", Map.of(
                FILES.idToFile(FIELD), "{\"enabled\":false}",
                FILES.idToFile(EDIT), EDIT_JSON.replace("[\"tune\",\"boost\"]", "[\"boost\",\"tune\"]"),
                LIMITS, LIMITS_JSON.replace("\"max_targets\":1", "\"max_targets\":2")));
        try (var manager = new MultiPackResourceManager(PackType.SERVER_DATA, List.of(base, override))) {
            publication.stage(OverwriteDefinitions.read(manager, first.tuning(), errors::add, () -> {
                captures.incrementAndGet();
                return registered();
            }));
        }
        helper.assertTrue(publication.active.snapshot() == first && publication.active.revision() == 1,
                "Staged reload leaked before commit");
        publication.commit();
        publication.commit();
        var next = publication.active.snapshot();
        checkSync(helper, next, publication.active.revision());
        helper.assertTrue(captures.get() == 2 && publication.active.revision() == 2 && errors.isEmpty()
                        && next.providers() != first.providers() && next.binding(FIELD) == null && next.schema(FIELD) == null
                        && !next.operation(FIELD).enabled() && next.providers().find(HANDLER).isPresent()
                        && next.operation(EDIT).defaultOption().equals("boost") && operation.defaultOption().equals("tune")
                        && next.operation(EDIT).optionBaseCost("boost") == 7
                        && next.limits().forParts(EDIT, held).number("max_targets", 0) == 2
                        && first.limits().forParts(EDIT, held).number("max_targets", 0) == 1,
                "Reordered options, disable and effective limits must publish as one revision " + errors);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void externalDefinitionsRejectUnboundAndIncompatibleData(GameTestHelper helper) {
        var providers = registered();
        var missing = new OverwriteProviders.Snapshot(Map.of());
        rejected(helper, missing, json -> {});
        rejected(helper, providers, json -> {}, "{}");
        rejected(helper, providers, json -> {}, LIMITS_JSON.replace("boost", "unknown"));
        rejected(helper, providers, json -> json.addProperty("kind", "event"));
        rejected(helper, providers, json -> json.addProperty("wave", 3));
        rejected(helper, providers, json -> json.addProperty("targets", "self"));
        rejected(helper, providers, json -> json.getAsJsonArray("targets").set(0, new JsonPrimitive("player")));
        rejected(helper, providers, json -> json.getAsJsonArray("options").add("unknown"));
        rejected(helper, providers, json -> json.getAsJsonObject("magnitude").addProperty("max", 2));
        rejected(helper, providers, json -> json.getAsJsonObject("magnitude").addProperty("step", 1));
        rejected(helper, providers, json -> json.getAsJsonObject("magnitude").addProperty("unit", "seconds"));
        rejected(helper, providers, json -> json.getAsJsonObject("params").addProperty("version", 2));
        rejected(helper, providers, json -> json.getAsJsonObject("params").addProperty("unknown", true));
        rejected(helper, providers, json -> json.getAsJsonObject("params").add("inputs", new JsonObject()));
        rejected(helper, providers, json -> json.getAsJsonObject("params").getAsJsonObject("option_intents")
                .addProperty("boost", "beneficial"));
        rejected(helper, providers, json -> json.getAsJsonObject("params").getAsJsonObject("option_costs")
                .addProperty("boost", -1));
        var owner = providers.find(HANDLER).orElseThrow();
        var duplicate = ResourceLocation.parse("example:duplicate");
        rejected(helper, new OverwriteProviders.Snapshot(Map.of(HANDLER, owner, duplicate,
                new OverwriteProviders.Registration("example", duplicate, owner.provider(), owner.schemas()))), json -> {});
        var other = ResourceLocation.parse("example:rotp_twoh/corpse_limits/duplicate.json");
        var pack = new MemoryPack("duplicate", Map.of(LIMITS, LIMITS_JSON, other, LIMITS_JSON));
        try (var manager = new MultiPackResourceManager(PackType.SERVER_DATA, List.of(pack))) {
            OverwriteDefinitions.read(manager, OverwriteTuning.DEFAULT, error -> {}, () -> providers);
            helper.fail("Duplicate limit rule must reject the reload");
        } catch (IllegalArgumentException failure) {
            helper.assertTrue(failure.getCause() != null && failure.getCause().getMessage().contains("Duplicate corpse limit"),
                    "Incorrect failure on duplicate tier " + failure);
        }
        helper.succeed();
    }

    private static void rejected(GameTestHelper helper, OverwriteProviders.Snapshot providers, Consumer<JsonObject> edit) {
        rejected(helper, providers, edit, LIMITS_JSON);
    }

    private static void rejected(GameTestHelper helper, OverwriteProviders.Snapshot providers, Consumer<JsonObject> edit,
            String limits) {
        var json = JsonParser.parseString(EDIT_JSON).getAsJsonObject();
        edit.accept(json);
        var errors = new ArrayList<String>();
        var pack = new MemoryPack("broken", Map.of(FILES.idToFile(EDIT), json.toString(), LIMITS, limits));
        try (var manager = new MultiPackResourceManager(PackType.SERVER_DATA, List.of(pack))) {
            var loaded = OverwriteDefinitions.read(manager, OverwriteTuning.DEFAULT, errors::add, () -> providers);
            helper.assertTrue(loaded.operation(EDIT) == null && errors.size() == 1
                            && errors.getFirst().contains(FILES.idToFile(EDIT).toString()),
                    "Expected exactly one diagnostic for " + json + ", got " + errors);
        }
    }

    private static OverwriteProviders.Snapshot registered() {
        var signed = Optional.of(new Magnitude(-6, 0, 2, "ticks"));
        var digits = new Field(InputKind.TEXT, true, Optional.empty(), Set.of());
        var slot = new Field(InputKind.CHOICE, false, Optional.empty(), Set.of("main", "off"));
        var amount = new Field(InputKind.NUMBER, false, signed, Set.of());
        var tune = new Mode(Set.of(SubjectRef.Kind.SELF), Intent.BENEFICIAL, SelfAccess.DIRECT, signed,
                Set.of(), Map.of("digits", digits, "slot", slot));
        var boost = new Mode(Set.of(SubjectRef.Kind.SELF), Intent.HOSTILE,
                SelfAccess.DIRECT, signed, Set.of(), Map.of("amount", amount));
        var edit = new OperationSchema(EDIT, 2, Kind.STATE, Map.of("tune", tune, "boost", boost));
        var field = OperationSchema.simple(FIELD, Kind.EVENT, SubjectRef.Kind.AREA, Intent.NEUTRAL);
        var registration = new OverwriteProviders.Registration("example", HANDLER, new UncallableProvider(),
                Map.of(EDIT, edit, FIELD, field));
        return new OverwriteProviders.Snapshot(Map.of(HANDLER, registration));
    }

    private static final class UncallableProvider implements OverwriteProvider {
        @Override public Collection<OperationSchema> schema() { throw new AssertionError("Read the frozen schema"); }
        @Override public WritePlan plan(WriteRequest request) { throw new AssertionError("Planning on reload"); }
        @Override public ApplyResult apply(ApplyContext context, WritePlan.Ready plan) { throw new AssertionError("Apply on reload"); }
        @Override public RestoreOutcome restore(RestoreContext context, Receipt receipt) { throw new AssertionError("Undo on reload"); }
    }
}
