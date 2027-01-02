package rotp.addons.twoh;

import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.overwrite.LivingOverwriteHandlers;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.ValueOverwrites;
import rotp.addons.twoh.overwrite.limits.CorpseAttributeLimits;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.core.powersystem.PowerClass;

import java.util.Objects;
import java.util.Set;

import static rotp.addons.twoh.TheWorldOverHeavenAddon.id;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohCorpseAttributeGameTests {
    private static final String ARMOR = "minecraft:generic.armor";
    private static final String REINFORCEMENTS = "minecraft:zombie.spawn_reinforcements";

    private TwohCorpseAttributeGameTests() {}

    @GameTest(template = "empty", batch = "twohCorpseAttributes")
    public static void thoraxWidensAttributeWithoutAbsoluteBypass(GameTestHelper helper) {
        var author = player(helper);
        var armor = Objects.requireNonNull(author.getAttribute(Attributes.ARMOR));
        var toughness = Objects.requireNonNull(author.getAttribute(Attributes.ARMOR_TOUGHNESS));
        armor.addTransientModifier(new AttributeModifier(id("test_ordinary_armor"), 4, AttributeModifier.Operation.ADD_VALUE));
        toughness.addTransientModifier(new AttributeModifier(id("test_ordinary_toughness"), 2, AttributeModifier.Operation.ADD_VALUE));
        checkRelative(helper, author, author, "thorax", "armor", Attributes.ARMOR, 50, 100, 6, 8, "A50_ATTR_THORAX");
        checkRelative(helper, author, author, "thorax", "armor", Attributes.ARMOR, -50, -100, 2, 0, "A50_ATTR_THORAX");
        checkRelative(helper, author, author, "thorax", "armor", Attributes.ARMOR_TOUGHNESS, 50, 100, 3, 4,
                "A50_ATTR_TOUGHNESS");
        var abs = OverwriteOperationDefinition.fromJson(ResourceLocation.fromNamespaceAndPath("fixture", "absolute_armor"),
                definition("attr_set").toJson());
        try {
            hold(author, Set.of());
            double initially = TwohCorpseLimits.restrictionsEnabled() ? 6 : 8;
            double lower = TwohCorpseLimits.restrictionsEnabled() ? 2 : 0;
            helper.assertValueEqual(CorpseAttributeLimits.clamp(author, author, abs, ARMOR, 0), lower,
                    "A50_ATTR_ABSOLUTE the data-pack alias bypassed the native minimum");
            long cappedPrice = price(author, abs, ARMOR, initially);
            helper.assertTrue(cappedPrice > 0, "A50_ATTR_ABSOLUTE expected a payable adjustment");
            helper.assertValueEqual(price(author, abs, ARMOR, 100), cappedPrice, "A50_ATTR_ABSOLUTE quoted a different write");
            write(helper, author, author, abs, ARMOR, 100);
            helper.assertValueEqual(armor.getValue(), initially, "A50_ATTR_ABSOLUTE data-pack alias bypassed the initial tier");
            helper.assertValueEqual(CorpseAttributeLimits.clamp(author, author, abs, ARMOR, 100), initially,
                    "A50_ATTR_ABSOLUTE repeated absolute write shifted the native baseline");

            hold(author, Set.of(TwohCorpseLimits.part("thorax")));
            helper.assertValueEqual(CorpseAttributeLimits.clamp(author, author, abs, ARMOR, 100), 8.0,
                    "A50_ATTR_ABSOLUTE the thorax failed to widen the same absolute option");
            if (initially != 8) {
                write(helper, author, author, abs, ARMOR, 100);
            }
            helper.assertValueEqual(armor.getValue(), 8.0, "A50_ATTR_ABSOLUTE full applied amount");
            hold(author, Set.of());
            armor.removeModifier(ValueOverwrites.modifierId(ResourceLocation.parse(ARMOR)));
            NeoForge.EVENT_BUS.post(new EntityJoinLevelEvent(author, helper.getLevel()));
            helper.assertValueEqual(armor.getValue(), 8.0, "A50_ATTR_PERSIST prior modifier changed when reapplying after part loss");
            helper.assertValueEqual(CorpseAttributeLimits.clamp(author, author, abs, ARMOR, 100), initially,
                    "A50_ATTR_PERSIST a prior full-tier write widened the next limited order");
        }
        finally {
            restore(author);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohCorpseAttributes")
    public static void thoraxWidensKnockbackResistancePercentages(GameTestHelper helper) {
        var author = player(helper);
        checkRelative(helper, author, author, "thorax", "knockback_resistance", Attributes.KNOCKBACK_RESISTANCE,
                50, 100, 0.5, 1, "A50_ATTR_KNOCKBACK");
        checkRelative(helper, author, author, "thorax", "explosion_knockback_resistance",
                Attributes.EXPLOSION_KNOCKBACK_RESISTANCE, 50, 100, 0.5, 1, "A50_ATTR_EXPLOSION_KNOCKBACK");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohCorpseAttributes")
    public static void legacyArmorPackUsesTheSameNativeEnvelope(GameTestHelper helper) {
        var author = player(helper);
        var armor = Objects.requireNonNull(author.getAttribute(Attributes.ARMOR));
        armor.addTransientModifier(new AttributeModifier(id("test_legacy_armor"), 4, AttributeModifier.Operation.ADD_VALUE));
        var json = definition("attr/armor").toJson();
        var magnitude = json.getAsJsonObject("magnitude");
        magnitude.addProperty("min", -100);
        magnitude.addProperty("max", 100);
        magnitude.addProperty("step", 0.5);
        magnitude.addProperty("default", 50);
        magnitude.addProperty("reference", 25);
        magnitude.addProperty("unit", "percent");
        var params = json.getAsJsonObject("params");
        params.remove("additional_attributes");
        params.addProperty("operation", "add_multiplied_base");
        var legacy = OverwriteOperationDefinition.fromJson(id("test_legacy_armor_op"), json);

        hold(author, Set.of());
        try {
            double effective = TwohCorpseLimits.restrictionsEnabled() ? 50 : 80;
            helper.assertValueEqual(CorpseAttributeLimits.clamp(author, author, legacy, "", 80), effective,
                    "A50_ATTR_LEGACY the cap was not expressed as a percentage");
            helper.assertValueEqual(price(author, legacy, "", 80), price(author, legacy, "", effective),
                    "A50_ATTR_LEGACY quoted a different write");
            write(helper, author, author, legacy, "", 80);
            double expected = TwohCorpseLimits.restrictionsEnabled() ? 6 : 7.2;
            helper.assertValueEqual(armor.getValue(), expected, "A50_ATTR_LEGACY relative data-pack modifier bypassed its tier");
            var modifier = armor.getModifier(CorpseAttributeLimits.relativeModifierId(legacy.id()));
            helper.assertTrue(modifier != null && modifier.operation() == AttributeModifier.Operation.ADD_MULTIPLIED_BASE
                    && modifier.amount() == effective / 100, "A50_ATTR_LEGACY incorrect data-pack modifier");
        }
        finally {
            restore(author);
        }
        hold(author, Set.of(TwohCorpseLimits.part("thorax")));
        try {
            write(helper, author, author, legacy, "", 80);
            helper.assertValueEqual(armor.getValue(), 7.2, "A50_ATTR_LEGACY the thorax failed to widen the data-pack modifier");
        }
        finally {
            restore(author);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohCorpseAttributes")
    public static void heartWidensOxygenBonus(GameTestHelper helper) {
        var author = player(helper);
        checkRelative(helper, author, author, "heart", "oxygen_bonus", Attributes.OXYGEN_BONUS, 1, 3, 1, 3, "A50_ATTR_HEART");
        checkRelative(helper, author, author, "heart", "max_absorption", Attributes.MAX_ABSORPTION,
                4, 20, 4, 20, "A50_ATTR_ABSORPTION");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohCorpseAttributes")
    public static void rightArmWidensAttackKnockback(GameTestHelper helper) {
        var author = player(helper);
        checkRelative(helper, author, author, "right_arm", "attack_knockback", Attributes.ATTACK_KNOCKBACK,
                1, 3, 1, 3, "A50_ATTR_RIGHT_ARM");
        checkRelative(helper, author, author, "right_arm", "sweeping_damage_ratio", Attributes.SWEEPING_DAMAGE_RATIO,
                0.5, 1, 0.5, 1, "A50_ATTR_SWEEPING");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohCorpseAttributes")
    public static void leftArmWidensMiningEfficiency(GameTestHelper helper) {
        var author = player(helper);
        checkRelative(helper, author, author, "left_arm", "mining_efficiency", Attributes.MINING_EFFICIENCY,
                50, 200, 0.5, 2, "A50_ATTR_LEFT_ARM");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohCorpseAttributes")
    public static void legsWidenFallDamageMultiplier(GameTestHelper helper) {
        var author = player(helper);
        for (var leg : CorpsePower.BOTH_LEGS) {
            helper.assertValueEqual(TwohCorpseLimits.forParts(id("attr/fall_damage_multiplier"), Set.of(leg)).number("min", Double.NaN),
                    -50.0, "A50_ATTR_LEGS one leg alone: " + leg);
        }
        checkRelative(helper, author, author, CorpsePower.BOTH_LEGS, "fall_damage_multiplier", Attributes.FALL_DAMAGE_MULTIPLIER,
                -50, -100, 0.5, 0, "A50_ATTR_LEGS");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohCorpseAttributes")
    public static void legsWidenMovementEfficiencyPercentages(GameTestHelper helper) {
        var author = player(helper);
        checkRelative(helper, author, author, CorpsePower.BOTH_LEGS, "movement_efficiency", Attributes.MOVEMENT_EFFICIENCY,
                50, 100, 0.5, 1, "A50_ATTR_MOVEMENT_EFFICIENCY");
        checkRelative(helper, author, author, CorpsePower.BOTH_LEGS, "water_movement_efficiency", Attributes.WATER_MOVEMENT_EFFICIENCY,
                50, 100, 0.5, 1, "A50_ATTR_WATER_MOVEMENT_EFFICIENCY");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohCorpseAttributes")
    public static void leftEyeWidensInteractionRange(GameTestHelper helper) {
        var author = player(helper);
        checkRelative(helper, author, author, "left_eye", "interaction_range", Attributes.BLOCK_INTERACTION_RANGE,
                50, 100, 6.75, 9, "A50_ATTR_LEFT_EYE");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohCorpseAttributes")
    public static void headWidensLuckAndZombieReinforcements(GameTestHelper helper) {
        var author = player(helper);
        var zombie = Objects.requireNonNull(EntityType.ZOMBIE.create(helper.getLevel()));
        var reinforcement = Objects.requireNonNull(zombie.getAttribute(Attributes.SPAWN_REINFORCEMENTS_CHANCE));
        reinforcement.setBaseValue(0);
        checkRelative(helper, author, author, "head", "luck", Attributes.LUCK, 2, 5, 2, 5, "A50_ATTR_HEAD");
        checkRelative(helper, author, zombie, "head", "spawn_reinforcements", Attributes.SPAWN_REINFORCEMENTS_CHANCE,
                0.25, 1, 0.25, 1, "A50_ATTR_ZOMBIE");
        helper.assertTrue(!LivingOverwriteHandlers.valid(author, author, definition("attr_set"), REINFORCEMENTS, 1, null),
                "A50_ATTR_ZOMBIE absolute path accepted a non-zombie target");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohCorpseAttributes")
    public static void theSameAttributeChangeCostsTheSameThroughEveryEntry(GameTestHelper helper) {
        var author = player(helper);
        // With six parts and more the percentage entry's own limit holds every change below.
        hold(author, Set.of(CorpsePower.LEFT_LEG, CorpsePower.RIGHT_LEG, TwohCorpseLimits.part("heart"),
                TwohCorpseLimits.part("spine"), TwohCorpseLimits.part("thorax"), TwohCorpseLimits.part("left_arm"),
                TwohCorpseLimits.part("right_arm")));
        // 25 souls for a quarter of the ordinary value, and twice that for what makes him stronger
        sameChange(helper, author, "movement_speed", Attributes.MOVEMENT_SPEED, 60, 120);
        sameChange(helper, author, "gravity", Attributes.GRAVITY, -25, 50);
        sameChange(helper, author, "jump_strength", Attributes.JUMP_STRENGTH, 100, 200);
        sameChange(helper, author, "max_health", Attributes.MAX_HEALTH, 50, 100);
        var knockback = Attributes.KNOCKBACK_RESISTANCE;
        helper.assertValueEqual(price(author, definition("attr/knockback_resistance"), "", 50), 100L, "Half resistance");
        helper.assertValueEqual(price(author, definition("attr_set"), name(knockback), 0.5), 100L, "Half resistance by value");
        helper.succeed();
    }

    private static void sameChange(GameTestHelper helper, ServerPlayer author, String operation, Holder<Attribute> attribute,
            double percent, long souls) {
        double value = author.getAttributeValue(attribute) * (1 + percent / 100);
        helper.assertValueEqual(price(author, definition("attr/" + operation), "", percent), souls,
                operation + " by its own entry");
        helper.assertValueEqual(price(author, definition("attr_set"), name(attribute), value), souls, operation + " by value");
        helper.assertValueEqual(price(author, definition("attr_percent"), name(attribute), percent), souls,
                operation + " by percentage");
    }

    @GameTest(template = "empty", batch = "twohCorpseAttributes")
    public static void allAttributeEntriesTogetherStayWithinOneCap(GameTestHelper helper) {
        var author = player(helper);
        hold(author, Set.of());
        capped(helper, author, "attr/movement_speed", Attributes.MOVEMENT_SPEED);
        capped(helper, author, "attr/max_health", Attributes.MAX_HEALTH);
        double limit = limit("attr/scale", "max");
        try {
            LivingOverwriteHandlers.apply(author, author, definition("attr_set"), name(Attributes.SCALE), 1000, null, 1);
            LivingOverwriteHandlers.apply(author, author, definition("attr/scale"), "", limit, null, 1);
            assertSize(helper, author, 1 + limit / 100, "the value, then the size");
        } finally {
            restore(author);
        }
        try {
            LivingOverwriteHandlers.apply(author, author, definition("attr/scale"), "", limit, null, 1);
            LivingOverwriteHandlers.apply(author, author, definition("attr_set"), name(Attributes.SCALE), 1000, null, 1);
            assertSize(helper, author, 1 + limit / 100, "the size, then the value");
        } finally {
            restore(author);
        }
        helper.succeed();
    }

    private static void capped(GameTestHelper helper, ServerPlayer author, String operation, Holder<Attribute> attribute) {
        double plain = author.getAttributeValue(attribute);
        double limit = limit(operation, "max");
        double most = plain * (1 + limit / 100);
        for (boolean valueFirst : new boolean[] {true, false}) {
            try {
                for (boolean value : new boolean[] {valueFirst, !valueFirst}) {
                    if (value) {
                        LivingOverwriteHandlers.apply(author, author, definition("attr_set"), name(attribute), 1000, null, 1);
                    } else {
                        LivingOverwriteHandlers.apply(author, author, definition(operation), "", limit, null, 1);
                    }
                }
                double reached = author.getAttributeValue(attribute);
                helper.assertTrue(Math.abs(reached - most) < 1.0E-6,
                        operation + (valueFirst ? " after" : " before") + " a value reaches " + reached + ", the cap is " + most);
            } finally {
                restore(author);
            }
        }
    }

    private static void assertSize(GameTestHelper helper, ServerPlayer author, double most, String order) {
        author.refreshDimensions();
        double size = author.getBbHeight() / 1.8;
        helper.assertTrue(Math.abs(size - most) < 1.0E-3, "By " + order + " the size reaches " + size + ", the cap is " + most);
    }

    private static double limit(String operation, String edge) {
        return TwohCorpseLimits.restrictionsEnabled()
                ? TwohCorpseLimits.forParts(id(operation), Set.of()).number(edge, Double.NaN)
                : definition(operation).magnitude().max();
    }

    private static String name(Holder<Attribute> attribute) {
        return attribute.unwrapKey().orElseThrow().location().toString();
    }

    private static void checkRelative(GameTestHelper helper, ServerPlayer author, LivingEntity target,
                                      String part, String name, Holder<Attribute> attribute,
                                      double baseMagnitude, double fullMagnitude, double baseValue, double fullValue,
                                      String assertion) {
        checkRelative(helper, author, target, Set.of(TwohCorpseLimits.part(part)), name, attribute,
                baseMagnitude, fullMagnitude, baseValue, fullValue, assertion);
    }

    private static void checkRelative(GameTestHelper helper, ServerPlayer author, LivingEntity target,
                                      Set<ResourceLocation> requisite, String name, Holder<Attribute> attribute,
                                      double baseMagnitude, double fullMagnitude, double baseValue, double fullValue,
                                      String assertion) {
        var operation = definition("attr/" + name);
        String edge = fullMagnitude < baseMagnitude ? "min" : "max";
        helper.assertValueEqual(TwohCorpseLimits.forParts(operation.id(), Set.of()).number(edge, Double.NaN),
                baseMagnitude, assertion + " initial magnitude");
        helper.assertValueEqual(TwohCorpseLimits.forParts(operation.id(), requisite).number(edge, Double.NaN),
                fullMagnitude, assertion + " matching part magnitude");

        hold(author, Set.of());
        try {
            double effective = TwohCorpseLimits.restrictionsEnabled() ? baseMagnitude : fullMagnitude;
            helper.assertValueEqual(CorpseAttributeLimits.clamp(author, target, operation, "", fullMagnitude), effective,
                    assertion + " capped magnitude");
            helper.assertValueEqual(price(author, target, operation, "", fullMagnitude),
                    price(author, target, operation, "", effective), assertion + " capped quote");
            write(helper, author, target, operation, "", fullMagnitude);
            helper.assertValueEqual(target.getAttributeValue(attribute),
                    TwohCorpseLimits.restrictionsEnabled() ? baseValue : fullValue, assertion + " initial native value");
        }
        finally {
            restore(target);
        }
        hold(author, requisite);
        try {
            write(helper, author, target, operation, "", fullMagnitude);
            helper.assertValueEqual(target.getAttributeValue(attribute), fullValue, assertion + " full native value");
        }
        finally {
            restore(target);
        }
    }

    private static ServerPlayer player(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        PowerClass.STAND.attachGet(player).setStand(TheWorldOverHeavenAddon.TWOH.get());
        return player;
    }

    @SuppressWarnings("unchecked")
    private static void hold(ServerPlayer player, Set<ResourceLocation> parts) {
        var key = ResourceLocation.fromNamespaceAndPath("rotp_d4c", "held_saint_corpse");
        var publication = (AttachmentType<Set<ResourceLocation>>) NeoForgeRegistries.ATTACHMENT_TYPES.get(key);
        if (publication != null) {
            player.setData(publication, parts);
            CorpsePower.refresh(player);
        }
    }

    private static long price(ServerPlayer author, OverwriteOperationDefinition definition, String option, double magnitude) {
        return price(author, author, definition, option, magnitude);
    }

    private static long price(ServerPlayer author, LivingEntity target, OverwriteOperationDefinition definition,
                              String option, double magnitude) {
        var order = new TwohOverwriteOrder(definition.id(), TargetMode.SELF, magnitude, "", option, false, null);
        return TwohOverwriteView.livingPrice(author, target, definition, order);
    }

    private static void restore(LivingEntity target) {
        for (var record : OverwriteStates.records(target)) {
            OverwriteStates.restore(target, record.id());
        }
    }

    private static void write(GameTestHelper helper, ServerPlayer author, LivingEntity target,
                              OverwriteOperationDefinition definition, String option, double magnitude) {
        helper.assertTrue(LivingOverwriteHandlers.apply(author, target, definition, option, magnitude, null, 100),
                "A50_ATTR_WRITE " + definition.id() + " " + option + " = " + magnitude);
    }

    private static OverwriteOperationDefinition definition(String name) {
        return Objects.requireNonNull(OverwriteDefinitions.current().operation(id(name)), name);
    }
}
