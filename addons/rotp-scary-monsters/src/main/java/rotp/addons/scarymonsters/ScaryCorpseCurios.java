package rotp.addons.scarymonsters;

import java.util.List;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import top.theillusivec4.curios.api.CuriosApi;

final class ScaryCorpseCurios {
    private ScaryCorpseCurios() {}

    /** The ids of the corpse items the player wears. */
    static List<ResourceLocation> worn(ServerPlayer player) {
        return CuriosApi.getCuriosInventory(player).map(inventory -> inventory.findCurios(ScaryInfections::isCorpsePart)
                .stream().map(slot -> BuiltInRegistries.ITEM.getKey(slot.stack().getItem())).toList()).orElse(List.of());
    }
}
