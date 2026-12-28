package rotp.addons.rokakaka;

import java.util.Optional;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.monster.ZombieVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingConversionEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.TradeWithVillagerEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import rotp.core.api.trade.ContextualVillagerTradeContext;
import rotp.core.api.trade.ContextualVillagerTradeProvider;
import rotp.core.api.trade.ContextualVillagerTrades;

/** One destination per cartographer. The single-use offer reflects the current customer's purchase history. */
final class MapTrade implements ContextualVillagerTradeProvider {
    static final ResourceLocation ID = RokakakaAddon.id("wall_eyes_map");
    static final MapTrade PROVIDER = new MapTrade(ServerLevel::findNearestMapStructure);
    private static final TagKey<Structure> DESTINATION =
            TagKey.create(Registries.STRUCTURE, RokakakaAddon.id("morioh_wall_eyes"));
    private static final String MARKER = RokakakaAddon.MOD_ID + ":WallEyesMap";
    private static final String BUYERS = RokakakaAddon.MOD_ID + ":WallEyesMapBuyers";
    /** Cells of the site's own spacing, in every direction. */
    private static final int SEARCH_RADIUS_CELLS = 16;
    static ModConfigSpec.BooleanValue enabled;
    private static ModConfigSpec.IntValue emeraldCost;

    @FunctionalInterface
    interface Search {
        @Nullable
        BlockPos locate(ServerLevel level, TagKey<Structure> sites, BlockPos origin, int rings, boolean skipKnown);
    }

    private final Search search;

    MapTrade(Search search) {
        this.search = search;
    }

    static void configure(ModConfigSpec.Builder builder) {
        builder.push("cartographer");
        enabled = builder.comment("Allow master cartographers to offer a Wall Eyes explorer map.")
                .define("wallEyesMapTradeEnabled", true);
        emeraldCost = builder.comment("Base emerald price of a Wall Eyes map, in addition to one compass.")
                .defineInRange("wallEyesMapEmeraldCost", 48, 1, 64);
        builder.pop();
    }

    static void register(IEventBus bus) {
        ContextualVillagerTrades.register(ID, ID, PROVIDER);
        NeoForge.EVENT_BUS.addListener(MapTrade::open);
        NeoForge.EVENT_BUS.addListener(MapTrade::purchase);
        NeoForge.EVENT_BUS.addListener(MapTrade::close);
        NeoForge.EVENT_BUS.addListener(MapTrade::afterRestock);
        NeoForge.EVENT_BUS.addListener(MapTrade::convert);
    }

    @Override
    public boolean isEligible(ContextualVillagerTradeContext context) {
        var villager = context.villager();
        var data = villager.getVillagerData();
        return enabled.get() && data.getProfession() == VillagerProfession.CARTOGRAPHER
                && data.getLevel() == 5
                // A cured villager retains its offers even if the core's per-group flag was lost.
                && villager.getOffers().stream().noneMatch(MapTrade::isMap);
    }

    @Override
    @Nullable
    public MerchantOffer createOffer(ContextualVillagerTradeContext context) {
        Villager villager = context.villager();
        if (!(villager.level() instanceof ServerLevel level)) {
            return null;
        }
        BlockPos site = search.locate(level, DESTINATION, villager.blockPosition(), SEARCH_RADIUS_CELLS, true);
        if (site == null) {
            return null;
        }

        var map = MapItem.create(level, site.getX(), site.getZ(), (byte) 2, true, true);
        MapItem.renderBiomePreviewMap(level, map);
        MapItemSavedData.addTargetDecoration(map, site, "+", MapDecorationTypes.RED_X);
        map.set(DataComponents.ITEM_NAME, Component.translatable("filled_map.rotp_rokakaka.wall_eyes"));
        CustomData.update(DataComponents.CUSTOM_DATA, map, tag -> tag.putBoolean(MARKER, true));
        return new MerchantOffer(new ItemCost(Items.EMERALD, emeraldCost.get()),
                Optional.of(new ItemCost(Items.COMPASS)), map, 1, 30, 0.2F);
    }

