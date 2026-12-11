package rotp.addons.pearljam;

import rotp.core.api.stand.StandNullificationEvent;

import rotp.addons.pearljam.food.PearlJamFoodService;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Pearl Jam's row of the Disabler table (R773), on the core's Stand nullification.
 * <ul>
 * <li>PJ1: food that was injected or poisoned, on the ground and carried by creatures in range, loses its dish by the
 * unject ability's own path and is plain food again. A dish keeps its chef, but the chef's Stand is not what keeps the dish
 * up, so every one in range ends; containers stay.</li>
 * <li>PJ2: Pearl Jam has nothing else running.</li>
 * </ul>
 */
@EventBusSubscriber(modid = PearlJamAddon.MOD_ID)
public final class PearlJamNullification {
    private PearlJamNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        for (ItemEntity drop : level.getEntitiesOfClass(
                ItemEntity.class, event.getRegion())) {
            if (PearlJamFoodService.isPrepared(drop.getItem())) {
                // a new stack, so that the entity's synced item changes
                ItemStack plain = drop.getItem().copy();
                PearlJamFoodService.clearPrepared(plain);
                drop.setItem(plain);
            }
        }
        for (LivingEntity carrier : level.getEntitiesOfClass(
                LivingEntity.class, event.getRegion())) {
            clearCarried(carrier);
        }
    }

    private static void clearCarried(LivingEntity carrier) {
        if (carrier instanceof Player player) {
            Inventory inventory = player.getInventory();
            for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
                PearlJamFoodService.clearPrepared(inventory.getItem(slot));
            }
            PearlJamFoodService.clearPrepared(player.containerMenu.getCarried());
            return;
        }
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            PearlJamFoodService.clearPrepared(carrier.getItemBySlot(slot));
        }
    }
}
