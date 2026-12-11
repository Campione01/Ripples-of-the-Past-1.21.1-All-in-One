package rotp.addons.achtungbaby;

import rotp.core.api.stand.StandNullificationEvent;

import rotp.addons.achtungbaby.entity.InvisibilityRuneEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Achtung Baby's rows of the Disabler table (R773), on the core's Stand nullification.
 * <ul>
 * <li>AB1: another user's Invisibility Rune in flight is discarded.</li>
 * <li>AB4: items that were made invisible, on the ground and carried by creatures in range, are visible again by the
 * item toggle's own path. They keep no owner, so every one in range ends; containers stay.</li>
 * <li>AB5: the blocks remembered as invisible in range are forgotten. The set keeps no owner either. It was never sent
 * to a client (see BlockItemMixin), so there is nothing to resync.</li>
 * <li>AB6: another user's Perfect Invisibility and Ghost mode in range end by the toggle's and the ghost's own paths.</li>
 * <li>AB2 and AB3 are the vanilla effects, which the core's clear takes off players.</li>
 * </ul>
 */
@EventBusSubscriber(modid = AchtungBabyAddon.MOD_ID)
public final class AchtungBabyNullification {
    private AchtungBabyNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        for (InvisibilityRuneEntity rune : level.getEntitiesOfClass(
                InvisibilityRuneEntity.class,
                event.getRegion(),
                rune -> !event.isCastersOwn(rune))) {
            rune.discard();
        }
        for (ServerPlayer player : level.getEntitiesOfClass(
                ServerPlayer.class,
                event.getRegion(),
                player -> !event.isCastersOwn(player))) {
            var state = AchtungBabyAddon.state(player);
            if (state.ghostMode()) {
                AchtungBabyService.endGhost(player);
            }
            if (state.perfectInvisible()) {
                AchtungBabyService.togglePerfect(player);
            }
        }
        for (ItemEntity drop : level.getEntitiesOfClass(
                ItemEntity.class, event.getRegion())) {
            if (AchtungBabyService.isInvisible(drop.getItem())) {
                // a new stack, so that the entity's synced item changes
                ItemStack visible = drop.getItem().copy();
                AchtungBabyService.toggleItem(visible);
                drop.setItem(visible);
            }
        }
        for (LivingEntity carrier : level.getEntitiesOfClass(
                LivingEntity.class, event.getRegion())) {
            showCarried(carrier);
        }
        if (level.hasData(AchtungBabyAddon.INVISIBLE_BLOCKS)) {
            for (BlockPos pos : level.getData(
                    AchtungBabyAddon.INVISIBLE_BLOCKS).positions()) {
                if (event.isInRange(pos)) {
                    AchtungBabyService.unmarkBlockInvisible(level, pos);
                }
            }
        }
    }

    private static void showCarried(LivingEntity carrier) {
        if (carrier instanceof Player player) {
            Inventory inventory = player.getInventory();
            for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
                show(inventory.getItem(slot));
            }
            show(player.containerMenu.getCarried());
            return;
        }
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            show(carrier.getItemBySlot(slot));
        }
    }

    private static void show(ItemStack stack) {
        if (AchtungBabyService.isInvisible(stack)) {
            AchtungBabyService.toggleItem(stack);
        }
    }
}