    private static boolean isMap(MerchantOffer offer) {
        var result = offer.getResult();
        return result.is(Items.FILLED_MAP)
                && result.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).contains(MARKER);
    }

    private static ListTag buyers(Villager villager) {
        return villager.getPersistentData().getList(BUYERS, Tag.TAG_INT_ARRAY);
    }

    private static void open(PlayerContainerEvent.Open event) {
        if (!(event.getEntity() instanceof ServerPlayer player)
                || !(event.getContainer() instanceof MerchantMenu menu)) {
            return;
        }
        var offers = menu.getOffers();
        MerchantOffer map = offers.stream().filter(MapTrade::isMap).findFirst().orElse(null);
        if (map == null) {
            return;
        }
        // Offers generated before the trade was disabled stay in the villager's saved offers.
        if (!enabled.get()) {
            map.setToOutOfStock();
            return;
        }

        // MerchantMenu exposes the offers, but keeps its merchant private. Match both identities
        // before vanilla sends this player's offer packet, including players with extended reach.
        double radius = Math.max(16.0, player.entityInteractionRange() + 3.0);
        for (Villager seller : player.level().getEntitiesOfClass(Villager.class,
                player.getBoundingBox().inflate(radius),
                v -> v.getTradingPlayer() == player && v.getOffers() == offers)) {
            if (buyers(seller).contains(NbtUtils.createUUID(player.getUUID()))) {
                map.setToOutOfStock();
            } else {
                map.resetUses();
            }
            return;
        }
    }

    private static void purchase(TradeWithVillagerEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)
                || !(event.getAbstractVillager() instanceof Villager villager)
                || !isMap(event.getMerchantOffer())) {
            return;
        }
        ListTag buyers = buyers(villager);
        var id = NbtUtils.createUUID(player.getUUID());
        if (!buyers.contains(id)) {
            buyers.add(id);
            villager.getPersistentData().put(BUYERS, buyers);
        }
    }

    private static void close(PlayerContainerEvent.Close event) {
        if (event.getEntity() instanceof ServerPlayer && event.getContainer() instanceof MerchantMenu menu && enabled.get()) {
            // The trading player has already been cleared by MerchantMenu.removed.
            menu.getOffers().stream().filter(MapTrade::isMap).forEach(MerchantOffer::resetUses);
        }
    }

    private static void afterRestock(EntityTickEvent.Post event) {
        // Villager.restock can reset and resend offers while a previous buyer still has the menu open.
        if (!(event.getEntity() instanceof Villager villager)
                || !(villager.getTradingPlayer() instanceof ServerPlayer player)
                || !(player.containerMenu instanceof MerchantMenu menu)
                || enabled.get() && !villager.getPersistentData().contains(BUYERS)
                || menu.getOffers() != villager.getOffers()) {
            return;
        }
        for (MerchantOffer offer : menu.getOffers()) {
            if (!offer.isOutOfStock() && isMap(offer)
                    && (!enabled.get() || buyers(villager).contains(NbtUtils.createUUID(player.getUUID())))) {
                offer.setToOutOfStock();
                player.sendMerchantOffers(menu.containerId, menu.getOffers(), villager.getVillagerData().getLevel(),
                        villager.getVillagerXp(), villager.showProgressBar(), villager.canRestock());
                return;
            }
        }
    }

    private static void convert(LivingConversionEvent.Post event) {
        var before = event.getEntity();
        var after = event.getOutcome();
        if (before.level().isClientSide()
                || !(before instanceof Villager && after instanceof ZombieVillager
                || before instanceof ZombieVillager && after instanceof Villager)) {
            return;
        }
        ListTag buyers = before.getPersistentData().getList(BUYERS, Tag.TAG_INT_ARRAY);
        if (!buyers.isEmpty()) {
            after.getPersistentData().put(BUYERS, buyers.copy());
        }
    }
}
