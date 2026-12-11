package rotp.addons.twoh.realm;

import java.util.UUID;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.InventoryCarrier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import net.neoforged.neoforge.event.entity.EntityMobGriefingEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import rotp.addons.twoh.StandProof;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.core.api.stand.WorldStateExemptions;

public final class RealmRules {
    private RealmRules() {}

    public static void register() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(RealmRules::onBreak);
        bus.addListener(RealmRules::onPlace);
        bus.addListener(RealmRules::onExplosion);
        bus.addListener(RealmRules::onMobGriefing);
        bus.addListener(EventPriority.LOWEST, LivingDropsEvent.class, RealmRules::onDrops);
        bus.addListener(EventPriority.LOWEST, LivingExperienceDropEvent.class, RealmRules::onExperience);
    }

    private static void onBreak(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof ServerLevel level
                && blocked(level, Vec3.atCenterOf(event.getPos()), event.getPlayer())) {
            event.setCanceled(true);
        }
    }

    private static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        if (event instanceof BlockEvent.EntityMultiPlaceEvent multiple) {
            if (multiple.getReplacedBlockSnapshots().stream()
                    .anyMatch(block -> blocked(level, Vec3.atCenterOf(block.getPos()), event.getEntity()))) {
                event.setCanceled(true);
            }
        } else if (blocked(level, Vec3.atCenterOf(event.getPos()), event.getEntity())) {
            event.setCanceled(true);
        }
    }

    private static boolean blocked(ServerLevel level, Vec3 at, Entity actor) {
        UUID owner = RealmService.arenaOwnerAt(level, at);
        return owner != null && (actor == null
                || (!owner.equals(actor.getUUID()) && !WorldStateExemptions.isExempt(actor)));
    }

    private static void onExplosion(ExplosionEvent.Detonate event) {
        if (event.getLevel() instanceof ServerLevel level) {
            event.getAffectedBlocks().removeIf(pos -> RealmService.arenaOwnerAt(level, Vec3.atCenterOf(pos)) != null);
            event.getAffectedEntities().removeIf(entity -> entity instanceof ItemEntity item && standProof(item.getItem())
                    && RealmService.arenaOwnerAt(level, item.position()) != null);
        }
    }

    private static void onMobGriefing(EntityMobGriefingEvent event) {
        if (event.getEntity().level() instanceof ServerLevel level
                && blocked(level, event.getEntity().position(), event.getEntity())) {
            event.setCanGrief(false);
        }
    }

    private static void onDrops(LivingDropsEvent event) {
        if (TwohSoulEnergy.realmBinding(event.getEntity()).isPresent()) {
            event.getDrops().removeIf(drop -> !standProof(drop.getItem()));
        }
    }

    private static void onExperience(LivingExperienceDropEvent event) {
        if (TwohSoulEnergy.realmBinding(event.getEntity()).isPresent()) {
            event.setDroppedExperience(0);
        }
    }

    static boolean standProof(ItemStack stack) {
        return StandProof.protects(stack);
    }

    /** Returns false if the entity or an item it holds still needs to be evacuated. */
    static boolean discardBound(Entity entity) {
        if (entity instanceof ItemEntity item && standProof(item.getItem())) {
            return false;
        }
        if (entity instanceof LivingEntity living) {
            for (EquipmentSlot slot : EquipmentSlot.values()) {
                ItemStack stack = living.getItemBySlot(slot);
                if (standProof(stack)) {
                    living.setItemSlot(slot, ItemStack.EMPTY);
                    if (living.spawnAtLocation(stack) == null) {
                        living.setItemSlot(slot, stack);
                        return false;
                    }
                }
            }
        }
        if (entity instanceof InventoryCarrier carrier) {
            Container inventory = carrier.getInventory();
            for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
                ItemStack stack = inventory.getItem(slot);
                if (standProof(stack)) {
                    inventory.setItem(slot, ItemStack.EMPTY);
                    if (entity.spawnAtLocation(stack) == null) {
                        inventory.setItem(slot, stack);
                        return false;
                    }
                }
            }
        }
        entity.discard();
        return true;
    }
}
