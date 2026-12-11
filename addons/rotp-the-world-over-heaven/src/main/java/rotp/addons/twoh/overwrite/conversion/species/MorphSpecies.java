package rotp.addons.twoh.overwrite.conversion.species;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import rotp.addons.twoh.overwrite.conversion.ConversionMorphs;
import rotp.core.api.entity.PlayerForms;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.mc.entitysubtype.EntitySubtype;
import rotp.core.util.mc.entitysubtype.EntityTypeToInstance;

@EventBusSubscriber(modid = "rotp_twoh")
public final class MorphSpecies {
    private static final FileToIdConverter FILES = FileToIdConverter.json("rotp_twoh/overwrite/species");
    private static final org.slf4j.Logger LOGGER = LogUtils.getLogger();
    private static final Map<MinecraftServer, Cache> CACHE = new WeakHashMap<>();
    private static volatile Snapshot snapshot = new Snapshot(0, List.of());

    private MorphSpecies() {}

    private record Snapshot(long revision, List<LoadedRule> rules) {}
    private record LoadedRule(int priority, ResourceLocation resource, SpeciesSchema.Rule rule) {}

    private record Cache(long revision, Map<EntityType<?>, SpeciesProfile> profiles) {}

    /** The server's form, excluding physical vessels and forms owned by another provider. */
    public static Optional<ActiveMorph> active(ServerPlayer player) {
        return PlayerForms.form(player).filter(form -> ConversionMorphs.SOURCE.equals(form.source()))
                .map(form -> new ActiveMorph(form.entityType(), resolve(player.serverLevel(), form.entityType())))
                .filter(form -> form.profile().allowed());
    }

    public static long revision(ServerLevel level) {
        return snapshot.revision();
    }

    public static SpeciesProfile resolve(ServerLevel level, EntityType<?> type) {
        Snapshot data = snapshot;
        Cache cache = CACHE.get(level.getServer());
        if (cache == null || cache.revision() != data.revision()) {
            cache = new Cache(data.revision(), new HashMap<>());
            CACHE.put(level.getServer(), cache);
        }
        return cache.profiles().computeIfAbsent(type, key -> resolve(level, key, data.rules()));
    }

    private static SpeciesProfile resolve(ServerLevel level, EntityType<?> type, List<LoadedRule> rules) {
        String refusal = switch (EntityType.getKey(type).toString()) {
            case "minecraft:armor_stand" -> "object_vessel";
            case "minecraft:giant", "minecraft:ender_dragon", "minecraft:player" -> "forbidden";
            default -> type.is(SpeciesInference.tag("rotp_twoh:overwrite/morph_forbidden")) ? "forbidden"
                    : !type.canSummon() || !DefaultAttributes.hasSupplier(type) ? "not_living" : "";
        };
        LivingEntity sample = null;
        if (refusal.isEmpty()) {
            try {
                var probe = EntityTypeToInstance.getEntityInstance(EntitySubtype.base(type), level);
                if (probe instanceof LivingEntity living && !(probe instanceof StandEntity)) sample = living;
                else refusal = "not_living";
            } catch (RuntimeException exception) {
                LOGGER.warn("Cannot sample morph species {}", EntityType.getKey(type), exception);
                refusal = "sample_failed";
            }
        }
        var base = SpeciesInference.base(level, type, sample, refusal);
        var traits = new LinkedHashMap<>(base.traits());
        var weaknesses = new LinkedHashMap<>(base.weaknesses());
        var abilities = new EnumMap<AbilitySlot, SpeciesAbility>(AbilitySlot.class);
        SpeciesRelations relations = base.relations();
        for (var layer : rules) {
            SpeciesSchema.Rule rule = layer.rule();
            if (!SpeciesRelations.matches(rule.selectors(), type)) continue;
            if (rule.replace()) {
                traits.clear();
                weaknesses.clear();
                abilities.clear();
                relations = SpeciesRelations.EMPTY;
            }
            traits.putAll(rule.traits());
            weaknesses.putAll(rule.weaknesses());
            abilities.putAll(rule.abilities());
            relations = relations.merge(rule.relations());
        }
        return new SpeciesProfile(base.entityId(), base.allowed(), base.refusal(), traits, weaknesses, relations, abilities);
    }

    @SubscribeEvent
    public static void onReloadListeners(AddReloadListenerEvent event) {
        event.addListener(new Loader());
    }

    static final class Loader extends SimplePreparableReloadListener<List<LoadedRule>> {
        @Override
        protected List<LoadedRule> prepare(ResourceManager manager, ProfilerFiller profiler) {
            var packs = manager.listPacks().map(PackResources::packId).toList();
            var valid = new ArrayList<LoadedRule>();
            FILES.listMatchingResourceStacks(manager).forEach((file, stack) -> {
                ResourceLocation id = FILES.fileToId(file);
                for (var resource : stack) {
                    try (var reader = resource.openAsReader()) {
                        JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
                        valid.add(new LoadedRule(packs.indexOf(resource.sourcePackId()), id, SpeciesSchema.parse(id, json)));
                    } catch (IOException | RuntimeException exception) {
                        LOGGER.error("Rejected morph species file {} from {}: {}", file, resource.sourcePackId(), exception.getMessage());
                    }
                }
            });
            valid.sort(Comparator.comparingInt(LoadedRule::priority).thenComparing(LoadedRule::resource));
            return List.copyOf(valid);
        }

        @Override
        protected void apply(List<LoadedRule> rules, ResourceManager manager, ProfilerFiller profiler) {
            snapshot = new Snapshot(snapshot.revision() + 1, rules);
        }
    }
}
