package rotp.addons.twoh;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.mojang.logging.LogUtils;
import net.minecraft.Util;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import rotp.addons.twoh.net.ScarcityPayload;
import rotp.addons.twoh.overwrite.LootTableJson;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteLootScarcity;
import rotp.addons.twoh.overwrite.OverwriteNativeScarcity;
import rotp.addons.twoh.overwrite.OverwriteOreScarcity;
import rotp.addons.twoh.overwrite.OverwriteScarcity;
import rotp.addons.twoh.overwrite.OverwriteScarcity.Value;
import rotp.addons.twoh.overwrite.ScarcityRecipe;
import rotp.addons.twoh.overwrite.SkippedInputs;
import rotp.addons.twoh.overwrite.TickShare;

final class TwohItemScarcity {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long READ_NANOS_PER_TICK = 8_000_000;
    private static final BooleanSupplier ALL_AT_ONCE = () -> true;
    private static final Map<MinecraftServer, Build> VALUES = new WeakHashMap<>();

    private TwohItemScarcity() {}

    static void register(IEventBus bus) {
        bus.addListener(TwohItemScarcity::started);
        bus.addListener(ServerTickEvent.Post.class, TwohItemScarcity::deliver);
        bus.addListener(ServerStoppedEvent.class, event -> VALUES.remove(event.getServer()));
    }

    private static void started(ServerStartedEvent event) {
        reloaded(event.getServer());
    }

    /** After a /reload, once its definitions count: the table goes by their tuning. */
    static void reloaded(MinecraftServer server) {
        VALUES.put(server, new Build(server));
    }

    // Only the server thread sees the current build and its recipients. A replaced future owns only its inputs.
    private static final class Build {
        private final Set<UUID> waiting = new HashSet<>();
        private Reading reading;
        private CompletableFuture<Data> result;

        Build(MinecraftServer server) {
            reading = new Reading(server);
        }

        void advance(BooleanSupplier more) {
            try {
                var inputs = reading.advance(more);
                if (inputs == null) return;
                result = CompletableFuture.supplyAsync(() -> inputs.build(true), Util.backgroundExecutor())
                        .exceptionally(Build::failed);
            } catch (RuntimeException failure) {
                result = CompletableFuture.completedFuture(failed(failure));
            }
            reading = null;
        }

        private static Data failed(Throwable failure) {
            LOGGER.error("TWOH scarcity build failed, rebuilding on the server at first use", failure);
            return null;
        }
    }

    static void sendWhenReady(ServerPlayer player) {
        var build = VALUES.computeIfAbsent(player.server, Build::new);
        var ready = build.result == null ? null : build.result.getNow(null);
        if (ready == null) {
            build.waiting.add(player.getUUID());
        } else {
            build.waiting.remove(player.getUUID());
            TwohPayloads.send(player, ready.payload());
        }
    }

    private static void deliver(ServerTickEvent.Post tick) {
        var server = tick.getServer();
        var build = VALUES.get(server);
        if (build == null) return;
        if (build.reading != null) build.advance(TickShare.of(tick, READ_NANOS_PER_TICK));
        if (build.result == null || build.waiting.isEmpty()) return;
        var ready = build.result.getNow(null);
        if (ready == null) return;
        for (var id : build.waiting) {
            var player = server.getPlayerList().getPlayer(id);
            if (player != null) TwohPayloads.send(player, ready.payload());
        }
        build.waiting.clear();
    }

    static Inputs read(MinecraftServer server) {
        return new Reading(server).advance(ALL_AT_ONCE);
    }

    /** Each stage queues its elements before the next stage may consume its results. */
    private static final class Reading {
        private final ArrayDeque<Runnable> stages = new ArrayDeque<>();
        private final ArrayDeque<Runnable> work = new ArrayDeque<>();
        private Supplier<Inputs> finish;
        private long nanos;
        private long longestNanos;

        Reading(MinecraftServer server) {
            stages.add(() -> plan(server));
        }

        private <T> Supplier<T> stage(Supplier<T> read) {
            class Part { T value; }
            var part = new Part();
            stages.add(() -> part.value = read.get());
            return () -> part.value;
        }

        Inputs advance(BooleanSupplier more) {
            do {
                long start = System.nanoTime();
                (work.isEmpty() ? stages : work).remove().run();
                long spent = System.nanoTime() - start;
                nanos += spent;
                longestNanos = Math.max(longestNanos, spent);
            } while ((!stages.isEmpty() || !work.isEmpty()) && more.getAsBoolean());
            return stages.isEmpty() && work.isEmpty() ? finish.get() : null;
        }

