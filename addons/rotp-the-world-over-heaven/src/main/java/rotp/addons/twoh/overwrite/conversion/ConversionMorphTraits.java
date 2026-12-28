package rotp.addons.twoh.overwrite.conversion;

import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.FlyingMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.FlyingAnimal;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import rotp.core.util.mc.entitysubtype.EntitySubtype;
import rotp.core.util.mc.entitysubtype.EntityTypeToInstance;

@EventBusSubscriber(modid = "rotp_twoh")
public final class ConversionMorphTraits {
    private static final ResourceLocation FILE = ResourceLocation.fromNamespaceAndPath(
            "rotp_twoh", "rotp_twoh/overwrite/conversion/traits.json");
    private static final TagKey<EntityType<?>> FLIGHT_TAG = TagKey.create(Registries.ENTITY_TYPE,
            ResourceLocation.fromNamespaceAndPath("rotp_twoh", "overwrite/morph_flight"));

    enum Trait { FLIGHT, WATER_BREATHING, FIRE_IMMUNITY, FALL_IMMUNITY, FREEZE_IMMUNITY }

    private enum FlyingClass {
        FLYING_MOB(FlyingMob.class), FLYING_ANIMAL(FlyingAnimal.class);

        final Class<?> type;

        FlyingClass(Class<?> type) {
            this.type = type;
        }
    }

    private record Rule(Set<ResourceLocation> types, List<TagKey<EntityType<?>>> tags,
                        Set<FlyingClass> classes, boolean useNative) {}

    private static final Map<Trait, Rule> DEFAULTS = Map.of(
            Trait.FLIGHT, new Rule(Set.of(ResourceLocation.withDefaultNamespace("bat"),
                    ResourceLocation.withDefaultNamespace("blaze"), ResourceLocation.withDefaultNamespace("vex")),
                    List.of(FLIGHT_TAG), Set.of(FlyingClass.FLYING_MOB, FlyingClass.FLYING_ANIMAL), true),
            Trait.WATER_BREATHING, tagged(EntityTypeTags.CAN_BREATHE_UNDER_WATER),
            Trait.FIRE_IMMUNITY, new Rule(Set.of(), List.of(), Set.of(), true),
            Trait.FALL_IMMUNITY, tagged(EntityTypeTags.FALL_DAMAGE_IMMUNE),
            Trait.FREEZE_IMMUNITY, tagged(EntityTypeTags.FREEZE_IMMUNE_ENTITY_TYPES));
    private static volatile Map<Trait, Rule> rules = DEFAULTS;

    private ConversionMorphTraits() {}

    /** Whether a player in this form flies. */
    public static boolean flies(ServerPlayer player, EntityType<?> type) {
        return grants(player, type, Trait.FLIGHT);
    }

    static boolean grants(ServerPlayer player, EntityType<?> type, Trait trait) {
        String id = trait.name().toLowerCase(Locale.ROOT);
        return rotp.addons.twoh.overwrite.conversion.species.MorphSpecies.resolve(player.serverLevel(), type)
                .trait(id).isPresent();
    }

    public static boolean legacyGrants(EntityType<?> type, String id, Entity sample) {
        return legacyGrants(type, Trait.valueOf(id.toUpperCase(Locale.ROOT)), sample);
    }

    private static boolean legacyGrants(EntityType<?> type, Trait trait, Entity sample) {
        Rule rule = rules.get(trait);
        if (rule.types().contains(EntityType.getKey(type))) {
            return true;
        }
        for (var tag : rule.tags()) {
            if (type.is(tag)) {
                return true;
            }
        }
        if (rule.useNative() && nativeTrait(type, trait)) {
            return true;
        }
        if (!rule.classes().isEmpty()) {
            for (var kind : rule.classes()) {
                if (kind.type.isInstance(sample)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean nativeTrait(EntityType<?> type, Trait trait) {
        return switch (trait) {
            case FLIGHT -> {
                var attributes = ConversionMorphs.defaults(type);
                yield attributes != null && attributes.hasAttribute(Attributes.FLYING_SPEED)
                        && attributes.getValue(Attributes.FLYING_SPEED) > 0;
            }
            case FIRE_IMMUNITY -> type.fireImmune();
            default -> false;
        };
    }

    private static Rule tagged(TagKey<EntityType<?>> tag) {
        return new Rule(Set.of(), List.of(tag), Set.of(), false);
    }

    @SubscribeEvent
    public static void onReloadListeners(AddReloadListenerEvent event) {
        event.addListener(new Loader());
    }

    private static final class Loader extends SimplePreparableReloadListener<Map<Trait, Rule>> {
        @Override
        protected Map<Trait, Rule> prepare(ResourceManager manager, ProfilerFiller profiler) {
            var resource = manager.getResource(FILE);
            if (resource.isEmpty()) {
                return DEFAULTS;
            }
            try (var reader = resource.get().openAsReader()) {
                var json = GsonHelper.convertToJsonObject(JsonParser.parseReader(reader), FILE.toString());
                Map<Trait, Rule> prepared = new EnumMap<>(DEFAULTS);
                for (var entry : json.entrySet()) {
                    Trait trait = Trait.valueOf(entry.getKey().toUpperCase(Locale.ROOT));
                    var value = GsonHelper.convertToJsonObject(entry.getValue(), entry.getKey());
                    prepared.put(trait, parseRule(value, DEFAULTS.get(trait)));
                }
                return Map.copyOf(prepared);
            } catch (IOException | RuntimeException exception) {
                LogUtils.getLogger().error("[TWOH-OVERWRITE] Cannot load morph traits from {}", FILE, exception);
                return rules;
            }
        }

        private static Rule parseRule(JsonObject json, Rule fallback) {
            Set<ResourceLocation> types = json.has("types")
                    ? Set.copyOf(strings(json, "types").stream().map(ResourceLocation::parse).toList()) : fallback.types();
            List<TagKey<EntityType<?>>> tags = json.has("tags") ? strings(json, "tags").stream()
                    .map(name -> TagKey.create(Registries.ENTITY_TYPE, ResourceLocation.parse(name))).toList() : fallback.tags();
            Set<FlyingClass> classes = json.has("classes") ? Set.copyOf(strings(json, "classes").stream()
                    .map(name -> FlyingClass.valueOf(name.toUpperCase(Locale.ROOT))).toList()) : fallback.classes();
            return new Rule(types, tags, classes, GsonHelper.getAsBoolean(json, "use_native", fallback.useNative()));
        }

        private static List<String> strings(JsonObject json, String key) {
            List<String> values = new ArrayList<>();
            for (var element : GsonHelper.getAsJsonArray(json, key)) {
                values.add(GsonHelper.convertToString(element, key));
            }
            return values;
        }

        @Override
        protected void apply(Map<Trait, Rule> prepared, ResourceManager manager, ProfilerFiller profiler) {
            rules = prepared;
        }
    }
}
