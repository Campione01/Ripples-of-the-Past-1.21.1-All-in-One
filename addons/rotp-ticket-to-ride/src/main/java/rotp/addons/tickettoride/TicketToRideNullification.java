package rotp.addons.tickettoride;

import java.util.UUID;

import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.powersystem.standpower.entity.StandEntity;

import rotp.addons.tickettoride.entity.DeadPhotoMementoEntity;
import rotp.addons.tickettoride.state.LoveTrainService;
import rotp.addons.tickettoride.state.TearsHazardService;
import rotp.addons.tickettoride.state.TearsWoundService;
import rotp.addons.tickettoride.state.TicketToRideBehaviorService;
import rotp.addons.tickettoride.state.TraceEnchantService;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Ticket to Ride's rows of the Disabler table (R773), on the core's Stand nullification (Gold Experience Requiem's Disabler).
 * <ul>
 * <li>TR1: the Tears of a creature in range that another user marked, and the TNT, creepers and bees his Tears spawned (the
 * ones carrying the hazard marker of another user).</li>
 * <li>TR2: Love Train on every creature in range: a passenger's shared effect, and another user's own train.</li>
 * <li>TR3: another user's Dead Photo Mementos, unlucky horses and misfortune mobs in range.</li>
 * <li>TR4: Trace On on items on the ground and carried by creatures in range, back to their own enchantments.</li>
 * </ul>
 * A shared Love Train keeps no owner, so it ends on the caster too; his own power is never touched.
 */
@EventBusSubscriber(modid = TicketToRideAddon.MOD_ID)
public final class TicketToRideNullification {
    private TicketToRideNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        for (LivingEntity creature : level.getEntitiesOfClass(LivingEntity.class, event.getRegion())) {
            if (isAnothersSummon(event, creature)) {
                creature.discard();
                continue;
            }
            if (!(creature instanceof StandEntity) && creature.hasData(TicketToRideAddon.TEARS_WOUND_STATE)
                    && TicketToRideAddon.woundState(creature).active()
                    && !event.isCaster(TicketToRideAddon.woundState(creature).ownerUuid())) {
                TearsWoundService.clear(creature);
            }
            if (!event.sparesHelp()) {
                LoveTrainService.removeShared(creature);
                if (!event.isCastersOwn(creature)) {
                    LoveTrainService.deactivate(creature);
                }
            }
            undoTraceOnCarried(level, creature);
        }
        for (Entity hazard : level.getEntitiesOfClass(Entity.class, event.getRegion(),
                entity -> TearsHazardService.hazardMarker(entity) != null
                        && !event.isCaster(TearsHazardService.hazardMarker(entity)))) {
            hazard.discard();
        }
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, event.getRegion())) {
            // the stack in the entity's data changes only through setItem, which tells the clients
            ItemStack stack = item.getItem().copy();
            if (TraceEnchantService.undo(level, stack)) {
                item.setItem(stack);
            }
        }
    }

    private static boolean isAnothersSummon(StandNullificationEvent event, LivingEntity creature) {
        if (creature instanceof DeadPhotoMementoEntity memento) {
            return !event.isCaster(memento.ownerUuid());
        }
        UUID horseOwner = TicketToRideBehaviorService.horseOwner(creature);
        if (horseOwner != null) {
            return !event.isCaster(horseOwner);
        }
        UUID summoner = TicketToRideBehaviorService.summonOwner(creature);
        return summoner != null && !event.isCaster(summoner);
    }

    // a mob's or a player's own stacks change where they lie, which their equipment and menu syncs see
    private static void undoTraceOnCarried(ServerLevel level, LivingEntity creature) {
        if (creature instanceof Player player) {
            Inventory inventory = player.getInventory();
            for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
                TraceEnchantService.undo(level, inventory.getItem(slot));
            }
            return;
        }
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            TraceEnchantService.undo(level, creature.getItemBySlot(slot));
        }
    }
}
