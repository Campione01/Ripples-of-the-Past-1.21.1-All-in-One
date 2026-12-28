package rotp.addons.anubis.world;

import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.ledger.SpiritLedger;
import rotp.core.api.trade.ContextualVillagerTradeContext;
import rotp.core.api.trade.ContextualVillagerTradeProvider;

/**
 * The cartographers of desert villages know the nearest ruin and sell the way there, as long as nature may still bring the sword.
 * After that their offer is crossed out like any that is sold out, and nobody is told why. Server thread only.
 */
@EventBusSubscriber(modid = AnubisAddon.MOD_ID)
final class RuinMapTrade implements ContextualVillagerTradeProvider {
    static final ResourceLocation ID = AnubisAddon.id("buried_ruin_map");
    static final Component MAP_NAME = Component.translatable("filled_map.rotp_anubis.buried_ruin");
    private static final TagKey<Structure> RUINS = TagKey.create(Registries.STRUCTURE, AnubisAddon.id("on_buried_ruin_maps"));
    private static final int JOURNEYMAN_LEVEL = 3;
    /** In spacings of the ruins, as the game counts for its own maps. */
    private static final int SEARCH_RINGS = 12;
    private static final int PRICE_EMERALDS = 24;
    private static final int TRADER_XP = 10;
    private static final float PRICE_FOLLOWS_DEMAND = 0.2F;
    private static final byte MAP_SCALE = 2;
    /** Only what this class has crossed out is put back. What somebody has bought stays sold out until the trader restocks. */
    private static final Set<MerchantOffer> CROSSED_OUT = Collections.newSetFromMap(new WeakHashMap<>());

    /** Finds the middle of the nearest ruin; null when there is none within that many rings. */
    @FunctionalInterface
    interface Search {
        @Nullable
        BlockPos nearest(ServerLevel level, TagKey<Structure> ruins, BlockPos from, int rings, boolean onlyUnknown);
    }

    private final Search search;

    RuinMapTrade(Search search) {
        this.search = search;
    }

    @Override
    public boolean isEligible(ContextualVillagerTradeContext context) {
        VillagerData who = context.villager().getVillagerData();
        return who.getProfession() == VillagerProfession.CARTOGRAPHER && who.getLevel() >= JOURNEYMAN_LEVEL
                && who.getType() == VillagerType.DESERT && SpiritLedger.get(context.player().server).mayAppear()
                && context.villager().getOffers().stream().noneMatch(RuinMapTrade::isMap);
    }

    @Override
    @Nullable
    public MerchantOffer createOffer(ContextualVillagerTradeContext context) {
        ServerLevel level = context.player().serverLevel();
        BlockPos ruin = search.nearest(level, RUINS, context.villager().blockPosition(), SEARCH_RINGS, false);
        if (ruin == null) {
            return null;
        }
        ItemStack map = MapItem.create(level, ruin.getX(), ruin.getZ(), MAP_SCALE, true, true);
        MapItem.renderBiomePreviewMap(level, map);
        MapItemSavedData.addTargetDecoration(map, ruin, "+", MapDecorationTypes.RED_X);
        map.set(DataComponents.ITEM_NAME, MAP_NAME);
        return new MerchantOffer(new ItemCost(Items.EMERALD, PRICE_EMERALDS), Optional.of(new ItemCost(Items.COMPASS)), map, 1,
                TRADER_XP, PRICE_FOLLOWS_DEMAND);
    }

    private static boolean isMap(MerchantOffer offer) {
        return MAP_NAME.equals(offer.getResult().get(DataComponents.ITEM_NAME));
    }

    // -- Offers made before somebody found it -----------------------------------------------------------------------------

    /** Before their client is sent the offers. */
    @SubscribeEvent
    static void onOpen(PlayerContainerEvent.Open event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getContainer() instanceof MerchantMenu menu) {
            followTheLedger(player.server, menu);
        }
    }

    /** It may be found or go back, or the trader may restock, while somebody looks at the offers. */
    @SubscribeEvent
    static void onTraderTick(EntityTickEvent.Post event) {
        if (event.getEntity() instanceof Villager trader && trader.getTradingPlayer() instanceof ServerPlayer player
                && player.containerMenu instanceof MerchantMenu menu && followTheLedger(player.server, menu)) {
            player.sendMerchantOffers(menu.containerId, menu.getOffers(), trader.getVillagerData().getLevel(), trader.getVillagerXp(),
                    trader.showProgressBar(), trader.canRestock());
        }
    }

    /** What stays sold out counts as sought after, and its price would rise with every restock. */
    @SubscribeEvent
    static void onClose(PlayerContainerEvent.Close event) {
        if (event.getEntity() instanceof ServerPlayer && event.getContainer() instanceof MerchantMenu menu) {
            putBack(menu);
        }
    }

    /** A map is for sale while a ruin can hold the sword, and crossed out while none can. Whether that has changed an offer. */
    private static boolean followTheLedger(MinecraftServer server, MerchantMenu menu) {
        if (SpiritLedger.get(server).mayAppear()) {
            return putBack(menu);
        }
        boolean wasForSale = false;
        for (MerchantOffer offer : menu.getOffers()) {
            if (!offer.isOutOfStock() && isMap(offer)) {
                offer.setToOutOfStock();
                CROSSED_OUT.add(offer);
                wasForSale = true;
            }
        }
        return wasForSale;
    }

    private static boolean putBack(MerchantMenu menu) {
        List<MerchantOffer> crossedOut = menu.getOffers().stream().filter(CROSSED_OUT::remove).toList();
        crossedOut.forEach(MerchantOffer::resetUses);
        return !crossedOut.isEmpty();
    }
}
