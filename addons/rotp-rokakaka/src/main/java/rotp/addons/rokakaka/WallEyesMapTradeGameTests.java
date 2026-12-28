package rotp.addons.rokakaka;

import java.util.OptionalInt;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.ZombieVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.MapDecorations;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingConversionEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.trade.ContextualVillagerTradeContext;
import rotp.core.api.trade.ContextualVillagerTrades;

@GameTestHolder(RokakakaAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WallEyesMapTradeGameTests {
    private WallEyesMapTradeGameTests() {}

    @GameTest(template = "empty")
    public static void requiresMasterCartographer(GameTestHelper helper) {
        Villager seller = cartographer(helper);
        try {
            var context = context(seller, new Buyer(helper, 1));
            helper.assertTrue(MapTrade.PROVIDER.isEligible(context), "Master cartographer rejected");
            seller.setVillagerData(seller.getVillagerData().setLevel(4));
            helper.assertTrue(!MapTrade.PROVIDER.isEligible(context), "Expert offered a Wall Eyes map");
            seller.setVillagerData(seller.getVillagerData().setProfession(VillagerProfession.FARMER).setLevel(5));
            helper.assertTrue(!MapTrade.PROVIDER.isEligible(context), "Master farmer offered a Wall Eyes map");
            helper.succeed();
        } finally {
            seller.discard();
        }
    }

    @GameTest(template = "empty")
    public static void usesOwnGroup(GameTestHelper helper) {
        var expected = RokakakaAddon.id("wall_eyes_map");
        helper.assertTrue(ContextualVillagerTrades.registeredOwners().contains(expected),
                "Missing Wall Eyes map provider");
        helper.assertTrue(!expected.equals(ContextualVillagerTrades.EXPERT_STRUCTURE_MAP_GROUP),
                "The map must coexist with the expert maps");
        // Replaying an existing binding is a no-op. The core rejects a different group or provider.
        ContextualVillagerTrades.register(expected, expected, MapTrade.PROVIDER);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void searchIsBounded(GameTestHelper helper) {
        Villager seller = cartographer(helper);
        try {
            int[] calls = {0};
            var trade = new MapTrade((level, sites, origin, rings, skipKnown) -> {
                calls[0]++;
                helper.assertTrue(level == seller.level() && origin.equals(seller.blockPosition()),
                        "Search must start at the cartographer");
                helper.assertTrue(rings == 16 && skipKnown, "Expected 16 rings and unexplored sites only");
                var targets = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getTagOrEmpty(sites);
                var iterator = targets.iterator();
                helper.assertTrue(iterator.hasNext() && iterator.next().unwrapKey().orElseThrow().location()
                        .equals(RokakakaAddon.id("morioh_wall_eyes")) && !iterator.hasNext(),
                        "The exploration tag must contain only Morioh Wall Eyes");
                return null;
            });
            var offer = trade.createOffer(context(seller, new Buyer(helper, 1)));
            helper.assertTrue(offer == null && calls[0] == 1, "A missed search must end without an offer or retry");
            helper.succeed();
        } finally {
            seller.discard();
        }
    }

    @GameTest(template = "empty")
    public static void mapTradeOncePerPlayerPerVillager(GameTestHelper helper) {
        Villager seller = cartographer(helper);
        try {
            Buyer a = new Buyer(helper, 1);
            Buyer b = new Buyer(helper, 2);
            Buyer c = new Buyer(helper, 3);
            BlockPos target = seller.blockPosition().offset(41, 0, -63);
            MerchantOffer map = addMap(seller, a, target);
            helper.assertTrue(map.getMaxUses() == 1 && map.getUses() == 0
                    && map.getCostA().is(Items.EMERALD) && map.getCostA().getCount() == 48
                    && map.getCostB().is(Items.COMPASS) && map.getCostB().getCount() == 1,
                    "Default map price or use limit is wrong");

            ItemStack first = buy(helper, seller, a);
            expectSoldOut(helper, seller, a);
            ItemStack second = buy(helper, seller, b);
            seller.restock();
            expectSoldOut(helper, seller, new Buyer(helper, 1));
            expectSoldOut(helper, seller, b);
            ItemStack third = buy(helper, seller, c);
            var id = first.get(DataComponents.MAP_ID);
            var marker = first.getOrDefault(DataComponents.MAP_DECORATIONS, MapDecorations.EMPTY)
                    .decorations().get("+");
            helper.assertTrue(id != null && id.equals(second.get(DataComponents.MAP_ID))
                    && id.equals(third.get(DataComponents.MAP_ID)) && marker != null
                    && marker.x() == target.getX() && marker.z() == target.getZ(),
                    "All three buyers must receive the same destination map");
            var buyers = seller.getPersistentData().getList("rotp_rokakaka:WallEyesMapBuyers", Tag.TAG_INT_ARRAY);
            helper.assertTrue(buyers.size() == 3 && buyers.contains(NbtUtils.createUUID(a.getUUID()))
                    && buyers.contains(NbtUtils.createUUID(b.getUUID()))
                    && buyers.contains(NbtUtils.createUUID(c.getUUID())), "Missing persistent buyer UUIDs");
            helper.assertTrue(map.getUses() == 0 && seller.getOffers().size() == 1,
                    "Closing should return the one offer to its idle state");
            helper.succeed();
        } finally {
            seller.discard();
        }
    }

    @GameTest(template = "empty")
    public static void mapRestockDuringTradeKeepsBuyerSoldOut(GameTestHelper helper) {
        Villager seller = cartographer(helper);
        Villager other = cartographer(helper);
        try {
            Buyer player = new Buyer(helper, 4);
            MerchantOffer map = addMap(seller, player, seller.blockPosition());
            other.getOffers().add(map.copy());
            buy(helper, seller, player);
            player.open(seller);
            seller.restock();
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(seller));
            helper.assertTrue(map.isOutOfStock() && player.sent.getFirst().isOutOfStock(),
                    "A mid-session restock let the same customer buy twice");
            player.doCloseContainer();
            var ordinary = new MerchantOffer(new ItemCost(Items.PAPER), new ItemStack(Items.FILLED_MAP), 1, 1, 0);
            other.getOffers().add(ordinary);
            ordinary.setToOutOfStock();
            buy(helper, other, player);
            helper.assertTrue(ordinary.isOutOfStock(), "A different map's stock was changed");
            helper.succeed();
        } finally {
            seller.discard();
            other.discard();
        }
    }

    // An administrator who turns the trade off also stops maps already offered, including after a restock.
    @GameTest(template = "empty")
    public static void disablingTheTradeStopsExistingOffers(GameTestHelper helper) {
        Villager seller = cartographer(helper);
        boolean previous = MapTrade.enabled.get();
        try {
            Buyer player = new Buyer(helper, 7);
            MerchantOffer map = addMap(seller, player, seller.blockPosition());
            MapTrade.enabled.set(false);
            expectSoldOut(helper, seller, player);
            player.open(seller);
            seller.restock();
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(seller));
            helper.assertTrue(map.isOutOfStock() && player.sent.getFirst().isOutOfStock(),
                    "A restock reopened a disabled map trade");
            player.doCloseContainer();
            helper.assertTrue(map.isOutOfStock(), "Closing the menu restocked a disabled map trade");
            MapTrade.enabled.set(true);
            buy(helper, seller, player);
            helper.succeed();
        } finally {
            MapTrade.enabled.set(previous);
            seller.discard();
        }
    }

    @GameTest(template = "empty")
    public static void buyerSetSurvivesZombieCure(GameTestHelper helper) {
        Villager seller = cartographer(helper);
        Villager cured = cartographer(helper);
        try {
            Buyer player = new Buyer(helper, 5);
            addMap(seller, player, seller.blockPosition());
            buy(helper, seller, player);
            var zombie = new ZombieVillager(EntityType.ZOMBIE_VILLAGER, helper.getLevel());
            NeoForge.EVENT_BUS.post(new LivingConversionEvent.Post(seller, zombie));
            var reloaded = new ZombieVillager(EntityType.ZOMBIE_VILLAGER, helper.getLevel());
            reloaded.load(zombie.saveWithoutId(new CompoundTag()));
            cured.setOffers(seller.getOffers().copy());
            NeoForge.EVENT_BUS.post(new LivingConversionEvent.Post(reloaded, cured));
            expectSoldOut(helper, cured, player);
            Buyer stranger = new Buyer(helper, 6);
            helper.assertTrue(!MapTrade.PROVIDER.isEligible(context(cured, stranger)),
                    "Curing a villager with an existing map must not create a second offer");
            buy(helper, cured, stranger);
            helper.succeed();
        } finally {
            seller.discard();
            cured.discard();
        }
    }

    private static Villager cartographer(GameTestHelper helper) {
        Villager seller = helper.spawn(EntityType.VILLAGER, 1, 2, 1);
        seller.setNoAi(true);
        seller.setVillagerData(seller.getVillagerData().setProfession(VillagerProfession.CARTOGRAPHER).setLevel(5));
        seller.setOffers(new MerchantOffers());
        return seller;
    }

    private static ContextualVillagerTradeContext context(Villager seller, Buyer buyer) {
        return new ContextualVillagerTradeContext(MapTrade.ID, MapTrade.ID, buyer, seller);
    }

    private static MerchantOffer addMap(Villager seller, Buyer buyer, BlockPos target) {
        var trade = new MapTrade((level, sites, origin, rings, skipKnown) -> target);
        var offer = trade.createOffer(context(seller, buyer));
        seller.getOffers().add(offer);
        return offer;
    }

    private static ItemStack buy(GameTestHelper helper, Villager seller, Buyer player) {
        MerchantMenu menu = player.open(seller);
        MerchantOffer offer = menu.getOffers().getFirst();
        helper.assertTrue(!player.sent.getFirst().isOutOfStock() && !offer.isOutOfStock(),
                "New buyer sees sold out");
        menu.getSlot(0).set(offer.getCostA().copy());
        menu.getSlot(1).set(offer.getCostB().copy());
        var slot = menu.getSlot(2);
        var result = slot.remove(1);
        helper.assertTrue(result.is(Items.FILLED_MAP), "Missing map in result slot");
        slot.onTake(player, result);
        helper.assertTrue(offer.isOutOfStock() && menu.getSlot(0).getItem().isEmpty()
                && menu.getSlot(1).getItem().isEmpty(), "Purchase did not consume payment and exhaust the offer");
        player.doCloseContainer();
        return result;
    }

    private static void expectSoldOut(GameTestHelper helper, Villager seller, Buyer player) {
        var menu = player.open(seller);
        helper.assertTrue(player.sent.getFirst().isOutOfStock() && menu.getOffers().getFirst().isOutOfStock(),
                "Returning buyer can purchase another map");
        player.doCloseContainer();
    }

    private static final class Buyer extends FakePlayer {
        private MerchantOffers sent;

        Buyer(GameTestHelper helper, int number) {
            super(helper.getLevel(), new GameProfile(new UUID(775L, 0xd400L + number), "MapBuyer" + number));
        }

        MerchantMenu open(Villager seller) {
            moveTo(seller.getX(), seller.getY(), seller.getZ());
            seller.setTradingPlayer(this);
            sent = null;
            seller.openTradingScreen(this, seller.getDisplayName(), seller.getVillagerData().getLevel());
            return (MerchantMenu) containerMenu;
        }

        // FakePlayer normally refuses menus. Mirror the server's Open event before the merchant sends offers.
        @Override
        public OptionalInt openMenu(MenuProvider provider) {
            containerMenu = provider.createMenu(1, getInventory(), this);
            NeoForge.EVENT_BUS.post(new PlayerContainerEvent.Open(this, containerMenu));
            return OptionalInt.of(containerMenu.containerId);
        }

        @Override
        public void sendMerchantOffers(int id, MerchantOffers offers, int level, int xp,
                boolean showProgress, boolean canRestock) {
            sent = offers.copy();
        }
    }
}
