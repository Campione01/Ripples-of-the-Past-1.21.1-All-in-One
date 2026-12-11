package rotp.addons.madeinheaven.state;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.mojang.logging.LogUtils;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import org.slf4j.Logger;
import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.addons.madeinheaven.MadeInHeavenServerConfig;
import rotp.core.api.time.TimeImmunities;
import rotp.core.api.time.event.UniverseResetExemptionEvent;

final class UniverseInventoryReset {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String APPLIED_GENERATION = "rotp_mih.inventoryResetGeneration";

    private UniverseInventoryReset() {}

    static void onCosmicEntry(ServerPlayer owner, UniverseSavedData data, Set<UUID> knownPlayers) {
        if (!MadeInHeavenServerConfig.resetOtherPlayersInventory()) {
            return;
        }
        MinecraftServer server = owner.getServer();
        ServerLevel overworld = server.overworld();
        long rewindPoint = overworld.getGameTime();
        // Merged crossings leave the legacy rewind epoch alone and count this reset at the end of WHITE.
        int resetNumber = data.resetCount() + 1;
        int generation = data.nextInventoryResetGeneration();
        UUID ownerId = owner.getUUID();
        Set<UUID> online = new HashSet<>();
        online.add(ownerId);
        for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
            if (!online.add(player.getUUID())) {
                continue;
            }
            try {
                if (TimeImmunities.exemptFromRewind(player, rewindPoint)) {
                    UniverseResetExemptionEvent.post(player, MadeInHeavenAddon.id(MadeInHeavenAddon.UNIVERSE_RESET_NAME),
                            resetNumber, rewindPoint, ownerId, owner.getDisplayName());
                }
                else {
                    clearOnce(player, generation);
                }
            }
            catch (RuntimeException | LinkageError error) {
                logFailure(player.getUUID(), generation, error);
            }
        }
        for (UUID player : knownPlayers) {
            if (!online.contains(player)) {
                try {
                    if (!TimeImmunities.exemptFromRewind(overworld, player, rewindPoint)) {
                        data.queueInventoryReset(player, generation);
                    }
                }
                catch (RuntimeException | LinkageError error) {
                    logFailure(player, generation, error);
                }
            }
        }
    }

    static void onPlayerLogin(ServerPlayer player, UniverseSavedData data) {
        int generation = data.consumeInventoryReset(player.getUUID());
        try {
            if (generation > 0 && MadeInHeavenServerConfig.resetOtherPlayersInventory()) {
                clearOnce(player, generation);
            }
        }
        catch (RuntimeException | LinkageError error) {
            logFailure(player.getUUID(), generation, error);
        }
    }

    private static void clearOnce(ServerPlayer player, int generation) {
        CompoundTag persistent = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        if (persistent.getInt(APPLIED_GENERATION) >= generation) {
            return;
        }
        // Saved with the inventory. A stale world record must not erase items obtained after this reset.
        persistent.putInt(APPLIED_GENERATION, generation);
        player.getPersistentData().put(Player.PERSISTED_NBT_TAG, persistent);
        player.getInventory().clearContent();
        player.getInventory().setChanged();

        InventoryMenu inventoryMenu = player.inventoryMenu;
        for (int slot = InventoryMenu.CRAFT_SLOT_START; slot < InventoryMenu.CRAFT_SLOT_END; slot++) {
            inventoryMenu.getSlot(slot).set(ItemStack.EMPTY);
        }
        inventoryMenu.getSlot(InventoryMenu.RESULT_SLOT).set(ItemStack.EMPTY);
        inventoryMenu.setCarried(ItemStack.EMPTY);
        if (player.containerMenu != inventoryMenu) {
            player.containerMenu.setCarried(ItemStack.EMPTY);
            player.containerMenu.broadcastChanges();
        }
        inventoryMenu.broadcastChanges();

        if (ModList.get().isLoaded("curios")) {
            CuriosInventoryReset.clear(player);
        }
    }

    private static void logFailure(UUID player, int generation, Throwable error) {
        LOGGER.error("Failed to clear inventory for player {} in MiH reset {}", player, generation, error);
    }
}
