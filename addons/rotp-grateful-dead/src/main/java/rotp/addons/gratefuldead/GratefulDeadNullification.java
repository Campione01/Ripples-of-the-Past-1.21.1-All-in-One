package rotp.addons.gratefuldead;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

import rotp.addons.gratefuldead.state.BlockAgingData;
import rotp.addons.gratefuldead.state.ItemAgingState;
import rotp.addons.gratefuldead.state.LivingAgingState;
import rotp.core.api.stand.StandNullificationEvent;

/**
 * The Grateful Dead's rows of the Disabler table (R773).
 * <ul>
 * <li>GD1: the aging aura is a Stand effect, which the core ends through its stop(), as AgingAuraEffect.removeAll
 * does: nothing to answer here.</li>
 * <li>GD2: the aging of creatures in range ends at once, whoever's it is but the caster's; an aging that keeps no
 * owner ends too.</li>
 * <li>GD3: aged blocks in range, aged items on the ground and aged items carried by creatures in range lose their
 * aging. A block already turned to dust or a withered plant stays.</li>
 * </ul>
 */
@EventBusSubscriber(modid = GratefulDeadAddon.MOD_ID)
public final class GratefulDeadNullification {
    private GratefulDeadNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        for (LivingEntity living : level.getEntitiesOfClass(LivingEntity.class, event.getRegion(), LivingEntity::isAlive)) {
            if (living.hasData(GratefulDeadAddon.LIVING_AGING)) {
                LivingAgingState state = LivingAgingState.get(living);
                if (state.active() && !event.isCaster(state.owner().orElse(null))) {
                    state.clearImmediately(living);
                }
            }
            clearCarried(event, living);
        }
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, event.getRegion(), ItemEntity::isAlive)) {
            ItemStack stack = item.getItem().copy();
            if (clearItem(event, stack)) {
                item.setItem(stack);
            }
        }
        BlockAgingData blocks = BlockAgingData.get(level);
        for (BlockAgingData.Entry entry : blocks.entriesInChunksOf(event.getRegion())) {
            if (event.isInRange(entry.position()) && !event.isCaster(entry.owner())) {
                blocks.remove(level, entry.position());
            }
        }
    }

    private static void clearCarried(StandNullificationEvent event, LivingEntity living) {
        if (living instanceof Player player) {
            boolean changed = false;
            for (int index = 0; index < player.getInventory().getContainerSize(); index++) {
                changed |= clearItem(event, player.getInventory().getItem(index));
            }
            if (changed) {
                player.getInventory().setChanged();
                player.containerMenu.broadcastChanges();
            }
            return;
        }
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            clearItem(event, living.getItemBySlot(slot));
        }
    }

    private static boolean clearItem(StandNullificationEvent event, ItemStack stack) {
        ItemAgingState state = stack.get(GratefulDeadAddon.ITEM_AGING);
        if (state == null || event.isCaster(state.owner().orElse(null))) {
            return false;
        }
        stack.remove(GratefulDeadAddon.ITEM_AGING);
        return true;
    }
}
