package rotp.addons.anubis.sword;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.dwelling.Dwellings;
import rotp.addons.anubis.host.Hosts;
import rotp.core.init.ModItems;

/** Our own blade as a thing: the antique sword, plain, and once more in the creative tab with Anubis in it, and its broken-off point. */
public final class SwordSetup {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(AnubisAddon.MOD_ID);
    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, AnubisAddon.MOD_ID);
    public static final DeferredItem<AntiqueSwordItem> ANTIQUE_SWORD = ITEMS.register("antique_sword", AntiqueSwordItem::new);
    public static final DeferredItem<PointItem> POINT = ITEMS.register("antique_sword_point", PointItem::new);

    private SwordSetup() {}

    public static void register(IEventBus modBus) {
        COMPONENTS.register("antique_sword", () -> AntiqueSwordState.TYPE);
        COMPONENTS.register(modBus);
        ITEMS.register(modBus);
        Hosts.register(new AntiqueSwordKind());
        Hosts.register(new PointKind());
        modBus.addListener(SwordSetup::addToTab);
    }

    /** Whether this is steel of ours, the antique sword or half of it, with the spirit in it or without. Both sides. */
    public static boolean isOurs(ItemStack stack) {
        return stack.is(ANTIQUE_SWORD.get()) || stack.is(POINT.get());
    }

    private static void addToTab(BuildCreativeModeTabContentsEvent event) {
        if (ModItems.MAIN_TAB.getKey().equals(event.getTabKey())) {
            event.accept(Dwellings.unseen(ANTIQUE_SWORD.toStack()), CreativeModeTab.TabVisibility.PARENT_AND_SEARCH_TABS);
            event.accept(new ItemStack(ANTIQUE_SWORD.get()), CreativeModeTab.TabVisibility.PARENT_AND_SEARCH_TABS);
            event.accept(new ItemStack(POINT.get()), CreativeModeTab.TabVisibility.PARENT_AND_SEARCH_TABS);
        }
    }
}
