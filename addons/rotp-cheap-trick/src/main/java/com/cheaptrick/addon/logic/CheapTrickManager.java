package com.cheaptrick.addon.logic;

import com.cheaptrick.addon.CheapTrickAddon;
import com.cheaptrick.addon.config.CheapTrickConfig;
import com.cheaptrick.addon.data.CheapTrickData;
import com.cheaptrick.addon.net.CheapTrickNetwork;
import com.cheaptrick.addon.util.CheapTrickDamage;
import java.util.Optional;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import rotp.core.api.stand.StandPowerTransitions.MutationQuery;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;

public final class CheapTrickManager {
    private CheapTrickManager() {}

    public static boolean isOnline(ServerPlayer player) {
        return player.connection != null && player.connection.isAcceptingMessages();
    }

    public static boolean isCarrier(LivingEntity entity) {
        return entity != null && entity.hasData(CheapTrickAddon.RIDER);
    }

    @Nullable
    static LivingEntity getOnlineCarrier(MinecraftServer server) {
        UUID id = CheapTrickData.get(server).getCarrier();
        if (id != null) {
            for (ServerLevel level : server.getAllLevels()) {
                if (level.getEntity(id) instanceof LivingEntity host && isCarrier(host)
                        && (!(host instanceof ServerPlayer player) || isOnline(player))) {
                    return host;
                }
            }
        }
        return null;
    }

    static void restoreHost(MinecraftServer server, LivingEntity host) {
        CheapTrickData data = CheapTrickData.get(server);
        if (data.isCarrier(host.getUUID())) {
            PowerClass.STAND.attachPower(host);
            if (!isCarrier(host)) {
                host.setData(CheapTrickAddon.RIDER, data.getGraceUntil());
            }
        }
    }

    static void protect(MinecraftServer server, LivingEntity host, long until) {
        CheapTrickData.get(server).setGraceUntil(until);
        host.setData(CheapTrickAddon.RIDER, until);
    }

    static long now(MinecraftServer server) {
        return server.overworld().getGameTime();
    }

    static boolean canReceive(ServerPlayer observer) {
        return observer.isAlive() && !observer.isSpectator() && isOnline(observer)
                && !(observer.isCreative() && CheapTrickConfig.ignoreCreativeObservers());
    }

    static void transfer(MinecraftServer server, LivingEntity carrier, LivingEntity observer) {
        CheapTrickData data = CheapTrickData.get(server);
        if (!data.beginResolution(now(server))) {
            return;
        }
        try {
            setCarrier(server, observer, true);
            CheapTrickDamage.kill(carrier);
            if (observer instanceof ServerPlayer player) {
                CheapTrickChat.tell(player, Component.translatable("cheaptrickaddon.chat.transfer"));
            }
        } finally {
            data.finishResolution();
        }
    }

    public static void discInserted(LivingEntity user, ItemStack stack) {
        if (isCarrier(user)) {
            var stand = StandDiscItem.getStandInstance(stack);
            if (stand != null && stand.getStandType() != CheapTrickAddon.CHEAP_TRICK.get()) {
                clear(user);
            }
        }
    }

    public static void clear(LivingEntity host) {
        if (isCarrier(host) && host.level() instanceof ServerLevel level
                && CheapTrickData.get(level.getServer()).isCarrier(host.getUUID())) {
            assign(level.getServer(), null);
            host.removeData(CheapTrickAddon.RIDER);
        }
    }

    public static void assign(MinecraftServer server, @Nullable LivingEntity carrier) {
        setCarrier(server, carrier, false);
    }

    private static void setCarrier(MinecraftServer server, @Nullable LivingEntity carrier, boolean transfer) {
        CheapTrickData data = CheapTrickData.get(server);
        UUID oldId = data.getCarrier();
        UUID newId = carrier == null ? null : carrier.getUUID();
        if (oldId != null && !oldId.equals(newId)) {
            MobAggression.release(server, oldId);
            LivingEntity old = getOnlineCarrier(server);
            if (old != null) {
                old.removeData(CheapTrickAddon.RIDER);
            }
            else {
                // An offline player may still hold a Cheap Trick Stand saved by an earlier build.
                data.revokeMirror(oldId);
            }
            CheapTrickChat.forgetPlayer(oldId);
        }
        data.setCarrier(newId, carrier == null ? "" : carrier.getName().getString(), transfer);
        if (carrier != null) {
            PowerClass.STAND.attachPower(carrier);
            protect(server, carrier, now(server) + CheapTrickConfig.transferGraceTicks());
        }
        CheapTrickNetwork.sendToAll(server);
    }

    /** Puts the look the carrier picked on Cheap Trick, for everybody; a request of anybody else changes nothing. */
    public static void chooseLook(ServerPlayer player, Optional<ResourceLocation> look) {
        CheapTrickData data = CheapTrickData.get(player.server);
        if (!data.isCarrier(player.getUUID())) {
            CheapTrickAddon.debug("{} asked for a look without carrying Cheap Trick", player.getGameProfile().getName());
        }
        else if (data.setLook(look)) {
            CheapTrickNetwork.sendToAll(player.server);
        }
    }

    public static boolean vetoGrant(MutationQuery query) {
        return CheapTrickAddon.CHEAP_TRICK.getId().equals(query.replacement().getStandId())
                && (!(query.target() instanceof ServerPlayer player) || !canAcquire(player));
    }

    private static boolean canAcquire(ServerPlayer player) {
        return CheapTrickConfig.enabled() && !CheapTrickData.get(player.server).hasCarrier();
    }

    public static boolean acquire(LivingEntity host) {
        if (host instanceof ServerPlayer player && canAcquire(player)) {
            assign(player.server, player);
            CheapTrickChat.tell(player, Component.translatable("cheaptrickaddon.chat.acquired"));
            return true;
        }
        return false;
    }

    // Retire a mirror saved by earlier builds, including an offline revocation.
    public static void reconcilePlayer(MinecraftServer server, ServerPlayer player) {
        CheapTrickData data = CheapTrickData.get(server);
        StandPower power = StandPower.get(player);
        if (power != null && power.getPowerType() == CheapTrickAddon.CHEAP_TRICK.get()) {
            power.setStand(null);
            if (!data.isMirrorRevoked(player.getUUID()) && !data.hasCarrier()) {
                acquire(player);
            }
        }
        data.acknowledgeRevocation(player.getUUID());
        restoreHost(server, player);
    }
}
