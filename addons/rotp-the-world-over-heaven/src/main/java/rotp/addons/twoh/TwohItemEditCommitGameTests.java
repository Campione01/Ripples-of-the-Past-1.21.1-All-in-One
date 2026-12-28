package rotp.addons.twoh;

import java.util.List;

import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TwohDurabilityRuntimeGameTests.Book;
import rotp.addons.twoh.net.OverwriteWire.EffectChoice;
import rotp.addons.twoh.net.OverwriteWire.ItemEdit;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.overwrite.ItemProperties;
import rotp.addons.twoh.overwrite.NeverConsumed;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;

/** The item editor's press: every change ticked goes in one write for one total, or none of them does. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohItemEditCommitGameTests {
    private static final String BATCH = "twoh_item_edit_commit";
    private static final long SOULS = 1_000_000;
    private static final List<EffectChoice> SPEED =
            List.of(new EffectChoice(ResourceLocation.withDefaultNamespace("speed"), 1));

    private TwohItemEditCommitGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void everyTickedChangeIsWrittenAndChargedOnce(GameTestHelper helper) {
        long aura = cost(helper, Items.IRON_PICKAXE, "item_aura", held(0, false));
        long durability = cost(helper, Items.IRON_PICKAXE, "item_durability", new ItemEdit("HELD", List.of(), 1_200,
                false, false, 25, false, false));
        var book = holding(helper, Items.IRON_PICKAXE);
        var nonce = book.open();
        var both = held(25, false);
        var shown = book.quote(nonce, operation("item_aura"), both);
        helper.assertTrue(shown.status() == Code.OK && shown.souls() == aura + durability,
                "The page must show the price of both changes: " + shown);
        helper.assertValueEqual(book.press(nonce, operation("item_aura"), both, shown.souls()).code(), ResultCode.SUCCESS,
                "The press for the shown total");
        var written = book.player.getMainHandItem();
        helper.assertTrue(ItemProperties.aura(written).isPresent() && written.getMaxDamage() == 275,
                "Two ticked changes, but the item has aura " + ItemProperties.aura(written) + " and durability "
                        + written.getMaxDamage());
        helper.assertValueEqual(SOULS - TwohSoulEnergy.get(book.player), aura + durability,
                "The price of both changes");

        long left = TwohSoulEnergy.get(book.player);
        var before = written.copy();
        book.write(nonce, operation("item_aura"), both, ResultCode.ALREADY_EXISTS);
        helper.assertTrue(TwohSoulEnergy.get(book.player) == left
                        && ItemStack.matches(before, book.player.getMainHandItem()),
                "A second press with nothing new ticked wrote or charged again");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void atAnotherPriceThanTheShownOneNothingIsWritten(GameTestHelper helper) {
        var book = holding(helper, Items.IRON_PICKAXE);
        var nonce = book.open();
        var both = held(25, false);
        long shown = book.quote(nonce, operation("item_aura"), both).souls();
        // the pickaxe he saw the price of is gone: this one costs more
        var dearer = new ItemStack(Items.IRON_PICKAXE);
        dearer.set(DataComponents.RARITY, Rarity.EPIC);
        book.player.setItemInHand(InteractionHand.MAIN_HAND, dearer);
        long now = book.quote(nonce, operation("item_aura"), both).souls();
        helper.assertTrue(now > shown, "The epic pickaxe must cost more: " + now + " after " + shown);
        var refused = book.press(nonce, operation("item_aura"), both, shown);
        helper.assertTrue(refused.code() == ResultCode.PRICE_CHANGED && refused.number() != null && refused.number() == now,
                "The refusal must say that the price changed, and to what: " + refused);
        helper.assertTrue(TwohSoulEnergy.get(book.player) == SOULS && book.player.getMainHandItem() == dearer
                && ItemProperties.aura(dearer).isEmpty() && dearer.getMaxDamage() == 250,
                "Something was written or paid at a price he never saw");
        helper.assertValueEqual(book.press(nonce, operation("item_aura"), both, now).code(), ResultCode.SUCCESS,
                "The press for the price of now");
        helper.assertValueEqual(TwohSoulEnergy.get(book.player), SOULS - now, "The souls after it");
        helper.succeed();
    }

    /** Unbreakable on a diamond pickaxe takes the left arm: without it nothing is written, and the page can say which change waits for it. */
    @GameTest(template = "empty", batch = BATCH)
    public static void aChangeThatNeedsACorpsePartHoldsBackTheWholePress(GameTestHelper helper) {
        var book = holding(helper, Items.DIAMOND_PICKAXE);
        var nonce = book.open();
        var edit = new ItemEdit("HELD", SPEED, 1_200, false, false, 0, true, false);
        var shown = book.quote(nonce, operation("item_aura"), edit);
        int unbreakable = OverwriteDefinitions.current().indexOf(TheWorldOverHeavenAddon.id("item_unbreakable"));
        if (!TwohCorpseLimits.restrictionsEnabled()) {
            helper.assertTrue(shown.status() == Code.OK && shown.refusedOperation() == -1, "Without limits it is priced: " + shown);
            helper.succeed();
            return;
        }
        helper.assertTrue(shown.status() == Code.CORPSE_PART_REQUIRED && shown.refusedOperation() == unbreakable,
                "The price must name the change that needs a part: " + shown);
        var refused = book.press(nonce, operation("item_aura"), edit);
        helper.assertTrue(refused.code() == ResultCode.CORPSE_PART_REQUIRED
                        && book.results.getLast().entries().getFirst().operationIndex() == unbreakable
                        && TwohSoulEnergy.get(book.player) == SOULS
                        && ItemProperties.aura(book.player.getMainHandItem()).isEmpty(),
                "The missing part must be the answer, with nothing written: " + refused);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aMealAndNeverConsumedCostTheSameTogetherAsOneAfterTheOther(GameTestHelper helper) {
        var apart = holding(helper, Items.GOLDEN_APPLE);
        var nonce = apart.open();
        var meal = new ItemEdit("EATEN", SPEED, 1_200, false, false, 0, false, false);
        apart.write(nonce, operation("item_meal"), meal, ResultCode.SUCCESS);
        apart.write(nonce, operation("item_never_consumed"),
                new ItemEdit("EATEN", List.of(), 1_200, false, false, 0, false, true), ResultCode.SUCCESS);
        long separately = SOULS - TwohSoulEnergy.get(apart.player);

        var together = holding(helper, Items.GOLDEN_APPLE);
        together.write(together.open(), operation("item_meal"),
                new ItemEdit("EATEN", SPEED, 1_200, false, false, 0, false, true), ResultCode.SUCCESS);
        var written = together.player.getMainHandItem();
        helper.assertTrue(ItemProperties.meal(written).isPresent() && NeverConsumed.isPresent(written),
                "The meal and never consumed were both ticked, but one is missing");
        helper.assertValueEqual(SOULS - TwohSoulEnergy.get(together.player), separately, "The price of both changes");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void oneRefusedChangeNamesItselfAndLeavesTheItemUnpaid(GameTestHelper helper) {
        var book = holding(helper, Items.IRON_PICKAXE);
        var before = book.player.getMainHandItem();
        var nonce = book.open();
        int never = OverwriteDefinitions.current().indexOf(TheWorldOverHeavenAddon.id("item_never_consumed"));
        // a pickaxe is neither eaten, shot, thrown nor burned: never consumed cannot be written on it
        var shown = book.quote(nonce, operation("item_aura"), held(0, true));
        helper.assertTrue(shown.status() == Code.WRONG_TARGET && shown.refusedOperation() == never,
                "The page must know before the press which change cannot be written: " + shown);
        var refused = book.press(nonce, operation("item_aura"), held(0, true));
        var end = book.results.getLast();
        helper.assertTrue(refused.code() == ResultCode.WRONG_TARGET && TwohSoulEnergy.get(book.player) == SOULS
                        && book.player.getMainHandItem() == before && ItemProperties.aura(before).isEmpty(),
                "One change cannot be written, yet the item or the souls changed: " + refused);
        helper.assertTrue(end.entries().size() == 1 && end.entries().getFirst().operationIndex() == never,
                "The refusal must name the change it is about: " + end.entries());
        helper.succeed();
    }

    private static ItemEdit held(int extra, boolean never) {
        return new ItemEdit("HELD", SPEED, 1_200, false, false, extra, false, never);
    }

    private static Book holding(GameTestHelper helper, Item item) {
        var book = new Book(helper);
        book.player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
        TwohSoulEnergy.set(book.player, SOULS);
        return book;
    }

    /** What one change costs when it is written alone. */
    private static long cost(GameTestHelper helper, Item item, String path, ItemEdit edit) {
        var book = holding(helper, item);
        book.write(book.open(), operation(path), edit, ResultCode.SUCCESS);
        return SOULS - TwohSoulEnergy.get(book.player);
    }

    private static Operation operation(String path) {
        return new Operation(OverwriteDefinitions.current().indexOf(TheWorldOverHeavenAddon.id(path)),
                TargetMode.HELD_MAIN, 0, -1, -1, false, null, -1);
    }
}
