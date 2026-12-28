package rotp.addons.sbrextras.wardrobe;

import java.util.Map;

import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.animal.horse.Mule;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.addons.sbrextras.FeatureState;
import rotp.addons.sbrextras.mount.MountSlot;
import rotp.addons.sbrextras.mount.MountSync;
import rotp.addons.sbrextras.mount.MountWardrobe;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModItemDataComponents;
import rotp.core.init.ModItems;
import rotp.core.mechanics.clothes.itemdata.ClothesSet;
import rotp.core.mechanics.clothes.itemdata.ClothesSlotType;
import rotp.core.mechanics.clothes.sewing.SewingMachineContainer;

public final class WardrobeFeature {
    private static final TagKey<ClothesSet> HORSE = species("horse");
    private static final TagKey<ClothesSet> MULE = species("mule");
    private static final TagKey<ClothesSet> PIG = species("pig");
    private static final TagKey<ClothesSet> CAMEL = species("camel");

    private WardrobeFeature() {}

    private static TagKey<ClothesSet> species(String path) {
        return TagKey.create(JojoRegistries.CLOTHES_SETS_REG_KEY, ExtrasAddon.id(path));
    }

    public static void register(IEventBus modBus) {
        Map.of(MountSlot.HEAD, ClothesSlotType.HEAD,
                MountSlot.CHEST, ClothesSlotType.CHEST,
                MountSlot.LEGS, ClothesSlotType.LEGS).forEach((slot, part) ->
                MountWardrobe.register(slot, (mount, stack) -> fits(mount, stack, part),
                        (mount, copy) -> ModItems.CLOTHES_BASE_ITEM.get()
                                .makeClothesPieceStack(copy.get(ModItemDataComponents.CLOTHES_PIECE))));
        MountSync.registerCoat(MountCoats::resolve);
        AppearanceLayers.register(modBus);
        SpinHolsterBridge.register(modBus);
        NeoForge.EVENT_BUS.addListener(WardrobeFeature::refreshSewing);
    }

    // MountWardrobe already limits this callback to the four supported species.
    private static boolean fits(Mob mount, ItemStack stack, ClothesSlotType part) {
        var piece = stack.get(ModItemDataComponents.CLOTHES_PIECE);
        if (piece == null || piece.getSlot() != part) return false;
        var tag = mount instanceof Camel ? CAMEL : mount instanceof Mule ? MULE : mount instanceof Pig ? PIG : HORSE;
        return piece.getClothesSet().is(tag);
    }

    private static void refreshSewing(FeatureState.Changed event) {
        for (var player : event.server.getPlayerList().getPlayers()) {
            if (player.containerMenu instanceof SewingMachineContainer menu) menu.broadcastChanges();
        }
    }
}
