package rotp.addons.twoh;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.WeakHashMap;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.net.OverwriteCreatablePayload;
import rotp.addons.twoh.overwrite.OverwriteCost;

final class ItemCreation {
    static final int DEFAULT_WINDOW_MINUTES = 20;
    static final TagKey<Item> NOT_CREATABLE =
            TagKey.create(Registries.ITEM, TheWorldOverHeavenAddon.id("overwrite/not_creatable"));
    static final TagKey<Item> FORM_FORBIDDEN =
            TagKey.create(Registries.ITEM, TheWorldOverHeavenAddon.id("overwrite/form_forbidden"));
    private static final TagKey<Item> SPAWN_EGGS =
            TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("c", "spawn_eggs"));

    private static final Map<MinecraftServer, Map<UUID, Window>> WINDOWS = new WeakHashMap<>();

    private ItemCreation() {}

    enum Refusal { NOT_OWNED, TOO_RARE, SPECIAL, FORM_FORBIDDEN, INVALID_COUNT }

    static @Nullable Refusal refusal(ServerPlayer player, Item item) {
        ItemStack stack = item.getDefaultInstance();
        if (StandProof.protects(stack)) {
            return Refusal.SPECIAL;
        }
        if (item == Items.AIR || !TwohOwnedItems.contains(player, item)) {
            return Refusal.NOT_OWNED;
        }
        if (stack.getRarity() == Rarity.EPIC) {
            return Refusal.TOO_RARE;
        }
        if (stack.is(NOT_CREATABLE) || stack.is(SPAWN_EGGS)
                || (item instanceof SpawnEggItem && BuiltInRegistries.ITEM.getTag(SPAWN_EGGS).isEmpty())) {
            return Refusal.SPECIAL;
        }
        return stack.is(FORM_FORBIDDEN) ? Refusal.FORM_FORBIDDEN : null;
    }

    static @Nullable Refusal releaseRefusal(ServerPlayer player, Item item, int count) {
        Refusal refusal = refusal(player, item);
        if (refusal != null) {
            return refusal;
        }
        return count < 1 || count > item.getDefaultInstance().getMaxStackSize()
                ? Refusal.INVALID_COUNT : null;
    }

    static ItemStack releaseStack(ServerPlayer player, Item item, int count) {
        return releaseRefusal(player, item, count) == null ? new ItemStack(item, count) : ItemStack.EMPTY;
    }

    /** The same item key serves both form routes. Itemless blocks retain their separate form rules and price. */
    static @Nullable Item blockItem(Block block) {
        Item item = block.asItem();
        return item == Items.AIR ? null : item;
    }

    static @Nullable Refusal blockRefusal(ServerPlayer player, Block block) {
        Item item = blockItem(block);
        return item == null ? null : refusal(player, item);
    }

    static OverwriteCreatablePayload picker(ServerPlayer player) {
        return picker(player, window(player), player.server.overworld().getGameTime(),
                TwohConfig.value(TwohConfig.ITEM_CREATION_WINDOW_MINUTES));
    }

    static long price(ServerPlayer player, Item output, int count, double scarcity) {
        var window = window(player);
        long now = player.server.overworld().getGameTime();
        int minutes = TwohConfig.value(TwohConfig.ITEM_CREATION_WINDOW_MINUTES);
        double unit = Math.min(Double.MAX_VALUE, TwohConfig.value(TwohConfig.ITEM_CREATION_UNIT)
                * TwohConfig.value(TwohConfig.SOUL_COST_MULTIPLIER));
        long price = OverwriteCost.itemCreationPrice(unit, scarcity, output.getDefaultInstance().getRarity().name(),
                window.createdInWindow(output, now, minutes), count);
        for (var entry : TwohItemScarcity.unpacked(player.server, output).entrySet()) {
            Item component = entry.getKey();
            int units = VanillaUnpacking.quantity(count, entry.getValue());
            long unpackedPrice = OverwriteCost.unpackedItemCreationPrice(unit,
                    TwohItemScarcity.value(player.server, component), component.getDefaultInstance().getRarity().name(),
                    window.createdInWindow(component, now, minutes), units);
            price = Math.max(price, unpackedPrice);
        }
        return price;
    }

    static void recordCreation(ServerPlayer player, Item output, int count) {
        var window = window(player);
        long now = player.server.overworld().getGameTime();
        int minutes = TwohConfig.value(TwohConfig.ITEM_CREATION_WINDOW_MINUTES);
        window.record(output, count, now, minutes);
        // Account for what the player can unpack in the same window, independent of when they use a crafting grid.
        TwohItemScarcity.unpacked(player.server, output).forEach((component, units) ->
                window.record(component, VanillaUnpacking.quantity(count, units), now, minutes));
    }


    private static Window window(ServerPlayer player) {
        return WINDOWS.computeIfAbsent(player.server, unused -> new HashMap<>())
                .computeIfAbsent(player.getUUID(), unused -> new Window());
    }

    static OverwriteCreatablePayload picker(ServerPlayer player, Window window, long now, int windowMinutes) {
        var entries = TwohOwnedItems.ownedRawIds(player).mapToObj(BuiltInRegistries.ITEM::byId)
                .filter(Objects::nonNull)
                .filter(item -> refusal(player, item) == null)
                .map(item -> new OverwriteCreatablePayload.Entry(
                        BuiltInRegistries.ITEM.getId(item), window.createdInWindow(item, now, windowMinutes)))
                .sorted(Comparator.comparingInt(OverwriteCreatablePayload.Entry::item))
                .toList();
        return new OverwriteCreatablePayload(entries, windowMinutes);
    }

    /** Hold one per player UUID on the server. Use overworld game ticks and record only committed creation. */
    static final class Window {
        private final Map<Item, ArrayDeque<Creation>> creations = new HashMap<>();

        int createdInWindow(Item item, long now, int windowMinutes) {
            if (windowMinutes < 1) {
                throw new IllegalArgumentException("Creation window must be positive");
            }
            var entries = creations.get(item);
            if (entries == null) {
                return 0;
            }
            long cutoff = now - 1_200L * windowMinutes;
            while (!entries.isEmpty() && entries.getFirst().tick() <= cutoff) {
                entries.removeFirst();
            }
            if (entries.isEmpty()) {
                creations.remove(item);
                return 0;
            }
            long count = 0;
            for (Creation entry : entries) {
                count += entry.count();
                if (count >= Integer.MAX_VALUE) {
                    return Integer.MAX_VALUE;
                }
            }
            return (int) count;
        }

        void record(Item item, int count, long now, int windowMinutes) {
            if (count < 1) {
                throw new IllegalArgumentException("Creation count must be positive");
            }
            createdInWindow(item, now, windowMinutes);
            creations.computeIfAbsent(item, unused -> new ArrayDeque<>()).addLast(new Creation(now, count));
        }

        private record Creation(long tick, int count) {}
    }
}
