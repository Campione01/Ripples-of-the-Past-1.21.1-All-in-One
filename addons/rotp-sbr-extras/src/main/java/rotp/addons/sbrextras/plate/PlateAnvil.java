package rotp.addons.sbrextras.plate;

import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.CrafterMenu;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.AnvilUpdateEvent;
import rotp.addons.sbrextras.FeatureState;

public final class PlateAnvil {
    private PlateAnvil() {}

    static void preview(AnvilUpdateEvent event) {
        ItemStack input = event.getLeft();
        if (!input.is(PlateFeature.ITEM.get()) || !event.getRight().isEmpty() || event.getName() == null) {
            return;
        }
        String next = event.getName().trim();
        if (!NumberPlate.valid(next)) {
            // Ordinary custom names remain vanilla names, never race numbers.
            return;
        }
        NumberPlate plate = NumberPlate.get(input);
        if (next.equals(plate.number()) && !input.has(DataComponents.CUSTOM_NAME)
                || !check(event.getPlayer(), input, next, false)) {
            event.setCanceled(true);
            return;
        }
        ItemStack output = input.copy();
        NumberPlate.set(output, plate.renumber(next));
        output.remove(DataComponents.CUSTOM_NAME);
        event.setOutput(output);
        event.setCost(1);
    }

    /** Preview and pickup use the current server state. A failed pickup cannot cost XP. */
    public static boolean check(Player player, ItemStack input, String name, boolean commit) {
        if (!(player instanceof ServerPlayer serverPlayer) || !input.is(PlateFeature.ITEM.get())
                || name == null || !NumberPlate.valid(name.trim())) {
            return true;
        }
        var server = serverPlayer.server;
        return RaceRoster.get(server).renumber(FeatureState.get(server), NumberPlate.get(input), name.trim(), commit,
                serverPlayer.getUUID());
    }

    static void settingsChanged(FeatureState.Changed event) {
        for (var player : event.server.getPlayerList().getPlayers()) {
            if (player.containerMenu instanceof AnvilMenu menu && menu.getSlot(0).getItem().is(PlateFeature.ITEM.get())) {
                menu.createResult();
                menu.broadcastChanges();
            } else if (player.containerMenu instanceof CrafterMenu crafter) {
                crafter.slotChanged(crafter, 0, crafter.getSlot(0).getItem());
                crafter.broadcastChanges();
            }
        }
    }
}
