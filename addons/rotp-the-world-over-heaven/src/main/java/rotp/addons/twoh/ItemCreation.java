package rotp.addons.twoh;

import java.util.Comparator;
import java.util.Objects;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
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
import rotp.addons.twoh.overwrite.FormTrials;
import rotp.addons.twoh.overwrite.OverwriteCost;

public final class ItemCreation {
    // The picker packet still carries an interval and a count for older clients.
    private static final int PICKER_WINDOW_MINUTES = 20;
    /** Things of the story that are there once. An enchanted book is none he can have: only plain things are made (R773). */
    static final TagKey<Item> NOT_CREATABLE =
            TagKey.create(Registries.ITEM, TheWorldOverHeavenAddon.id("overwrite/not_creatable"));
    static final TagKey<Item> FORM_FORBIDDEN =
            TagKey.create(Registries.ITEM, TheWorldOverHeavenAddon.id("overwrite/form_forbidden"));
    private static final TagKey<Item> SPAWN_EGGS =
            TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("c", "spawn_eggs"));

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
        if (stack.is(NOT_CREATABLE) || spawnEgg(stack)) {
            return Refusal.SPECIAL;
        }
        return stack.is(FORM_FORBIDDEN) || !FormTrials.makes(player.server, item) ? Refusal.FORM_FORBIDDEN : null;
    }

    private static boolean spawnEgg(ItemStack stack) {
        return stack.is(SPAWN_EGGS) || stack.getItem() instanceof SpawnEggItem && BuiltInRegistries.ITEM.getTag(SPAWN_EGGS).isEmpty();
    }

    /** Whether it is no thing of a world but a tool of its makers, as a spawn egg or an operator's block: nobody makes one. Both sides. */
    public static boolean technical(Item item) {
        ItemStack stack = item.getDefaultInstance();
        return stack.is(FORM_FORBIDDEN) || spawnEgg(stack);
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
        return releaseRefusal(player, item, count) == null ? item.getDefaultInstance().copyWithCount(count) : ItemStack.EMPTY;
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
        var entries = TwohOwnedItems.ownedRawIds(player).mapToObj(BuiltInRegistries.ITEM::byId)
                .filter(Objects::nonNull)
                .filter(item -> refusal(player, item) == null)
                .map(item -> new OverwriteCreatablePayload.Entry(BuiltInRegistries.ITEM.getId(item), 0))
                .sorted(Comparator.comparingInt(OverwriteCreatablePayload.Entry::item))
                .toList();
        return new OverwriteCreatablePayload(entries, PICKER_WINDOW_MINUTES);
    }

    static long price(ServerPlayer player, Item output, int count, double scarcity) {
        double unit = Math.min(Double.MAX_VALUE, TwohConfig.value(TwohConfig.ITEM_CREATION_UNIT)
                * TwohConfig.value(TwohConfig.SOUL_COST_MULTIPLIER));
        long price = OverwriteCost.itemCreationPrice(unit, scarcity, output.getDefaultInstance().getRarity().name(),
                0, count);
        for (var entry : TwohItemScarcity.unpacked(player.server, output).entrySet()) {
            Item component = entry.getKey();
            int units = VanillaUnpacking.quantity(count, entry.getValue());
            long unpackedPrice = OverwriteCost.unpackedItemCreationPrice(unit,
                    TwohItemScarcity.value(player.server, component), component.getDefaultInstance().getRarity().name(),
                    0, units);
            price = Math.max(price, unpackedPrice);
        }
        return price;
    }
}
