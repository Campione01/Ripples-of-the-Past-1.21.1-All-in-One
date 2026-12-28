package rotp.addons.twoh;

import java.util.Set;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackLinkedSet;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteCost.ItemRarity;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.core.api.overwrite.Refusal.Code;

/**
 * What things and blocks are worth when they come back out of a past, and which of them one can write: by the rules that hold
 * for making and changing them. Prices are in souls before the server's multipliers.
 */
public final class TwohPastMaterials {
    private TwohPastMaterials() {}

    /** To make all of this anew, with its enchantments and with what is in it. */
    public static double price(MinecraftServer server, ItemStack stack) {
        return price(server, stack, ItemStackLinkedSet.createTypeAndComponentsSet());
    }

    /** @param around the boxes that this lies in: one that shows a store elsewhere can lie in itself, and is made once */
    private static double price(MinecraftServer server, ItemStack stack, Set<ItemStack> around) {
        if (stack.isEmpty() || !around.add(stack)) return 0;
        var costs = new OverwriteCost(OverwriteDefinitions.current().tuning());
        double souls = price(server, stack.getItem(), stack.getCount());
        for (var enchantment : EnchantmentHelper.getEnchantmentsForCrafting(stack).entrySet()) {
            ResourceLocation id = enchantment.getKey().unwrapKey().orElseThrow().location();
            souls += costs.enchantItem(rarity(stack.getItem()), TwohItemScarcity.enchantment(server, id), enchantment.getIntValue(), 1).rawSouls();
        }
        double within = StackContents.of(stack).stream().mapToDouble(held -> price(server, held, around)).sum();
        around.remove(stack);
        return souls + stack.getCount() * within;
    }

    public static double price(MinecraftServer server, Block block) {
        Item item = ItemCreation.blockItem(block);
        return item != null ? price(server, item, 1)
                : OverwriteCost.itemCreationPrice(unit(), TwohItemScarcity.blockValue(server, block), ItemRarity.COMMON.name(), 0, 1);
    }

    private static double price(MinecraftServer server, Item item, int count) {
        double souls = OverwriteCost.itemCreationPrice(unit(), TwohItemScarcity.value(server, item), rarity(item).name(), 0, count);
        for (var part : TwohItemScarcity.unpacked(server, item).entrySet()) {
            souls = Math.max(souls, OverwriteCost.unpackedItemCreationPrice(unit(), TwohItemScarcity.value(server, part.getKey()),
                    rarity(part.getKey()).name(), 0, VanillaUnpacking.quantity(count, part.getValue())));
        }
        // Nobody can make an epic thing, so it has no price of its own; one that was there is worth twice a rare one.
        return item.getDefaultInstance().getRarity() == Rarity.EPIC ? 2 * souls : souls;
    }

    private static double unit() {
        return TwohConfig.value(TwohConfig.ITEM_CREATION_UNIT);
    }

    /** The rarities that have a price; other mods can have more of them. */
    private static ItemRarity rarity(Item item) {
        return switch (item.getDefaultInstance().getRarity()) {
            case COMMON -> ItemRarity.COMMON;
            case UNCOMMON -> ItemRarity.UNCOMMON;
            default -> ItemRarity.RARE;
        };
    }

    /** Whether nobody can change this block or put it anywhere. */
    public static boolean isForbidden(BlockState state) {
        return state.is(TwohBlockForms.FORM_FORBIDDEN) || state.is(Blocks.BEDROCK) || state.is(Blocks.END_PORTAL_FRAME);
    }

    /** Why one cannot say that this block stands somewhere; null when one can. */
    @Nullable
    public static Code refusal(ServerPlayer writer, Block block) {
        if (block.defaultBlockState().isAir() || BuiltInRegistries.BLOCK.getResourceKey(block).isEmpty()) return Code.WRONG_TARGET;
        if (isForbidden(block.defaultBlockState())) return Code.SPECIAL;
        Item item = ItemCreation.blockItem(block);
        if (item == null) return TwohItemForms.ownMaterialsOnly(writer) ? Code.NOT_OWNED : null;
        var refusal = TwohItemForms.changeRefusal(writer, item, 1);
        return refusal == null ? null : switch (refusal) {
            case SPECIAL, FORM_FORBIDDEN -> Code.SPECIAL;
            case NOT_OWNED -> Code.NOT_OWNED;
            case TOO_RARE -> Code.TOO_RARE;
            case INVALID_COUNT -> Code.WRONG_TARGET;
        };
    }
}
