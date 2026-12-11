package rotp.addons.twoh;

import java.util.List;

import io.netty.buffer.Unpooled;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.ItemCreation.Refusal;
import rotp.addons.twoh.net.OverwriteCreatablePayload;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteCost.LivingKind;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ItemCreationGameTests {
    private static final int WINDOW_MINUTES = ItemCreation.DEFAULT_WINDOW_MINUTES;
    private static final long WINDOW_TICKS = 20L * 60 * WINDOW_MINUTES;

    private ItemCreationGameTests() {}

    @GameTest(template = "empty", batch = "twohItemCreation")
    public static void a49ProtectedOwnedItemExcludedFromPicker(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        var window = new ItemCreation.Window();
        TwohOwnedItems.add(player, Items.STICK);
        StandProofGameTests.withProtectedItem(item -> {
            helper.assertTrue(TwohOwnedItems.add(player, item) && item.getDefaultInstance().getComponentsPatch().isEmpty(),
                    "The protected fixture must be a default item recorded as owned");
            var picker = ItemCreation.picker(player, window, 0, WINDOW_MINUTES);
            helper.assertTrue(!contains(picker, item), "The picker included a protected owned item");
            helper.assertTrue(contains(picker, Items.STICK), "The picker hid an ordinary owned item: " + picker.items()
                    + ", tracked=" + TwohOwnedItems.ownedIds(player) + ", refusal=" + ItemCreation.refusal(player, Items.STICK));
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohItemCreation")
    public static void a49ProtectedOwnedItemRefusedAtRelease(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        TwohOwnedItems.add(player, Items.STICK);
        StandProofGameTests.withProtectedItem(item -> {
            helper.assertTrue(TwohOwnedItems.add(player, item), "The protected fixture was not recorded as owned");
            helper.assertTrue(ItemCreation.releaseRefusal(player, item, 1) == Refusal.SPECIAL
                    && ItemCreation.releaseStack(player, item, 1).isEmpty(), "Release did not refuse the protected item");
            helper.assertTrue(ItemCreation.releaseStack(player, Items.STICK, 1).is(Items.STICK),
                    "Release refused the ordinary control item");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohItemCreation")
    public static void a49BlockItemProtectionRecheckedAtRelease(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        var window = new ItemCreation.Window();
        TwohOwnedItems.add(player, Items.DIAMOND_BLOCK);
        helper.assertTrue(contains(ItemCreation.picker(player, window, 0, WINDOW_MINUTES), Items.DIAMOND_BLOCK)
                && ItemCreation.blockRefusal(player, Blocks.DIAMOND_BLOCK) == null,
                "An ordinary owned diamond block was unavailable before the tag changed");
        withItemTag(StandProof.ITEMS, Items.DIAMOND_BLOCK, () -> {
            helper.assertTrue(ItemCreation.blockRefusal(player, Blocks.DIAMOND_BLOCK) == Refusal.SPECIAL,
                    "The block route ignored its protected item at release");
            helper.assertTrue(!contains(ItemCreation.picker(player, window, 0, WINDOW_MINUTES), Items.DIAMOND_BLOCK)
                    && ItemCreation.releaseRefusal(player, Items.DIAMOND_BLOCK, 1) == Refusal.SPECIAL,
                    "The item and block routes disagreed after the tag changed");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohItemCreation")
    public static void b37CreationRefusalCodesAndStackLimits(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        helper.assertTrue(ItemCreation.refusal(player, Items.DIAMOND) == Refusal.NOT_OWNED,
                "The unowned diamond was accepted");
        helper.assertTrue(ItemCreation.blockRefusal(player, Blocks.DIAMOND_BLOCK) == Refusal.NOT_OWNED,
                "The block route accepted an unowned diamond block item");
        helper.assertTrue(ItemCreation.blockItem(Blocks.WATER) == null
                && ItemCreation.blockRefusal(player, Blocks.WATER) == null, "The itemless block lost its old form route");

        TwohOwnedItems.add(player, Items.ENCHANTED_GOLDEN_APPLE);
        helper.assertTrue(ItemCreation.releaseRefusal(player, Items.ENCHANTED_GOLDEN_APPLE, 1) == Refusal.TOO_RARE,
                "The owned epic item was accepted");
        TwohOwnedItems.add(player, Items.STICK);
        withItemTag(ItemCreation.NOT_CREATABLE, Items.STICK, () ->
                helper.assertTrue(ItemCreation.releaseRefusal(player, Items.STICK, 1) == Refusal.SPECIAL,
                        "The not_creatable tag was ignored"));
        withItemTag(ItemCreation.FORM_FORBIDDEN, Items.STICK, () ->
                helper.assertTrue(ItemCreation.releaseRefusal(player, Items.STICK, 1) == Refusal.FORM_FORBIDDEN,
                        "The form_forbidden tag was ignored"));
        helper.assertFalse(Items.STICK.getDefaultInstance().is(ItemCreation.FORM_FORBIDDEN),
                "A49 fixture left the ordinary control item in the temporary forbidden tag");

        TwohOwnedItems.add(player, Items.DIAMOND_PICKAXE);
        helper.assertTrue(ItemCreation.releaseRefusal(player, Items.STICK, 0) == Refusal.INVALID_COUNT
                && ItemCreation.releaseRefusal(player, Items.STICK, 65) == Refusal.INVALID_COUNT
                && ItemCreation.releaseRefusal(player, Items.DIAMOND_PICKAXE, 2) == Refusal.INVALID_COUNT,
                "Release accepted a count outside the item's stack bound");
        helper.assertTrue(ItemCreation.releaseRefusal(player, Items.STICK, 64) == null,
                "A valid full stack was refused");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohItemCreation")
    public static void b37CreatesAnUnmodifiedDefaultStack(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        TwohOwnedItems.add(player, Items.DIAMOND);
        var named = new ItemStack(Items.DIAMOND, 4);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Only the item identifier is used"));
        player.getInventory().setItem(0, named);

        ItemStack result = ItemCreation.releaseStack(player, Items.DIAMOND, 3);
        helper.assertTrue(result.is(Items.DIAMOND) && result.getCount() == 3 && result.getComponentsPatch().isEmpty(),
                "Creation output was not the ordinary default stack");
        helper.assertTrue(player.getInventory().getItem(0) == named && named.getCount() == 4,
                "Creation changed the original inventory stack");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohItemCreation")
    public static void b37ItemAndBlockShareTwentyMinuteWindow(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        var window = new ItemCreation.Window();
        long now = 100;
        Item blockItem = ItemCreation.blockItem(Blocks.DIAMOND_BLOCK);
        helper.assertTrue(blockItem == Items.DIAMOND_BLOCK, "The two routes use different item keys");
        TwohOwnedItems.add(player, blockItem);
        helper.assertTrue(ItemCreation.blockRefusal(player, Blocks.DIAMOND_BLOCK) == null,
                "An owned ordinary block item was refused");

        quote(helper, 360, "COMMON", window.createdInWindow(blockItem, now, WINDOW_MINUTES), 1, 18);
        window.record(blockItem, 1, now, WINDOW_MINUTES);
        quote(helper, 360, "COMMON", window.createdInWindow(Items.DIAMOND_BLOCK, now + 1, WINDOW_MINUTES), 1, 19);
        window.record(Items.DIAMOND_BLOCK, 1, now + 1, WINDOW_MINUTES);
        var picker = ItemCreation.picker(player, window, now + WINDOW_TICKS - 1, WINDOW_MINUTES);
        int rawId = BuiltInRegistries.ITEM.getId(blockItem);
        helper.assertTrue(picker.items().contains(new OverwriteCreatablePayload.Entry(rawId, 2)),
                "The picker omitted previous creation from the two routes");
        helper.assertTrue(window.createdInWindow(blockItem, now + WINDOW_TICKS, WINDOW_MINUTES) == 1
                && window.createdInWindow(blockItem, now + WINDOW_TICKS + 1, WINDOW_MINUTES) == 0,
                "Creation counts did not expire individually at twenty minutes");

        window.record(Items.DIAMOND, 64, now + WINDOW_TICKS, WINDOW_MINUTES);
        quote(helper, 40, "COMMON", window.createdInWindow(Items.DIAMOND, now + WINDOW_TICKS, WINDOW_MINUTES), 64, 510);
        helper.assertTrue(window.createdInWindow(Items.DIAMOND_BLOCK, now + WINDOW_TICKS + 1, WINDOW_MINUTES) == 0
                && new ItemCreation.Window().createdInWindow(Items.DIAMOND, now + WINDOW_TICKS, WINDOW_MINUTES) == 0,
                "Creation counts leaked between items or players");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohItemCreation")
    public static void b37CreationPricesRoundHalfUp(GameTestHelper helper) {
        quote(helper, 1, "COMMON", 0, 64, 6);
        quote(helper, 8, "COMMON", 0, 1, 1);
        quote(helper, 8, "COMMON", 0, 64, 51);
        quote(helper, 40, "COMMON", 0, 1, 2);
        quote(helper, 40, "COMMON", 0, 64, 254);
        quote(helper, 40, "COMMON", 64, 64, 510);
        quote(helper, 288, "COMMON", 0, 1, 14);
        quote(helper, 288, "COMMON", 0, 16, 284);
        quote(helper, 150, "UNCOMMON", 0, 1, 15);
        quote(helper, 600, "RARE", 0, 1, 120);
        quote(helper, 290, "COMMON", 0, 1, 15);
        quote(helper, 360, "COMMON", 0, 1, 18);
        quote(helper, 360, "COMMON", 1, 1, 19);
        quote(helper, 1, "COMMON", 0, 1, 1);
        quote(helper, 1, "COMMON", 0, 125, 18);
        helper.assertTrue(OverwriteCost.itemCreationPrice(0.10, 40, "COMMON", 0, 1) == 4,
                "The supplied server pricing unit was ignored");

        var cost = OverwriteCost.DEFAULT;
        long zombie = cost.eraseLiving(LivingKind.MONSTER, 20, 20, 1).souls();
        long player = cost.eraseLiving(LivingKind.PLAYER, 20, 20, 1).souls();
        helper.assertTrue(zombie + OverwriteCost.itemCreationPrice(360, "COMMON", 0, 1) == 78
                && player + OverwriteCost.itemCreationPrice(1, "COMMON", 0, 1) == 1601,
                "A living source's erase price was not additive");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohItemCreation")
    public static void b37CreationPickerPayloadRoundTrip(GameTestHelper helper) {
        var expected = new OverwriteCreatablePayload(List.of(
                new OverwriteCreatablePayload.Entry(2, 0), new OverwriteCreatablePayload.Entry(1_000, 125)), WINDOW_MINUTES);
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            OverwriteCreatablePayload.STREAM_CODEC.encode(buffer, expected);
            helper.assertTrue(OverwriteCreatablePayload.STREAM_CODEC.decode(buffer).equals(expected) && !buffer.isReadable(),
                    "The picker payload changed an item ID, count, or window");
        } finally {
            buffer.release();
        }
        helper.succeed();
    }

    private static boolean contains(OverwriteCreatablePayload picker, Item item) {
        int rawId = BuiltInRegistries.ITEM.getId(item);
        return picker.items().stream().anyMatch(entry -> entry.item() == rawId);
    }

    private static void quote(GameTestHelper helper, double scarcity, String rarity, int before, int count, long expected) {
        long actual = OverwriteCost.itemCreationPrice(scarcity, rarity, before, count);
        helper.assertTrue(actual == expected, "Creation quote " + scarcity + "/" + rarity + "/" + before + "/" + count
                + " expected " + expected + " but got " + actual);
    }

    private static void withItemTag(TagKey<Item> tag, Item item, Runnable action) {
        StandProofGameTests.withItemTag(tag, item, action);
    }
}
