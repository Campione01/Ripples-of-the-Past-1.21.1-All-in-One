package rotp.addons.sbrextras.bear;

import java.util.List;

import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.addons.sbrextras.ExtrasConfig.Feature;
import rotp.addons.sbrextras.FeatureState;

public final class BearFeature {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ExtrasAddon.MOD_ID);
    public static final DeferredItem<KumaItem> KUMA_CHAN = ITEMS.register("kuma_chan", KumaItem::new);

    private BearFeature() {}

    /** The creative tab's share; the state is null until the server's settings have arrived. */
    public static List<ItemStack> tabStacks(FeatureState state) {
        return state != null && state.allowsNew(Feature.TEDDY_BEAR) ? List.of(KUMA_CHAN.toStack()) : List.of();
    }

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        BearLoot.CONDITIONS.register(modBus);
        NeoForge.EVENT_BUS.addListener(BearLoot::onLootTableLoad);
    }
}
