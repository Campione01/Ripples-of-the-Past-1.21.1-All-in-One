package rotp.addons.twoh;

import java.util.BitSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;

import com.mojang.serialization.Codec;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerListener;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

final class TwohOwnedItems {
    private static final int HIDDEN_MENU_SCAN_INTERVAL = 100;
    private static final Codec<TwohOwnedItems> CODEC = ResourceLocation.CODEC.listOf()
            .xmap(TwohOwnedItems::new, record -> List.copyOf(record.ids));
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, TheWorldOverHeavenAddon.MOD_ID);
    private static final DeferredHolder<AttachmentType<?>, AttachmentType<TwohOwnedItems>> OWNED_ITEMS =
            ATTACHMENTS.register("owned_items", () -> AttachmentType.builder(() -> new TwohOwnedItems(List.of()))
                    .serialize(CODEC).copyOnDeath().build());

    private final Set<ResourceLocation> ids;
    private final BitSet rawIds = new BitSet();
    private ContainerListener slotListener;
    private AbstractContainerMenu openMenu;
    private boolean hidesInventory;
    private int hiddenMenuTicks;

    private TwohOwnedItems(List<ResourceLocation> savedIds) {
        ids = new HashSet<>(savedIds);
        rebuildRawIds();
    }

    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
        IEventBus bus = NeoForge.EVENT_BUS;
        bus.addListener(PlayerEvent.PlayerLoggedInEvent.class, TwohOwnedItems::onLogin);
        bus.addListener(PlayerEvent.PlayerRespawnEvent.class, TwohOwnedItems::onRespawn);
        bus.addListener(PlayerContainerEvent.Open.class, TwohOwnedItems::onMenuOpen);
        bus.addListener(PlayerContainerEvent.Close.class, TwohOwnedItems::onMenuClose);
        bus.addListener(PlayerTickEvent.Post.class, TwohOwnedItems::onPlayerTick);
    }

    static boolean contains(ServerPlayer player, Item item) {
        return get(player).rawIds.get(BuiltInRegistries.ITEM.getId(item));
    }

    static IntStream ownedRawIds(ServerPlayer player) {
        return get(player).rawIds.stream();
    }

    static Set<ResourceLocation> ownedIds(ServerPlayer player) {
        return Set.copyOf(get(player).ids);
    }

    static boolean add(ServerPlayer player, Item item) {
        ResourceLocation id = BuiltInRegistries.ITEM.getKeyOrNull(item);
        return item != Items.AIR && id != null && get(player).add(item, id);
    }

    static boolean remove(ServerPlayer player, Item item) {
        ResourceLocation id = BuiltInRegistries.ITEM.getKeyOrNull(item);
        TwohOwnedItems record = get(player);
        if (id == null || !record.ids.remove(id)) {
            return false;
        }
        record.rawIds.clear(BuiltInRegistries.ITEM.getId(item));
        return true;
    }

    static void clear(ServerPlayer player) {
        TwohOwnedItems record = get(player);
        record.ids.clear();
        record.rawIds.clear();
    }

    private static TwohOwnedItems get(ServerPlayer player) {
        return player.getData(OWNED_ITEMS.get());
    }

    private static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            TwohOwnedItems record = get(player);
            record.rebuildRawIds();
            record.listenToInventory(player);
            record.scan(player, player.getInventory());
            record.scan(player, player.getEnderChestInventory());
            if (player.containerMenu != player.inventoryMenu) {
                record.listenToMenu(player, player.containerMenu);
            }
        }
    }

    private static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            get(player).listenToInventory(player);
        }
    }

    private static void onMenuOpen(PlayerContainerEvent.Open event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getContainer() != player.inventoryMenu) {
            TwohOwnedItems record = get(player);
            record.listenToInventory(player);
            record.listenToMenu(player, event.getContainer());
        }
    }

    private static void onMenuClose(PlayerContainerEvent.Close event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getContainer() != player.inventoryMenu) {
            TwohOwnedItems record = get(player);
            if (record.openMenu == event.getContainer()) {
                if (record.hidesInventory) {
                    record.scan(player, player.getInventory());
                }
                record.stopListeningToMenu();
            }
        }
    }

    private static void onPlayerTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && player.containerMenu != player.inventoryMenu) {
            TwohOwnedItems record = get(player);
            if (record.openMenu == player.containerMenu && record.hidesInventory
                    && ++record.hiddenMenuTicks == HIDDEN_MENU_SCAN_INTERVAL) {
                record.hiddenMenuTicks = 0;
                record.scan(player, player.getInventory());
            }
        }
    }

    private void listenToInventory(ServerPlayer player) {
        if (slotListener == null) {
            slotListener = new ContainerListener() {
                @Override
                public void slotChanged(AbstractContainerMenu menu, int index, ItemStack stack) {
                    if (menu.getSlot(index).container == player.getInventory() && canRecord(player)) {
                        observe(stack);
                    }
                }

                @Override
                public void dataChanged(AbstractContainerMenu menu, int index, int value) {}
            };
            player.inventoryMenu.addSlotListener(slotListener);
        }
    }

    private void listenToMenu(ServerPlayer player, AbstractContainerMenu menu) {
        if (openMenu == menu) {
            return;
        }
        if (openMenu != null) {
            stopListeningToMenu();
        }
        openMenu = menu;
        hidesInventory = true;
        Inventory inventory = player.getInventory();
        boolean canRecord = canRecord(player);
        // Vanilla broadcasts initial changes before the open event. Seed only the player's exposed slots.
        for (Slot slot : menu.slots) {
            if (slot.container == inventory) {
                hidesInventory = false;
                if (canRecord) {
                    observe(slot.getItem());
                }
            }
        }
        menu.addSlotListener(slotListener);
    }

    private void stopListeningToMenu() {
        openMenu.removeSlotListener(slotListener);
        openMenu = null;
        hidesInventory = false;
        hiddenMenuTicks = 0;
    }

    private void scan(ServerPlayer player, Container container) {
        if (canRecord(player)) {
            for (int i = 0; i < container.getContainerSize(); i++) {
                observe(container.getItem(i));
            }
        }
    }

    private static boolean canRecord(ServerPlayer player) {
        GameType mode = player.gameMode.getGameModeForPlayer();
        return mode == GameType.SURVIVAL || mode == GameType.ADVENTURE;
    }

    private void observe(ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        Item item = stack.getItem();
        if (rawIds.get(BuiltInRegistries.ITEM.getId(item))) {
            return;
        }
        for (var entry : stack.getComponentsPatch().entrySet()) {
            if (entry.getKey() != DataComponents.DAMAGE && entry.getKey() != DataComponents.REPAIR_COST) {
                return;
            }
        }
        add(item, BuiltInRegistries.ITEM.getKey(item));
    }

    private boolean add(Item item, ResourceLocation id) {
        rawIds.set(BuiltInRegistries.ITEM.getId(item));
        return ids.add(id);
    }

    private void rebuildRawIds() {
        rawIds.clear();
        for (ResourceLocation id : ids) {
            BuiltInRegistries.ITEM.getOptional(id).ifPresent(item -> rawIds.set(BuiltInRegistries.ITEM.getId(item)));
        }
    }
}
