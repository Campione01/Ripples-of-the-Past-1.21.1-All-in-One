package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.WeakHashMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.mojang.logging.LogUtils;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import org.slf4j.Logger;
import rotp.addons.twoh.net.ScarcityPayload;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteLootScarcity;
import rotp.addons.twoh.overwrite.OverwriteNativeScarcity;
import rotp.addons.twoh.overwrite.OverwriteOreScarcity;
import rotp.addons.twoh.overwrite.OverwriteScarcity;
import rotp.addons.twoh.overwrite.OverwriteScarcity.Value;

final class TwohItemScarcity {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<MinecraftServer, Data> VALUES = new WeakHashMap<>();

    private TwohItemScarcity() {}

    static void register(IEventBus bus) {
        bus.addListener(TwohItemScarcity::started);
        bus.addListener(EventPriority.HIGH, TwohItemScarcity::datapacks);
    }

    private static void started(ServerStartedEvent event) {
        VALUES.computeIfAbsent(event.getServer(), TwohItemScarcity::build);
    }

    private static void datapacks(OnDatapackSyncEvent event) {
        if (event.getPlayer() == null) {
            var server = event.getPlayerList().getServer();
            VALUES.put(server, build(server));
        }
    }

    private static Data build(MinecraftServer server) {
        var registries = server.registryAccess();
        var enchantments = registries.registryOrThrow(Registries.ENCHANTMENT);
        var resources = server.getResourceManager();
        var tuning = OverwriteDefinitions.current().tuning();
        var cost = new OverwriteCost(tuning);
        var skipped = new TreeSet<String>();
        var overrides = OverwriteScarcity.nativeOverrides(resources, enchantments, skipped::add);
        var baseEntities = OverwriteNativeScarcity.entityValues(registries, cost, overrides.entities(), skipped::add);
        var ore = OverwriteOreScarcity.estimate(registries, tuning, skipped::add);
        var loot = OverwriteLootScarcity.build(server, cost, baseEntities, skipped::add);
        var oreItems = new HashMap<>(ore.items());
        ore.blocks().forEach((blockId, scarcity) -> {
            var block = BuiltInRegistries.BLOCK.get(blockId);
            var drops = loot.outputsByTable().get(block.getLootTable().location());
            if (drops != null) {
                drops.keySet().forEach(item -> oreItems.merge(item, scarcity, Math::min));
            }
        });

        var sources = new OverwriteScarcity.Sources(ore.blocks(), oreItems, loot.items());
        var main = OverwriteScarcity.build(resources, server.getRecipeManager().getRecipes(),
                registries, tuning, Set.of(), sources, skipped::add);
        var entities = OverwriteNativeScarcity.withItemMappings(baseEntities, main);
        var enchant = OverwriteNativeScarcity.enchantmentValues(registries, cost, overrides.enchantments(), skipped::add);
        skipped.forEach(line -> LOGGER.debug("TWOH scarcity skipped input: {}", line));
        var counts = Stream.of(main.blocks(), main.items(), entities, enchant)
                .flatMap(values -> values.values().stream())
                .collect(Collectors.groupingBy(Value::layer, TreeMap::new, Collectors.counting()));
        LOGGER.info("TWOH scarcity counts by source: {} ({} unsupported inputs)", counts, skipped.size());
        var payload = new ScarcityPayload(valuesById(BuiltInRegistries.BLOCK, main.blocks(), 3),
                valuesById(BuiltInRegistries.ITEM, main.items(), 1), valuesById(BuiltInRegistries.ENTITY_TYPE, entities, 5),
                valuesById(enchantments, enchant, 1));
        return new Data(main, entities, enchant, payload, VanillaUnpacking.build(server));
    }

    private static <T> List<Double> valuesById(Registry<T> registry, Map<ResourceLocation, Value> values, double missing) {
        int maxId = registry.stream().mapToInt(registry::getId).max().orElse(-1);
        var byRawId = new ArrayList<>(Collections.nCopies(maxId + 1, missing));
        for (var entry : registry.entrySet()) {
            int index = registry.getId(entry.getValue());
            var value = values.get(entry.getKey().location());
            if (index >= 0 && value != null) {
                byRawId.set(index, value.value());
            }
        }
        return List.copyOf(byRawId);
    }

    private static Data data(MinecraftServer server) {
        return VALUES.computeIfAbsent(server, TwohItemScarcity::build);
    }

    static OverwriteScarcity.Snapshot snapshot(MinecraftServer server) {
        return data(server).main();
    }

    static double value(MinecraftServer server, Item item) {
        return snapshot(server).item(item).value();
    }

    static double blockValue(MinecraftServer server, Block block) {
        return data(server).main().block(block).value();
    }

    static double entityValue(MinecraftServer server, ResourceLocation id) {
        var value = data(server).entities().get(id);
        return value == null ? 5 : value.value();
    }


    static double enchantment(MinecraftServer server, ResourceLocation id) {
        var value = data(server).enchantments().get(id);
        return value == null ? 1 : value.value();
    }

    static Map<Item, Integer> unpacked(MinecraftServer server, Item item) {
        return data(server).unpacking().getOrDefault(item, Map.of());
    }


    static ScarcityPayload payload(MinecraftServer server) {
        return data(server).payload();
    }

    static int report(CommandSourceStack source, ResourceLocation id) {
        var data = data(source.getServer());
        int count = print(source, id, "block", data.main().blocks().get(id));
        count += print(source, id, "item", data.main().items().get(id));
        count += print(source, id, "entity_type", data.entities().get(id));
        count += print(source, id, "enchantment", data.enchantments().get(id));
        if (count == 0) {
            source.sendFailure(Component.translatable("commands.rotp_twoh.scarcity.missing", id.toString()));
        }
        return count;
    }

    private static int print(CommandSourceStack source, ResourceLocation id, String kind, Value value) {
        if (value == null) {
            return 0;
        }
        source.sendSuccess(() -> Component.translatable("commands.rotp_twoh.scarcity.value",
                id.toString(), kind, value.value(), value.layer().name().toLowerCase(Locale.ROOT)), false);
        return 1;
    }

    private record Data(OverwriteScarcity.Snapshot main, Map<ResourceLocation, Value> entities,
                        Map<ResourceLocation, Value> enchantments, ScarcityPayload payload,
                        Map<Item, Map<Item, Integer>> unpacking) {}
}
