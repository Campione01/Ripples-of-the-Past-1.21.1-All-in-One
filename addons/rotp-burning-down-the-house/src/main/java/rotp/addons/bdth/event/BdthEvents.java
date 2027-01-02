package rotp.addons.bdth.event;

import java.util.ArrayList;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.bdth.BdthAddon;
import rotp.addons.bdth.computer.GhostComputerService;
import rotp.addons.bdth.data.GhostUserData;
import rotp.addons.bdth.entity.GhostObjectEntity;
import rotp.addons.bdth.item.GhostItem;
import rotp.addons.bdth.network.BdthPayloads;
import rotp.addons.bdth.room.GhostCrackRecords;
import rotp.addons.bdth.room.GhostCreatureVisits;
import rotp.addons.bdth.room.GhostRoomPreparation;
import rotp.addons.bdth.room.GhostRoomService;
import rotp.addons.bdth.room.GhostRoomWorldData;
import rotp.addons.bdth.room.GhostTransitions;
import rotp.core.api.entity.HostIdChangedEvent;

@EventBusSubscriber(modid = BdthAddon.MOD_ID)
public final class BdthEvents {
    private BdthEvents() {}

    @SubscribeEvent
    public static void onHostIdChanged(HostIdChangedEvent event) {
        ServerPlayer host = event.getHost();
        GhostRoomWorldData rooms = GhostRoomWorldData.get(host.server);
        if (rooms != null) {
            rooms.playerGoesOnAs(event.getFormerId(), host.getUUID());
        }
        // the crack itself has the former id as its owner: no longer recorded, it goes
        GhostCrackRecords.get(host.server).setActiveCrack(event.getFormerId(), null);
    }

    @SubscribeEvent
    public static void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        markSync(event.getEntity());
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        markSync(event.getEntity());
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        markSync(event.getEntity());
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        GhostComputerService.endSession(event.getEntity().getUUID());
    }

    private static void markSync(Player player) {
        if (player instanceof ServerPlayer) {
            GhostUserData.get(player).markForSync();
        }
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            GhostUserData data = GhostUserData.get(player);
            if (data.consumeSyncNeeded()) {
                PacketDistributor.sendToPlayer(player, new BdthPayloads.DataSync(new ArrayList<>(data.getInvited()),
                        data.getPocket().countStacks()));
            }
        }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        GhostTransitions.tick();
        GhostRoomPreparation.tick(event.getServer());
        GhostCreatureVisits.tickPendingReturns(event.getServer());
    }

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel level && level.dimension() == BdthAddon.GHOST_ROOM) {
            GhostRoomService.tickGhostLevel(level);
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        GhostRoomPreparation.stop(event.getServer());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        GhostTransitions.clear();
        GhostRoomService.clear();
        GhostComputerService.clear();
    }

    /** A tossed ghost item becomes a ghost object; when that object cannot be added the item drops as usual. */
    @SubscribeEvent
    public static void onItemToss(ItemTossEvent event) {
        ItemEntity dropped = event.getEntity();
        ItemStack stack = dropped.getItem();
        if (!(stack.getItem() instanceof GhostItem) || dropped.level().isClientSide() || stack.getCount() != 1) {
            return;
        }
        Player player = event.getPlayer();
        Vec3 look = player.getLookAngle();
        Vec3 pos = player.position().add(new Vec3(look.x, 0.0, look.z).normalize());
        if (GhostObjectEntity.spawn(player.level(), stack, pos, player.getYRot() + 180.0F) != null) {
            event.setCanceled(true);
        }
    }
}