        private void plan(MinecraftServer server) {
            var registries = server.registryAccess();
            var enchantments = registries.registryOrThrow(Registries.ENCHANTMENT);
            var tuning = OverwriteDefinitions.current().tuning();
            var cost = new OverwriteCost(tuning);
            var skipped = new SkippedInputs();
            var rules = stage(() -> OverwriteScarcity.Rules.read(server.getResourceManager(), skipped));
            var recipes = stage(() -> ScarcityRecipe.read(server.getRecipeManager().getRecipes(), registries, skipped, work::add));
            var overrides = stage(() -> OverwriteScarcity.nativeOverrides(rules.get(), enchantments));
            var entities = stage(() -> OverwriteNativeScarcity.entityValues(registries, cost, overrides.get().entities(), skipped, work::add));
            var deposits = stage(() -> OverwriteOreScarcity.estimate(registries, tuning, skipped, work::add));
            var ore = stage(() -> deposits.get().get());
            var placed = stage(() -> NaturalAcquisition.placedBlocks(registries, server, ore.get(), skipped, work::add));
            var tables = stage(() -> new LootTableJson(server, placed.get().tables()));
            var drops = stage(() -> OverwriteLootScarcity.build(tables.get(),
                    recipes.get().stream().map(ScarcityRecipe.Unresolved::recipe).toList(), cost, entities.get(), skipped, work::add));
            var loot = stage(() -> drops.get().get());
            var prices = stage(() -> new HashMap<>(loot.get().items()));
            var natural = stage(() -> placed.get().evidence(server, tables.get(), loot.get(), prices.get(), cost, work::add));
            var sources = stage(() -> sources(ore.get(), loot.get(), prices.get()));
            var main = stage(() -> OverwriteScarcity.prepare(rules.get(), tuning, natural.get().keySet(), sources.get(), work::add));
            var enchant = stage(() -> OverwriteNativeScarcity.enchantmentValues(registries, cost, overrides.get().enchantments(), skipped));
            var enchantIds = stage(() -> valuesById(enchantments, enchant.get(), 1));
            var metals = stage(VanillaUnpacking.Metals::read);
            finish = () -> new Inputs(main.get(), recipes.get(), entities.get(), enchant.get(), enchantIds.get(), metals.get(), skipped, nanos, longestNanos);
        }
    }

    private static OverwriteScarcity.Sources sources(OverwriteOreScarcity.Estimates ore, OverwriteLootScarcity.Snapshot loot,
            Map<ResourceLocation, Double> lootItems) {
        var oreItems = new HashMap<>(ore.items());
        ore.blocks().forEach((blockId, scarcity) -> {
            var block = BuiltInRegistries.BLOCK.get(blockId);
            var drops = loot.outputsByTable().get(block.getLootTable().location());
            if (drops != null) {
                drops.keySet().forEach(item -> oreItems.merge(item, scarcity, Math::min));
            }
        });
        var prices = new OverwriteLootScarcity.Snapshot(lootItems, loot.outputsByTable());
        return new OverwriteScarcity.Sources(ore.blocks(), oreItems, prices.items());
    }

    record Inputs(OverwriteScarcity.Inputs pricing, List<ScarcityRecipe.Unresolved> recipes,
            Map<ResourceLocation, Value> baseEntities, Map<ResourceLocation, Value> enchant,
            List<Double> enchantIds, VanillaUnpacking.Metals metals, SkippedInputs skipped, long serverNanos,
            long longestNanos) {
        Data build(boolean worker) {
            long start = System.nanoTime();
            var resolved = ScarcityRecipe.resolve(recipes);
            var main = pricing.build(resolved);
            var data = finish(main, resolved);
            var counts = Stream.of(main.blocks(), main.items(), data.entities(), enchant)
                    .flatMap(values -> values.values().stream())
                    .collect(Collectors.groupingBy(Value::layer, TreeMap::new, Collectors.counting()));
            long elapsed = System.nanoTime() - start;
            LOGGER.info("TWOH scarcity counts by source: {} ({}) server={} ms (longest piece {} ms) worker={} ms", counts, skipped,
                    (serverNanos + (worker ? 0 : elapsed)) / 1_000_000.0, longestNanos / 1_000_000.0, worker ? elapsed / 1_000_000.0 : 0);
            return data;
        }

        Data finish(OverwriteScarcity.Snapshot main, List<ScarcityRecipe> resolved) {
            var entities = OverwriteNativeScarcity.withItemMappings(baseEntities, main);
            var payload = new ScarcityPayload(valuesById(BuiltInRegistries.BLOCK, main.blocks(), 3),
                    valuesById(BuiltInRegistries.ITEM, main.items(), 1), valuesById(BuiltInRegistries.ENTITY_TYPE, entities, 5),
                    enchantIds);
            return new Data(main, entities, enchant, payload, VanillaUnpacking.build(resolved, metals));
        }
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

    static boolean finished(MinecraftServer server) {
        var build = VALUES.get(server);
        return build.result != null && build.result.isDone();
    }

    static boolean partlyRead(MinecraftServer server) {
        var reading = VALUES.get(server).reading;
        return reading != null && reading.nanos > 0;
    }

    static Data completed(MinecraftServer server) {
        var build = VALUES.computeIfAbsent(server, Build::new);
        if (build.reading != null) build.advance(ALL_AT_ONCE);
        return build.result.join();
    }

    private static Data data(MinecraftServer server) {
        var data = completed(server);
        if (data == null) {
            data = read(server).build(false);
            VALUES.get(server).result = CompletableFuture.completedFuture(data);
        }
        return data;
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

    record Data(OverwriteScarcity.Snapshot main, Map<ResourceLocation, Value> entities,
                        Map<ResourceLocation, Value> enchantments, ScarcityPayload payload,
                        Map<Item, Map<Item, Integer>> unpacking) {}
}
