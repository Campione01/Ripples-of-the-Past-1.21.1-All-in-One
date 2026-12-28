package com.cheaptrick.addon.logic;

import com.cheaptrick.addon.CheapTrickAddon;
import com.cheaptrick.addon.config.CheapTrickConfig;
import com.cheaptrick.addon.data.CheapTrickData;
import com.cheaptrick.addon.net.CheapTrickNetwork;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import rotp.core.api.stand.StandNullificationEvent;

@EventBusSubscriber(modid = CheapTrickAddon.MOD_ID)
public final class ServerEvents {
    private ServerEvents() {}

    @SubscribeEvent
    public static void onStandNullification(StandNullificationEvent.Others event) {
        MinecraftServer server = event.getLevel().getServer();
        LivingEntity carrier = CheapTrickManager.getOnlineCarrier(server);
        // The selected carrier is protected as a Stand owner but the curse is external.
        if (carrier == null || !carrier.isAlive() || event.getCaster() == carrier
                || !event.isInRange(carrier)
                || event.isContact() && !event.getContactBodies().contains(carrier)) {
            return;
        }
        CheapTrickManager.assign(server, null);
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (!CheapTrickConfig.enabled()) {
            return;
        }
        MinecraftServer server = event.getServer();
        int tick = server.getTickCount();
        LivingEntity carrier = CheapTrickManager.getOnlineCarrier(server);
        if (carrier == null) {
            return;
        }
        if (tick % CheapTrickConfig.gazeCheckInterval() == 0) {
            checkGaze(server, carrier);
            carrier = CheapTrickManager.getOnlineCarrier(server);
            if (carrier == null) {
                return;
            }
        }
        if (carrier.isAlive() && !carrier.isSpectator() && tick % CheapTrickConfig.hostilityInterval() == 0) {
            MobAggression.tick(server, carrier);
        }
        if (tick % 20 == 0) {
            long now = CheapTrickManager.now(server);
            if (carrier instanceof ServerPlayer player) {
                CheapTrickChat.tickPhrases(server, player, now);
            }
            CheapTrickChat.tickWhispers(server, carrier, now);
        }
    }

    static void checkGaze(MinecraftServer server, LivingEntity carrier) {
        CheapTrickData data = CheapTrickData.get(server);
        if (!CheapTrickConfig.enabled() || !carrier.isAlive() || carrier.isSpectator()
                || !data.isCarrier(carrier.getUUID())
                || !CheapTrickManager.isCarrier(carrier) || CheapTrickManager.now(server) < carrier.getData(CheapTrickAddon.RIDER)) {
            return;
        }
        LivingEntity observer = BackGazeDetector.detect(carrier);
        if (observer != null) {
            CheapTrickManager.transfer(server, carrier, observer);
        }
    }

    @SubscribeEvent
    public static void onMobJoin(EntityJoinLevelEvent event) {
        if (event.getEntity() instanceof Mob mob && event.getLevel() instanceof ServerLevel level) {
            CheapTrickManager.restoreHost(level.getServer(), mob);
        }
    }

    @SubscribeEvent
    public static void onMobRemoved(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof Mob mob && mob.getRemovalReason() != null
                && mob.getRemovalReason().shouldDestroy()) {
            CheapTrickManager.clear(mob);
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            CheapTrickChat.forgetPlayer(player.getUUID());
            CheapTrickManager.reconcilePlayer(player.server, player);
            CheapTrickNetwork.sendTo(player, CheapTrickData.get(player.server).getCarrier());
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        CheapTrickChat.forgetPlayer(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            CheapTrickManager.restoreHost(player.server, player);
            if (CheapTrickManager.isCarrier(player)) {
                CheapTrickManager.protect(player.server, player,
                        CheapTrickManager.now(player.server) + CheapTrickConfig.respawnGraceTicks());
            }
            CheapTrickNetwork.sendToAll(player.server, CheapTrickData.get(player.server).getCarrier());
        }
    }

    @SubscribeEvent
    public static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            CheapTrickNetwork.sendTo(player, CheapTrickData.get(player.server).getCarrier());
        }
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        CheapTrickChat.resetAll();
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        CheapTrickChat.resetAll();
    }
}
