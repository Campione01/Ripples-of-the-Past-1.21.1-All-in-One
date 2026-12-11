package rotp.addons.maidinheaven.compat.tlm;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import rotp.addons.maidinheaven.MaidInHeavenAddon;

/** NeoForge syncs menu registry IDs. Keep the IDs stable even when a local TLM factory cannot be bound. */
public final class MihMenuTypes {
    private static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(Registries.MENU, MaidInHeavenAddon.MOD_ID);
    private static final Slot PANEL = new Slot("panel");
    private static final Slot BACKPACK = new Slot("backpack");

    private MihMenuTypes() {}

    public static void register(IEventBus modBus) {
        MENUS.register(modBus);
    }

    static void bindPanel(Factory factory) {
        PANEL.factory = factory;
    }

    static void bindBackpack(Factory factory) {
        BACKPACK.factory = factory;
    }

    public static <M extends AbstractContainerMenu> MenuType<M> panel() {
        return PANEL.type();
    }

    public static <M extends AbstractContainerMenu> MenuType<M> backpack() {
        return BACKPACK.type();
    }

    @FunctionalInterface
    interface Factory {
        AbstractContainerMenu create(int id, Inventory inventory, RegistryFriendlyByteBuf data);
    }

    private static final class Slot {
        private final DeferredHolder<MenuType<?>, MenuType<AbstractContainerMenu>> holder;
        private Factory factory;

        private Slot(String name) {
            holder = MENUS.register(name, () -> IMenuTypeExtension.create(this::create));
        }

        private AbstractContainerMenu create(int id, Inventory inventory, RegistryFriendlyByteBuf data) {
            return factory == null ? null : factory.create(id, inventory, data);
        }

        @SuppressWarnings("unchecked")
        private <M extends AbstractContainerMenu> MenuType<M> type() {
            return (MenuType<M>) (MenuType<?>) holder.get();
        }
    }
}
