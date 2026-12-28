package rotp.addons.twoh.gametest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.metadata.MetadataSectionSerializer;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.overwrite.IndividualTimeOverwrite;
import rotp.addons.twoh.overwrite.OverwriteAvailability;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Facts;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Rules;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteCost.LivingKind;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Category;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Kind;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.RealmPrice;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Target;
import rotp.addons.twoh.overwrite.OverwriteTuning;
import rotp.addons.twoh.overwrite.slots.CuriosSlotOverwrites;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohOverwriteDefinitionGameTests {
    private static final String OP_DIRECTORY = "rotp_twoh/overwrite_ops/";
    private static final ResourceLocation TUNING = id("rotp_twoh/overwrite_tuning.json");
    private static final Set<String> WAVE_ONE = Set.of(
            "harm", "heal", "restore_full", "cleanse", "purge", "effect_beneficial", "effect_hostile", "undying",
            "attr/max_health", "attr/attack_damage", "attr/movement_speed", "attr/armor", "attr/knockback_resistance",
            "attr/attack_speed", "attr/scale", "attr/gravity", "attr/jump_strength", "attr/step_height",
            "attr/safe_fall_distance", "attr/interaction_range", "will_ally", "will_pacify", "will_enrage",
            "will_forbid", "will_stop", "pos_swap", "revive", "recall_stand",
            "negate_self", "negate_field", "negate_target", "restore_truth", "set_health", "attr_set", "set_absorption",
            "set_food", "set_saturation", "set_air", "set_xp", "set_fire", "set_freeze",
            "attr/attack_knockback", "attr/block_break_speed", "attr/burning_time", "attr/explosion_knockback_resistance",
            "attr/fall_damage_multiplier", "attr/flying_speed", "attr/follow_range", "attr/luck", "attr/max_absorption",
            "attr/mining_efficiency", "attr/movement_efficiency", "attr/oxygen_bonus", "attr/sneaking_speed",
            "attr/spawn_reinforcements", "attr/submerged_mining_speed", "attr/sweeping_damage_ratio", "attr/water_movement_efficiency",
            "infuse", "attr_percent", "attr_toggle", "flight", "growth");
    private static final Set<String> LIMITS_WAVE_TWO = Set.of("pos_pull", "pos_banish", "pos_recall", "pos_anchor", "pos_rewind", "pos_momentum",
            "block_harden", "block_fireproof", "block_no_fall", "block_stasis", "block_lock",
            "block_open", "block_lit", "block_ripe", "block_hatch", "block_full", "block_count", "block_facing", "block_power",
            "block_wet", "block_half",
            "proj_redirect", "proj_stasis", "negate_attacks", "seal_ability", "erase", "fist_erase", "form",
            "item_repair", "item_uncurse", "item_unbreakable", "item_durability", "item_aura", "item_meal",
            "item_never_consumed", "item_enchant", "cell_take", "cell_put", "time_flow", "past", "past_life", "relation",
            "area_note", "area_rewind", "area_return");

    private TwohOverwriteDefinitionGameTests() {}

    // The loader leaves out operations whose supporting mod is absent, so the shipped catalogue depends on the run.
    private static Set<String> waveOne() {
        var names = new HashSet<>(WAVE_ONE);
        if (CuriosSlotOverwrites.loaded()) names.add("curios_slots");
        return names;
    }

    private static Set<String> waveTwo() {
        var names = new HashSet<>(LIMITS_WAVE_TWO);
        if (IndividualTimeOverwrite.available()) names.add("individual_time");
        names.addAll(Set.of("corpse_visibility", "corpse_resonance_pull", "corpse_rearrangement",
                "corpse_erosion_handover", "corpse_passive_suppression", "corpse_force_unslot"));
        return names;
    }

    @GameTest(template = "empty")
    public static void overwriteWaveOneCatalogueLoadsFromDatapacks(GameTestHelper helper) {
        var loaded = OverwriteDefinitions.current();
        var builtin = loaded.operations().stream()
                .filter(op -> op.wave() == 1 && op.id().getNamespace().equals(TheWorldOverHeavenAddon.MOD_ID))
                .map(op -> op.id().getPath())
                .collect(Collectors.toSet());
        helper.assertTrue(builtin.equals(waveOne()), "Expected the full shipped wave-one catalogue, got " + builtin);
        var secondWave = loaded.operations().stream()
                .filter(op -> op.wave() == 2 && op.id().getNamespace().equals(TheWorldOverHeavenAddon.MOD_ID))
                .map(op -> op.id().getPath()).collect(Collectors.toSet());
        var expectedSecondWave = waveTwo();
        helper.assertTrue(secondWave.equals(expectedSecondWave), "Expected implemented second-wave catalogue, got " + secondWave);
        var fourthWave = loaded.operations().stream().filter(op -> op.wave() == 4)
                .map(OverwriteOperationDefinition::id).collect(Collectors.toSet());
        helper.assertTrue(fourthWave.equals(Set.of(id("seal_all"), id("stand_erase"), id("stand_awakening"),
                        id("world_effect_cancel"), id("world_effect_alter"))),
                "Unexpected active wave-four definitions: " + fourthWave);
        var eraseStand = operation("stand_erase");
        helper.assertTrue(eraseStand.handler() == Handler.STAND_ERASE && eraseStand.targets().equals(List.of(Target.STAND))
                        && eraseStand.magnitude() == null && eraseStand.baseCost() == 120 && eraseStand.realmPrice() == RealmPrice.NONE,
                "Stand erasure should have a 120 base cost, no magnitude and no realm discount");
        var awakening = operation("stand_awakening");
        helper.assertTrue(awakening.handler() == Handler.STAND_AWAKENING && awakening.targets().equals(List.of(Target.STAND))
                        && awakening.baseCost() == 60 && awakening.realmPrice() == RealmPrice.BOUND
                        && awakening.acceptsParameters(6, "", "") && !awakening.acceptsParameters(101, "", "")
                        && !awakening.acceptsParameters(1 + 1e-10, "", "") && !awakening.acceptsParameters(-1, "", ""),
                "The awakening definition should allow integer levels from 0 to 100");
        helper.assertTrue(TwohConfig.ALLOW_STAND_OVERWRITE.getDefault(), "Stand overwrites should be enabled by default");
        verifyWorldEffectDefinitions(helper);
        helper.assertTrue(loaded.tuning().equals(OverwriteTuning.DEFAULT), "Built-in tuning and shipped tuning differ");
        var earlierPack = OverwriteTuning.fromJson(JsonParser.parseString(
                "{\"charge\": {\"base_ticks\": 30}, \"world\": {\"realm_charge_ticks\": 50},"
                        + " \"income\": {\"reduced_factor\": 0.5, \"other_floor\": 3}}").getAsJsonObject());
        helper.assertValueEqual(earlierPack.income().otherFloor(), 3L, "A pack that still has retired fields");
        for (var definition : loaded.operations()) {
            if (TheWorldOverHeavenAddon.MOD_ID.equals(definition.id().getNamespace())) {
                int expectedWave = fourthWave.contains(definition.id()) ? 4
                        : expectedSecondWave.contains(definition.id().getPath()) ? 2 : 1;
                helper.assertTrue(definition.enabled() && definition.wave() == expectedWave,
                        "Unexpected built-in definition: " + definition.id());
            } else if (definition.handler() == Handler.EXTERNAL) {
                helper.assertTrue(definition.enabled() && definition.wave() == 2 && loaded.binding(definition.id()) != null,
                        "Unexpected external definition: " + definition.id());
            }
            String previewOption = switch (definition.handler()) {
                case SEAL_ABILITY -> "rotp_twoh:test/ability";
                case ITEM_ENCHANT -> "minecraft:sharpness";
                // the slot is chosen at runtime from Curios' own slot types
                case CURIOS_SLOTS -> "ring";
                default -> definition.defaultOption();
            };
            helper.assertTrue(definition.acceptsParameters(definition.defaultMagnitude(), previewOption, ""),
                    "Invalid preview defaults for " + definition.id());
            for (var attribute : definition.attributes()) {
                helper.assertTrue(BuiltInRegistries.ATTRIBUTE.containsKey(attribute), "Unregistered attribute " + attribute);
            }
            if (definition.handler() == Handler.EFFECT) {
                for (String option : definition.options()) {
                    helper.assertTrue(BuiltInRegistries.MOB_EFFECT.containsKey(ResourceLocation.parse(option)),
                            "Unregistered effect " + option);
                }
            }
        }
        var decoded = OverwriteDefinitions.Snapshot.fromJson(
                JsonParser.parseString(loaded.toJson().toString()).getAsJsonObject());
        helper.assertTrue(loaded.operations().equals(decoded.operations()) && loaded.tuning().equals(decoded.tuning()),
                "Definition sync representation lost data or changed operation indices");
        helper.assertTrue(decoded.operation(-1) == null && decoded.indexOf(id("missing")) == -1,
                "Unknown definition indices or IDs should be rejected");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void shippedAmountRangesUsePlayableLimits(GameTestHelper helper) {
        assertRange(helper, "set_fire", 0, 60, 1, 5);
        assertRange(helper, "set_freeze", 0, 60, 1, 5);
        assertRange(helper, "set_health", 0, 1_000_000, 1, 20);
        assertRange(helper, "set_saturation", 0, 20, 1, 5);
        assertRange(helper, "set_absorption", 0, 20, 1, 4);
        assertRange(helper, "set_air", 0, 300, 20, 300);
        assertRange(helper, "set_xp", -30, 30, 1, 1);
        assertRange(helper, "attr_set", -1024, 1024, 0.1, 20);
        assertRange(helper, "stand_awakening", 0, 100, 1, 0);
        assertRange(helper, "item_durability", 0, 1000, 1, 0);
        helper.assertValueEqual(operation("block_lock").baseCost(), 80.0, "Block locking base price");
        helper.assertValueEqual(TwohConfig.OVERWRITE_OBJECT_REACH.getDefault(), 4.5, "Default overwrite object reach");
        helper.succeed();
    }

    private static void assertRange(GameTestHelper helper, String id, double min, double max, double step, double initial) {
        var magnitude = operation(id).magnitude();
        helper.assertTrue(magnitude != null && magnitude.min() == min && magnitude.max() == max
                        && magnitude.step() == step && magnitude.defaultValue() == initial,
                "Unexpected amount range for " + id + ": " + magnitude);
    }

    private static void verifyWorldEffectDefinitions(GameTestHelper helper) {
        var cancel = operation("world_effect_cancel");
        var alter = operation("world_effect_alter");
        helper.assertTrue(cancel.handler() == Handler.WORLD_EFFECT_CANCEL && cancel.baseCost() == 100
                        && cancel.acceptsParameters(0, "", "") && !cancel.acceptsParameters(1, "", "")
                        && !cancel.acceptsParameters(-1, "", ""),
                "World effect cancellation should accept only zero and carry the non-time base cost");
        helper.assertTrue(alter.handler() == Handler.WORLD_EFFECT_ALTER && alter.baseCost() == 50
                        && alter.acceptsParameters(-1.25, "", "") && alter.acceptsParameters(1.25, "", "")
                        && !alter.acceptsParameters(Double.NaN, "", "")
                        && !alter.acceptsParameters(Double.POSITIVE_INFINITY, "", ""),
                "World effect alteration should accept signed finite values for provider validation");
        for (var definition : List.of(cancel, alter)) {
            helper.assertTrue(definition.kind() == Kind.EVENT && definition.category() == Category.WORLD
                            && definition.targets().equals(List.of(Target.AREA)) && definition.realmPrice() == RealmPrice.NONE
                            && definition.magnitude() == null
                            && definition.toJson().getAsJsonArray("targets").get(0).getAsString().equals("world_effect"),
                    "World effect metadata should preserve the world_effect token and existing client world target");
        }
        helper.assertTrue(TwohConfig.ALLOW_WORLD_EFFECT_OVERWRITE.getDefault()
                        && TwohConfig.allowWorldEffectOverwrite() == TwohConfig.value(TwohConfig.ALLOW_WORLD_EFFECT_OVERWRITE),
                "World effect overwrites should use a server toggle that defaults to enabled");
    }

    @GameTest(template = "empty")
    public static void overwritePackOverrideRejectsInvalidDefinitionsAndKeepsLastGoodTuning(GameTestHelper helper) {
        var harm = operation("harm").toJson();
        var higherCost = harm.deepCopy();
        higherCost.addProperty("base_cost", 7);
        var higher = new HashMap<ResourceLocation, String>();
        higher.put(file("harm"), "{\"enabled\":false}");
        higher.put(file("price"), higherCost.toString());
        higher.put(TUNING, "{\"block\":{\"hardness_max\":0.1}}");
        invalid(higher, "bad_handler", harm, json -> json.addProperty("handler", "arbitrary_handler"));
        invalid(higher, "bad_kind", harm, json -> json.addProperty("kind", "toggle"));
        invalid(higher, "bad_target", harm, json -> json.getAsJsonArray("targets").set(0, new JsonPrimitive("vehicle")));
        invalid(higher, "invalid_range", harm, json -> json.getAsJsonObject("magnitude").addProperty("min", 41));
        invalid(higher, "negative_cost", harm, json -> json.addProperty("base_cost", -1));
        invalid(higher, "duration", harm, json -> json.addProperty("duration", 20));
        invalid(higher, "raised_realm_price", operation("erase").toJson(),
                json -> json.addProperty("realm_price", "event"));
        invalid(higher, "nested_expiry", harm, json -> json.getAsJsonObject("params").addProperty("max_ticks", 20));
        var awakening = operation("stand_awakening").toJson();
        invalid(higher, "awakening_self_target", awakening, json -> json.getAsJsonArray("targets").add("self"));
        invalid(higher, "awakening_fractional_step", awakening,
                json -> json.getAsJsonObject("magnitude").addProperty("step", 0.5));
        var cancel = operation("world_effect_cancel").toJson();
        invalid(higher, "world_effect_target_for_harm", harm,
                json -> json.getAsJsonArray("targets").set(0, new JsonPrimitive("world_effect")));
        invalid(higher, "world_effect_area_target", cancel,
                json -> json.getAsJsonArray("targets").set(0, new JsonPrimitive("area")));
        invalid(higher, "world_effect_early_wave", cancel, json -> json.addProperty("wave", 2));
        invalid(higher, "world_effect_kind", cancel, json -> json.addProperty("kind", "state"));
        invalid(higher, "world_effect_category", cancel, json -> json.addProperty("category", "living"));
        invalid(higher, "world_effect_realm_price", cancel, json -> json.addProperty("realm_price", "event"));
        invalid(higher, "world_effect_static_magnitude", operation("world_effect_alter").toJson(),
                json -> json.add("magnitude", harm.getAsJsonObject("magnitude").deepCopy()));
        var unreleasedHarm = harm.deepCopy();
        unreleasedHarm.addProperty("wave", 4);
        var lower = Map.of(file("harm"), harm.toString(), file("price"), harm.toString(),
                file("unreleased_harm"), unreleasedHarm.toString(), TUNING, "{\"restore\":{\"own_minimum\":22}}");

        List<String> errors = new ArrayList<>();
        OverwriteDefinitions.Snapshot initial;
        try (var manager = new MultiPackResourceManager(PackType.SERVER_DATA, List.of(new MemoryPack("lower", lower)))) {
            initial = OverwriteDefinitions.read(manager, OverwriteTuning.DEFAULT, errors::add);
        }
        helper.assertTrue(errors.isEmpty() && initial.tuning().restore().ownMinimum() == 22,
                "Valid tuning override failed to load: " + errors);
        helper.assertTrue(initial.operation(id("unreleased_harm")) == null,
                "A valid wave-four definition outside the active handler list should be skipped");
        try (var manager = new MultiPackResourceManager(PackType.SERVER_DATA,
                List.of(new MemoryPack("lower", lower), new MemoryPack("higher", higher)))) {
            var reloaded = OverwriteDefinitions.read(manager, initial.tuning(), errors::add);
            helper.assertTrue(reloaded.operations().size() == 2 && !reloaded.operation(id("harm")).enabled(),
                    "The higher pack did not disable the operation");
            helper.assertTrue(OverwriteAvailability.check(reloaded.operation(id("harm")), new Facts(Target.MOB), Rules.DEFAULT)
                    == Code.DISABLED, "A disabled datapack definition was offered for casting");
            helper.assertTrue(reloaded.operation(id("price")).baseCost() == 7,
                    "The higher pack did not replace the operation data");
            helper.assertTrue(reloaded.tuning().equals(initial.tuning()), "Invalid tuning replaced the previous values");
            helper.assertTrue(errors.size() == higher.size() - 2, "Expected one error per invalid file, got " + errors);
            for (var path : higher.keySet()) {
                if (!path.equals(file("harm")) && !path.equals(file("price"))) {
                    helper.assertTrue(errors.stream().filter(error -> error.contains(path.toString())).count() == 1,
                            "Expected one diagnostic naming " + path + ": " + errors);
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void overwriteAvailabilityUsesRowFactsAndServerRules(GameTestHelper helper) {
        var mob = new Facts(Target.MOB);
        var harm = operation("harm");
        helper.assertTrue(OverwriteAvailability.check(harm, mob, Rules.DEFAULT) == Code.OK, "Living mob should accept harm");
        helper.assertTrue(OverwriteAvailability.check(harm, mob, rules(Set.of("rotp_twoh:harm"), true)) == Code.DISABLED,
                "An exact config ID should disable the operation");
        helper.assertTrue(OverwriteAvailability.check(harm, mob, rules(Set.of("#vital"), true)) == Code.DISABLED,
                "A config group should disable the operation");
        helper.assertTrue(OverwriteAvailability.check(harm, new Facts(Target.HELD_ITEM), Rules.DEFAULT) == Code.WRONG_TARGET,
                "Living target definition accepted a held item");
        var repairData = harm.toJson();
        repairData.addProperty("handler", "item_repair");
        repairData.addProperty("wave", 2);
        repairData.addProperty("category", "item");
        repairData.addProperty("realm_price", "none");
        repairData.remove("magnitude");
        repairData.getAsJsonArray("targets").set(0, new JsonPrimitive("held_item"));
        var repair = OverwriteOperationDefinition.fromJson(id("fixture_repair"), repairData);
        helper.assertTrue(OverwriteAvailability.check(repair, new Facts(Target.HELD_ITEM), rules(Set.of(), false)) == Code.DISABLED,
                "The item category switch should refuse item operations");

        var noPvp = new Facts(Target.PLAYER, false, false, false, Code.OK);
        var speed = operation("attr/movement_speed");
        helper.assertTrue(OverwriteAvailability.check(speed, noPvp, Rules.DEFAULT, -30, "") == Code.PVP_OFF,
                "A harmful attribute change should honor PvP");
        helper.assertTrue(OverwriteAvailability.check(speed, noPvp, Rules.DEFAULT, 30, "") == Code.OK,
                "A helpful attribute change should still be offered");
        helper.assertTrue(OverwriteAvailability.check(operation("will_forbid"), mob, Rules.DEFAULT, 0, "break") == Code.OK,
                "The catalogue exposes head-tier options for the server to check");
        helper.assertTrue(OverwriteAvailability.check(operation("will_forbid"), mob, Rules.DEFAULT, 0, "move") == Code.OK,
                "Mob should receive the supported move restriction");
        helper.assertTrue(OverwriteAvailability.check(operation("revive"),
                new Facts(Target.DEAD, false, false, true, Code.OFFLINE), Rules.DEFAULT) == Code.OFFLINE,
                "Dead-row eligibility should preserve the offline reason");

        var written = Set.of(OverwriteAvailability.attributesKey(speed.attributes()));
        var cap = new Facts(Target.MOB, false, false, true, Code.OK, true, true, written, written);
        helper.assertTrue(OverwriteAvailability.check(speed, cap, Rules.DEFAULT, 30, "") == Code.OK,
                "Rewriting the caster's own record should reuse the existing slots");
        helper.assertTrue(OverwriteAvailability.check(operation("will_stop"), cap, Rules.DEFAULT) == Code.LIMIT_REACHED,
                "A new state should respect the caps");
        var effects = operation("effect_beneficial");
        helper.assertTrue(!effects.acceptsParameters(2, "minecraft:resistance", "")
                && effects.acceptsParameters(2, "minecraft:strength", ""), "Per-effect caps must differ");
        var field = operation("negate_field");
        helper.assertTrue(field.acceptsParameters(4, "", "") && field.acceptsParameters(8, "", "")
                && field.acceptsParameters(16, "", "") && !field.acceptsParameters(12, "", ""),
                "Negate field must expose only its configured radii");
        helper.assertTrue(operation("erase").realmPrice() == RealmPrice.NONE
                && speed.realmPrice() == RealmPrice.BOUND && harm.realmPrice() == RealmPrice.NONE
                && operation("infuse").realmPrice() == RealmPrice.NONE && operation("heal").realmPrice() == RealmPrice.EVENT
                && operation("item_repair").realmPrice() == RealmPrice.EVENT && operation("item_uncurse").realmPrice() == RealmPrice.EVENT,
                "Wrong realm price policies in the common catalogue");
        helper.succeed();
    }

    private static Rules rules(Set<String> disabled, boolean allowItems) {
        return new Rules(true, disabled, Set.of(), true, true, true, false, true, true, true, allowItems, true, true, true, 0, 600);
    }

    private static void invalid(Map<ResourceLocation, String> pack, String name, JsonObject base, Consumer<JsonObject> edit) {
        var json = base.deepCopy();
        edit.accept(json);
        pack.put(file(name), json.toString());
    }

    private static OverwriteOperationDefinition operation(String path) {
        var operation = OverwriteDefinitions.current().operation(id(path));
        if (operation == null) {
            throw new IllegalStateException("Missing shipped operation " + path);
        }
        return operation;
    }

    private static ResourceLocation file(String path) {
        return id(OP_DIRECTORY + path + ".json");
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(TheWorldOverHeavenAddon.MOD_ID, path);
    }

    public record MemoryPack(PackLocationInfo location, Map<ResourceLocation, String> files) implements PackResources {
        public MemoryPack(String name, Map<ResourceLocation, String> files) {
            this(new PackLocationInfo(name, Component.literal(name), PackSource.DEFAULT, Optional.empty()), Map.copyOf(files));
        }

        @Override
        public IoSupplier<InputStream> getRootResource(String... elements) {
            return null;
        }

        @Override
        public IoSupplier<InputStream> getResource(PackType type, ResourceLocation id) {
            String json = type == PackType.SERVER_DATA ? files.get(id) : null;
            return json == null ? null : () -> new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8));
        }

        @Override
        public void listResources(PackType type, String namespace, String path, ResourceOutput output) {
            if (type == PackType.SERVER_DATA) {
                files.keySet().stream()
                        .filter(file -> file.getNamespace().equals(namespace) && file.getPath().startsWith(path + "/"))
                        .forEach(file -> output.accept(file, getResource(type, file)));
            }
        }

        @Override
        public Set<String> getNamespaces(PackType type) {
            return type == PackType.SERVER_DATA
                    ? files.keySet().stream().map(ResourceLocation::getNamespace).collect(Collectors.toSet())
                    : Set.of();
        }

        @Override
        public <T> T getMetadataSection(MetadataSectionSerializer<T> serializer) {
            return null;
        }

        @Override
        public void close() {}
    }
}
