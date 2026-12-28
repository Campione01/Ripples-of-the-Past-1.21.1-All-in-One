package rotp.addons.sbrextras.guns;

import java.util.List;
import java.util.function.Supplier;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.ModifyDefaultComponentsEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.addons.sbrextras.ExtrasConfig.Feature;
import rotp.addons.sbrextras.FeatureState;
import rotp.core.init.ModItemDataComponents;

public final class GunItems {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ExtrasAddon.MOD_ID);
    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, ExtrasAddon.MOD_ID);
    public static final Supplier<DataComponentType<GunState>> GUN_STATE = COMPONENTS.registerComponentType(
            "gun_state", b -> b.persistent(GunState.CODEC).networkSynchronized(GunState.STREAM));
    public static final Supplier<DataComponentType<GunAdjustments>> ADJUSTMENTS = COMPONENTS.registerComponentType(
            "gun_adjustments", b -> b.persistent(GunAdjustments.CODEC).networkSynchronized(GunAdjustments.STREAM));
    public static final DeferredItem<GunItem> REVOLVER = ITEMS.register("revolver", () -> new GunItem(GunKind.REVOLVER));
    public static final DeferredItem<GunItem> SHOTGUN = ITEMS.register("shotgun", () -> new GunItem(GunKind.SHOTGUN));
    public static final DeferredItem<GunItem> WINCHESTER_RIFLE =
            ITEMS.register("winchester_rifle", () -> new GunItem(GunKind.WINCHESTER));
    public static final List<DeferredItem<GunItem>> ALL = List.of(REVOLVER, SHOTGUN, WINCHESTER_RIFLE);

    private GunItems() {}

    public static List<ItemStack> tabStacks(FeatureState state) {
        return state != null && state.allowsNew(Feature.GUNS)
                ? ALL.stream().map(item -> item.toStack()).toList()
                : List.of();
    }

    static void register(IEventBus bus) {
        COMPONENTS.register(bus);
        ITEMS.register(bus);
        bus.addListener(GunItems::defaults);
    }

    private static void defaults(ModifyDefaultComponentsEvent event) {
        for (var item : ALL) {
            event.modify(item.get(), b -> b.set(ModItemDataComponents.TOMMY_GUN_AMMO.get(), item.get().capacity())
                    .set(GUN_STATE.get(), GunState.EMPTY));
        }
    }
}
