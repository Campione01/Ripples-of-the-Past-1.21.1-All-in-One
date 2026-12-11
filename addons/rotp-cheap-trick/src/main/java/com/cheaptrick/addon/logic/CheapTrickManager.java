package com.cheaptrick.addon.logic;

import com.cheaptrick.addon.CheapTrickAddon;
import com.cheaptrick.addon.config.CheapTrickConfig;
import com.cheaptrick.addon.data.CheapTrickData;
import com.cheaptrick.addon.net.CheapTrickNetwork;
import com.cheaptrick.addon.util.CheapTrickDamage;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import rotp.core.api.stand.StandPowerTransitions.MutationQuery;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;

public final class CheapTrickManager {
    private CheapTrickManager() {}

    public static boolean isOnline(ServerPlayer player) {
        return player.connection != null && player.connection.isAcceptingMessages();
    }

    public static boolean isCarrier(LivingEntity entity) {
        return entity instanceof ServerPlayer player
                && CheapTrickData.get(player.server).isCarrier(player.getUUID());
    }

    @Nullable
    static ServerPlayer getOnlineCarrier(MinecraftServer server) {
        UUID id = CheapTrickData.get(server).getCarrier();
        ServerPlayer carrier = id == null ? null : server.getPlayerList().getPlayer(id);
        return carrier != null && isOnline(carrier) ? carrier : null;
    }

    public static void setGrace(MinecraftServer server, UUID player, long until) {
        CheapTrickData.get(server).setGrace(player, until, now(server));
    }

    static long now(MinecraftServer server) {
        return server.overworld().getGameTime();
    }

    static boolean canReceive(ServerPlayer observer) {
        if (!observer.isAlive() || observer.isSpectator() || !isOnline(observer)
                || observer.isCreative() && CheapTrickConfig.ignoreCreativeObservers()) {
            return false;
        }
        StandPower power = StandPower.get(observer);
        return CheapTrickConfig.coexist() || power == null || !power.hasPower() || hasMirror(power);
    }

    static boolean transferByPlayerGaze(MinecraftServer server, ServerPlayer carrier, ServerPlayer observer) {
        CheapTrickData data = CheapTrickData.get(server);
        if (!data.isCarrier(carrier.getUUID()) || carrier.getUUID().equals(observer.getUUID())
                || carrier.level() != observer.level() || !canReceive(observer)
                || !data.beginResolution(now(server))) {
            return false;
        }
        try {
            setCarrier(server, observer, true);
            setGrace(server, carrier.getUUID(), now(server) + CheapTrickConfig.transferGraceTicks());
            CheapTrickDamage.kill(carrier);
            CheapTrickChat.tell(observer, Component.translatable("cheaptrickaddon.chat.transfer"));
            CheapTrickAddon.debug("Cheap Trick transfer: {} -> {}", carrier.getGameProfile().getName(),
                    observer.getGameProfile().getName());
            return true;
        } finally {
            data.finishResolution();
        }
    }

    static boolean killByMobGaze(MinecraftServer server, ServerPlayer carrier) {
        CheapTrickData data = CheapTrickData.get(server);
        long now = now(server);
        if (!data.isCarrier(carrier.getUUID()) || !data.beginResolution(now)) {
            return false;
        }
        try {
            setGrace(server, carrier.getUUID(), now + Math.max(CheapTrickConfig.respawnGraceTicks(), 20));
            CheapTrickDamage.kill(carrier);
            CheapTrickAddon.debug("A mob saw the back of carrier {}: the carrier was killed, the Stand stays",
                    carrier.getGameProfile().getName());
            return true;
        } finally {
            data.finishResolution();
        }
    }

    public static void assign(MinecraftServer server, @Nullable ServerPlayer carrier) {
        setCarrier(server, carrier, false);
    }

    private static void setCarrier(MinecraftServer server, @Nullable ServerPlayer carrier, boolean transfer) {
        CheapTrickData data = CheapTrickData.get(server);
        UUID oldId = data.getCarrier();
        UUID newId = carrier == null ? null : carrier.getUUID();
        data.setCarrier(newId, carrier == null ? "" : carrier.getGameProfile().getName(), transfer);

        if (oldId != null && !oldId.equals(newId)) {
            MobAggression.release(server, oldId);
            ServerPlayer old = server.getPlayerList().getPlayer(oldId);
            if (old == null || !isOnline(old)) {
                data.revokeMirror(oldId);
            } else {
                removeMirror(StandPower.get(old));
            }
            CheapTrickChat.forgetPlayer(oldId);
        }
        if (carrier != null) {
            setGrace(server, newId, now(server) + CheapTrickConfig.transferGraceTicks());
            giveMirror(StandPower.get(carrier));
        }
        CheapTrickNetwork.sendToAll(server, newId);
    }

    public static boolean vetoGrant(MutationQuery query) {
        if (!CheapTrickAddon.CHEAP_TRICK.getId().equals(query.replacement().getStandId())) {
            return false;
        }
        if (!(query.target() instanceof ServerPlayer player)) {
            return true;
        }
        CheapTrickData data = CheapTrickData.get(player.server);
        return !data.isCarrier(player.getUUID())
                && (!CheapTrickConfig.enabled() || data.hasCarrier() || data.isMirrorRevoked(player.getUUID()));
    }

    public static void onMirrorGranted(ServerPlayer player) {
        CheapTrickData data = CheapTrickData.get(player.server);
        if (CheapTrickConfig.enabled() && isOnline(player) && !data.hasCarrier()
                && !data.isMirrorRevoked(player.getUUID())) {
            assign(player.server, player);
            CheapTrickChat.tell(player, Component.translatable("cheaptrickaddon.chat.acquired"));
        }
    }

    public static void reconcilePlayer(MinecraftServer server, ServerPlayer player) {
        CheapTrickData data = CheapTrickData.get(server);
        StandPower power = StandPower.get(player);
        if (power == null || data.isResolving()) {
            return;
        }
        UUID id = player.getUUID();
        if (data.isMirrorRevoked(id)) {
            removeMirror(power);
            data.acknowledgeRevocation(id);
        } else if (CheapTrickConfig.enabled()) {
            if (data.isCarrier(id)) {
                giveMirror(power);
            } else if (hasMirror(power)) {
                if (data.hasCarrier()) {
                    removeMirror(power);
                    CheapTrickAddon.debug("Removed a surplus Cheap Trick from {}", player.getGameProfile().getName());
                } else {
                    onMirrorGranted(player);
                }
            }
        }
    }

    private static boolean hasMirror(StandPower power) {
        return power != null && power.getPowerType() == CheapTrickAddon.CHEAP_TRICK.get();
    }

    private static void giveMirror(StandPower power) {
        if (power != null && !power.hasPower()) {
            StandType stand = StandType.fromId(CheapTrickAddon.CHEAP_TRICK.getId());
            if (stand != null) {
                power.setStand(stand);
            }
        }
    }

    private static void removeMirror(StandPower power) {
        if (hasMirror(power)) {
            power.setStand(null);
        }
    }
}
