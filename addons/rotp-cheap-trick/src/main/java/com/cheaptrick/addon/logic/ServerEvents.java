package com.cheaptrick.addon.logic;

import com.cheaptrick.addon.CheapTrickAddon;
import com.cheaptrick.addon.compat.RequiemCompat;
import com.cheaptrick.addon.config.CheapTrickConfig;
import com.cheaptrick.addon.data.CheapTrickData;
import com.cheaptrick.addon.entity.CheapTrickEntity;
import com.cheaptrick.addon.net.CheapTrickNetwork;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import rotp.core.api.creature.CreatureTurnedEvent;
import rotp.core.api.entity.HostIdChangedEvent;
import rotp.core.api.history.event.WorldRewindEvent;
import rotp.core.api.stand.StandNullificationEvent;

@EventBusSubscriber(modid = CheapTrickAddon.MOD_ID)
public final class ServerEvents {
    private ServerEvents() {}

    @SubscribeEvent
    public static void onStandNullification(StandNullificationEvent.Others event) {
        MinecraftServer server = event.getLevel().getServer();
        LivingEntity carrier = CheapTrickManager.getOnlineCarrier(server);
        LivingEntity reached = carrier != null ? carrier : CheapTrickBodies.find(server);
        // It is nobody's own Stand: neither the caster nor a carrier who is spared as a Stand user keeps it.
        if (reached != null && reached.isAlive() && event.isInRange(reached)
                && (!event.isContact() || event.getContactBodies().contains(reached))) {
            CheapTrickManager.assign(server, null);
        }
    }

    @SubscribeEvent
    public static void onWorldRewound(WorldRewindEvent.Post event) {
        CheapTrickManager.rewound(event.getServer());
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        CheapTrickErasure.settle(server);
        CheapTrickManager.settle(server);
        CheapTrickBodies.shareWounds(server);
        CheapTrickBodies.settle(server);
    }

    /**
     * One tick of the body: all that Cheap Trick does by itself. In stopped time the body has none, whoever stopped it, and
     * while time is erased nothing of it happens.
     */
    public static void act(ServerLevel level, CheapTrickEntity body) {
        if (!CheapTrickConfig.enabled() || CheapTrickHunt.isErased(level)) {
            return;
        }
        MinecraftServer server = level.getServer();
        LivingEntity carrier = CheapTrickManager.getOnlineCarrier(server);
        if (carrier == null) {
            CheapTrickHunt.tick(level, body);
            return;
        }
        int tick = server.getTickCount();
        if (tick % CheapTrickConfig.gazeCheckInterval() == 0) {
            checkGaze(server, carrier);
            if (!CheapTrickManager.isCarrier(carrier)) {
                return;
            }
        }
        CheapTrickGrip.tick(server, carrier, body);
        if (!CheapTrickManager.isCarrier(carrier) || CheapTrickManager.now(server) < CheapTrickData.get(server).heldUntil()) {
            return;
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
        long now = CheapTrickManager.now(server);
        boolean held = now < data.heldUntil();
        // While Requiem holds it, no look does anything but hers, which goes on holding it.
        LivingEntity observer = BackGazeDetector.detect(carrier, held ? RequiemCompat::zeroes : anybody -> true);
        if (observer != null && RequiemCompat.zeroes(observer)) {
            data.hold(now + CheapTrickHunt.ZEROED_TICKS);
            if (!held) {
                CheapTrickBodies.showZero(server);
            }
        }
        else if (observer != null) {
            CheapTrickManager.part(server, carrier, observer);
        }
    }

    @SubscribeEvent
    public static void onMobJoin(EntityJoinLevelEvent event) {
        if (event.getEntity() instanceof Mob mob && event.getLevel() instanceof ServerLevel level) {
            CheapTrickManager.restoreHost(level.getServer(), mob);
        }
    }

    // Seen, it has left them before the wound that kills them.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        CheapTrickManager.died(event.getEntity());
    }

    @SubscribeEvent
    public static void onMobRemoved(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof Mob mob && mob.getRemovalReason() != null
                && mob.getRemovalReason().shouldDestroy()) {
            CheapTrickManager.removed(mob);
        }
    }

    @SubscribeEvent
    public static void onTurned(CreatureTurnedEvent event) {
        CheapTrickManager.turned(event.getFrom(), event.getInto());
    }

    @SubscribeEvent
    public static void onHostIdChanged(HostIdChangedEvent event) {
        CheapTrickManager.renamed(event.getHost(), event.getFormerId());
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            CheapTrickChat.forgetPlayer(player.getUUID());
            CheapTrickManager.reconcilePlayer(player.server, player);
            CheapTrickNetwork.sendTo(player);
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
            CheapTrickNetwork.sendToAll(player.server);
        }
    }

    @SubscribeEvent
    public static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            CheapTrickNetwork.sendTo(player);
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
