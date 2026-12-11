package rotp.addons.madeinheaven.state;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.addons.madeinheaven.api.UniverseEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;

/**
 * The survivors' arrival (owner, round 1): every survivor, in every dimension, wakes at his bed or respawn point (the
 * world spawn without one, no anchor charge spent) with ordinary armour stowed in his inventory or at his feet when
 * it is full. He is dismounted first. Other creatures stay where they are. Offline survivors arrive at their next
 * login.
 */
public final class ArrivalService {
    private ArrivalService() {}

    /** Whether the player was moved now; a survivor arrives once per universe. */
    public static boolean arrive(ServerPlayer player, UniverseSavedData data) {
        if (data.exemptFromCut(player)) {
            UniverseResetService.retirePlayerReset(player, data);
            return false;
        }
        UniversePlayerData universe = UniversePlayerData.of(player);
        if (universe.epochSeen() >= data.epoch()) {
            data.arrived(player.getUUID());
            return false;
        }
        universe.seeEpoch(data.epoch());
        data.arrived(player.getUUID());
        if (!player.isAlive()) {
            // a respawn puts him at his respawn point anyway
            return false;
        }
        player.stopRiding();
        player.ejectPassengers();
        if (player.isSleeping()) {
            player.stopSleeping();
        }
        DimensionTransition target = player.findRespawnPositionAndUseSpawnBlock(true, DimensionTransition.DO_NOTHING);
        Vec3 position = target.pos();
        player.teleportTo(target.newLevel(), position.x, position.y, position.z, target.yRot(), target.xRot());
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        stowArmour(player);
        NeoForge.EVENT_BUS.post(new UniverseEvent.PlayerArrived(player));
        return true;
    }

    static void stowArmour(ServerPlayer player) {
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (slot.getType() != EquipmentSlot.Type.HUMANOID_ARMOR) {
                continue;
            }
            ItemStack armour = player.getItemBySlot(slot);
            if (armour.isEmpty() || armour.is(MadeInHeavenAddon.STAND_PROOF)) {
                continue;
            }
            player.setItemSlot(slot, ItemStack.EMPTY);
            ItemStack rest = armour.copy();
            player.getInventory().add(rest);
            if (!rest.isEmpty()) {
                dropAtFeet(player, rest);
            }
        }
        player.inventoryMenu.broadcastChanges();
    }

    static void dropAtFeet(ServerPlayer player, ItemStack stack) {
        ItemEntity item = new ItemEntity(player.level(), player.getX(), player.getY(), player.getZ(), stack,
                0.0D, 0.0D, 0.0D);
        item.setDefaultPickUpDelay();
        player.level().addFreshEntity(item);
    }
}
