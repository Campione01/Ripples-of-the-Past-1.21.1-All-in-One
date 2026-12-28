package rotp.addons.sugarmountain;

import java.util.Optional;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(SugarMountainAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MerchantGameTests {
    private MerchantGameTests() {}

    @GameTest(template = "empty", batch = "sugar_merchant", timeoutTicks = 40)
    public static void merchantQuickMoveTracksDeliveredGoods(GameTestHelper helper) {
        ServerPlayer buyer = SpringPlayers.create(helper, "QuickBuyer", new Vec3(0.5, 0, 0.5));
        try {
            GlobalPos spring = GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(BlockPos.ZERO));
            SunsetLedger.grant(buyer, spring, new ItemStack(Items.EMERALD, 5));
            MerchantOffer offer = new MerchantOffer(new ItemCost(Items.EMERALD, 3),
                    new ItemStack(Items.BREAD, 33), 2, 0, 0.0F);
            offer.setSpecialPriceDiff(-1);
            MerchantMenu menu = menu(buyer, offer);
            menu.tryMoveItems(0);
            helper.assertTrue(SunsetLedger.stamped(menu.getSlot(2).getItem())
                    && !SunsetLedger.stamped(offer.getResult()) && SunsetLedger.outstanding(buyer) == 5,
                    "Preview must inherit the stamp without changing the offer or the debt");

            for (int i = 0; i < 36; i++) {
                buyer.getInventory().setItem(i, new ItemStack(Items.STONE, 64));
            }
            buyer.getInventory().setItem(0, new ItemStack(Items.BREAD));
            menu.clicked(2, 0, ClickType.QUICK_MOVE, buyer);
            helper.assertTrue(offer.getUses() == 0 && menu.getSlot(0).getItem().getCount() == 5
                    && SunsetLedger.outstanding(buyer) == 5, "A blocked shift-click charged the buyer");

            // One free slot fits the first 33 loaves and only 31 of the next 33.
            buyer.getInventory().setItem(8, ItemStack.EMPTY);
            menu.clicked(2, 0, ClickType.QUICK_MOVE, buyer);
            ItemStack delivered = buyer.getInventory().getItem(8);
            helper.assertTrue(offer.getUses() == 2 && menu.getSlot(0).getItem().getCount() == 1
                    && delivered.is(Items.BREAD) && delivered.getCount() == 64 && SunsetLedger.stamped(delivered)
                    && buyer.getInventory().getItem(0).getCount() == 1 && SunsetLedger.outstanding(buyer) == 65,
                    "Expected one unspent emerald and 64 received loaves after two discounted purchases");
            settleRemainder(helper, buyer, menu.getSlot(0).getItem(), delivered);
        }
        finally {
            buyer.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "sugar_merchant", timeoutTicks = 40)
    public static void merchantReversedPaymentsCountOnePurchase(GameTestHelper helper) {
        ServerPlayer buyer = SpringPlayers.create(helper, "BookBuyer", new Vec3(0.5, 0, 0.5));
        try {
            GlobalPos spring = GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(BlockPos.ZERO));
            SunsetLedger.grant(buyer, spring, new ItemStack(Items.EMERALD, 4));
            SunsetLedger.grant(buyer, spring, new ItemStack(Items.BOOK, 2));
            MerchantOffer offer = new MerchantOffer(new ItemCost(Items.EMERALD, 3),
                    Optional.of(new ItemCost(Items.BOOK)), new ItemStack(Items.APPLE, 2), 1, 0, 0.0F);
            MerchantMenu menu = menu(buyer, offer);
            menu.getSlot(0).set(new ItemStack(Items.BOOK));
            menu.getSlot(1).set(new ItemStack(Items.EMERALD, 3));
            helper.assertTrue(!SunsetLedger.stamped(menu.getSlot(2).getItem()), "Ordinary sale gained a stamp");
            menu.getSlot(1).set(buyer.getInventory().removeItemNoUpdate(0));
            helper.assertTrue(SunsetLedger.stamped(menu.getSlot(2).getItem()), "Missed the second payment slot");
            menu.getSlot(0).set(buyer.getInventory().removeItemNoUpdate(1));
            helper.assertTrue(menu.getSlot(0).getItem().is(Items.BOOK) && SunsetLedger.outstanding(buyer) == 6,
                    "Expected the second cost in the first slot before purchase");
            menu.clicked(2, 0, ClickType.PICKUP, buyer);
            ItemStack carried = menu.getCarried();
            helper.assertTrue(offer.getUses() == 1 && carried.is(Items.APPLE) && carried.getCount() == 2
                    && SunsetLedger.stamped(carried) && menu.getSlot(0).getItem().getCount() == 1
                    && menu.getSlot(1).getItem().getCount() == 1 && SunsetLedger.outstanding(buyer) == 4,
                    "Both payments must be debited once and the apples counted once");
            settleRemainder(helper, buyer, menu.getSlot(0).getItem(), menu.getSlot(1).getItem(), carried);
        }
        finally {
            buyer.discard();
        }
        helper.succeed();
    }

    // R775 review SM09: a first payment from a spent trial stamped the goods and took the credit, so the trial that
    // really paid lost its payment and the goods joined no trial.
    @GameTest(template = "empty", batch = "sugar_merchant", timeoutTicks = 40)
    public static void theOwedPaymentTakesTheGoods(GameTestHelper helper) {
        ServerPlayer buyer = SpringPlayers.create(helper, "MixedPayer", new Vec3(0.5, 0, 0.5));
        try {
            GlobalPos spring = GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(BlockPos.ZERO));
            SunsetLedger.grant(buyer, spring, new ItemStack(Items.EMERALD));
            SunsetLedger.purchase(buyer, buyer.getMainHandItem(), 1, ItemStack.EMPTY);
            ItemStack spent = buyer.getMainHandItem().split(1);
            SunsetLedger.grant(buyer, spring, new ItemStack(Items.DIAMOND, 2));
            helper.assertTrue(SunsetLedger.stamped(spent) && !SunsetLedger.owned(buyer, spent)
                    && SunsetLedger.outstanding(buyer) == 2, "Setup: expected a spent emerald and two owed diamonds");
            MerchantOffer offer = new MerchantOffer(new ItemCost(Items.EMERALD, 1),
                    Optional.of(new ItemCost(Items.DIAMOND, 1)), new ItemStack(Items.BREAD, 5), 4, 0, 0.0F);
            MerchantMenu menu = menu(buyer, offer);
            menu.getSlot(0).set(spent);
            menu.getSlot(1).set(buyer.getMainHandItem().split(1));
            helper.assertTrue(SunsetLedger.owned(buyer, menu.getSlot(2).getItem()),
                    "The preview named the spent trial instead of the one paying");
            menu.clicked(2, 0, ClickType.PICKUP, buyer);
            ItemStack bread = menu.getCarried();
            helper.assertTrue(bread.is(Items.BREAD) && SunsetLedger.owned(buyer, bread)
                    && SunsetLedger.outstanding(buyer) == 6,
                    "The owed diamond paid but the goods did not join its trial");
            menu.setCarried(ItemStack.EMPTY);
            settleRemainder(helper, buyer, bread, buyer.getMainHandItem());
        }
        finally {
            buyer.discard();
        }
        helper.succeed();
    }

    private static void settleRemainder(GameTestHelper helper, ServerPlayer buyer, ItemStack... remaining) {
        for (ItemStack item : remaining) {
            helper.assertTrue(SunsetLedger.owned(buyer, item), "Received goods lost their original trial");
            SunsetLedger.purchase(buyer, item, item.getCount(), ItemStack.EMPTY);
        }
        helper.assertTrue(SunsetLedger.outstanding(buyer) == 0, "Merchant trial still has unaccounted goods");
    }

    private static MerchantMenu menu(ServerPlayer buyer, MerchantOffer offer) {
        Villager merchant = new Villager(EntityType.VILLAGER, buyer.serverLevel()) {
            @Override
            protected void rewardTradeXp(MerchantOffer trade) {
                // Keep random experience orbs out of the test structure.
            }
        };
        merchant.setPos(buyer.position());
        merchant.setSilent(true);
        merchant.setTradingPlayer(buyer);
        merchant.getOffers().clear();
        merchant.getOffers().add(offer);
        return new MerchantMenu(1, buyer.getInventory(), merchant);
    }
}
