package com.cheaptrick.addon.logic;

import com.cheaptrick.addon.CheapTrickAddon;
import com.cheaptrick.addon.compat.TwohCompat;
import com.cheaptrick.addon.config.CheapTrickConfig;
import com.cheaptrick.addon.data.CheapTrickData;
import com.cheaptrick.addon.data.CheapTrickData.Loose;
import com.cheaptrick.addon.data.CheapTrickData.Place;
import com.cheaptrick.addon.entity.BackSeat;
import com.cheaptrick.addon.entity.CheapTrickEntity;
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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import rotp.core.api.simulation.EntitySimulations;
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

    /** Who carries it now and is in the world. */
    @Nullable
    public static LivingEntity host(MinecraftServer server) {
        return getOnlineCarrier(server);
    }

    @Nullable
    static LivingEntity getOnlineCarrier(MinecraftServer server) {
        UUID id = CheapTrickData.get(server).getCarrier();
        LivingEntity host = id == null ? null : loaded(server, id);
        return host != null && isCarrier(host) && (!(host instanceof ServerPlayer player) || isOnline(player)) ? host : null;
    }

    @Nullable
    private static LivingEntity loaded(MinecraftServer server, UUID id) {
        for (ServerLevel level : server.getAllLevels()) {
            if (level.getEntity(id) instanceof LivingEntity body) {
                return body;
            }
        }
        return null;
    }

    /** A creature goes on as another one, and takes Cheap Trick along on its back. */
    static void turned(LivingEntity former, LivingEntity body) {
        if (!(former.level() instanceof ServerLevel level)) {
            return;
        }
        MinecraftServer server = level.getServer();
        CheapTrickData data = CheapTrickData.get(server);
        if (data.loose() != null && data.loose().prey().equals(former.getUUID())) {
            data.setLoose(data.loose().withPrey(body.getUUID()));
        }
        if (isCarrier(former) && data.isCarrier(former.getUUID())) {
            MobAggression.release(server, former.getUUID());
            CheapTrickChat.forgetPlayer(former.getUUID());
            former.removeData(CheapTrickAddon.RIDER);
            data.goOnAs(body.getUUID(), body.getName().getString());
            seated(server, body);
        }
    }

    /** A player has another id from now on: what is known of them under the former one is theirs. */
    static void renamed(ServerPlayer player, UUID former) {
        CheapTrickData data = CheapTrickData.get(player.server);
        if (data.loose() != null && data.loose().prey().equals(former)) {
            data.setLoose(data.loose().withPrey(player.getUUID()));
        }
        if (data.isCarrier(former)) {
            data.goOnAs(player.getUUID(), player.getName().getString());
        }
        if (data.isMirrorRevoked(former)) {
            data.acknowledgeRevocation(former);
            data.revokeMirror(player.getUUID());
        }
    }

    private static void seated(MinecraftServer server, LivingEntity host) {
        restoreHost(server, host);
        CheapTrickNetwork.sendToAll(server);
    }

    /** Whoever leaves the world loses Cheap Trick, unless {@link #settle} finds them back. */
    static void removed(Mob mob) {
        if (isCarrier(mob) && mob.level() instanceof ServerLevel level) {
            CheapTrickData data = CheapTrickData.get(level.getServer());
            if (data.isCarrier(mob.getUUID())) {
                CheapTrickData.Seat seat = data.seat();
                clear(mob);
                data.vacated(seat);
            }
        }
    }

    /**
     * The whole world went back, and our record with it, after everybody else in it: whoever had Cheap Trick until then, and
     * has it no more by the record, is rid of it. Whoever has it again gets it at the end of the tick.
     */
    static void rewound(MinecraftServer server) {
        CheapTrickData data = CheapTrickData.get(server);
        for (ServerLevel level : server.getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof LivingEntity being && isCarrier(being) && !data.isCarrier(being.getUUID())) {
                    MobAggression.release(server, being.getUUID());
                    CheapTrickChat.forgetPlayer(being.getUUID());
                    being.removeData(CheapTrickAddon.RIDER);
                }
            }
        }
        CheapTrickNetwork.sendToAll(server);
    }

    /**
     * At the end of a tick: a rewind takes a creature or a player out of the world and makes them anew, a creature maybe as
     * what it was before it turned. Our record goes back with the whole world, but not with one place.
     */
    static void settle(MinecraftServer server) {
        CheapTrickData data = CheapTrickData.get(server);
        CheapTrickData.Seat seat = data.takeVacated();
        if (data.hasCarrier()) {
            LivingEntity host = loaded(server, data.getCarrier());
            if (host != null && !isCarrier(host)) {
                seated(server, host);
            }
        }
        else if (seat != null && !data.exists()) {
            seat.ids().stream().map(id -> loaded(server, id)).filter(body -> body instanceof Mob && body.isAlive()).findFirst()
                    .ifPresent(host -> {
                        data.sit(seat, host.getUUID(), host.getName().getString());
                        seated(server, host);
                    });
        }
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

    /** The carrier's back was seen: Cheap Trick leaves it, which wounds them once, and is after the one who saw it. */
    static void part(MinecraftServer server, LivingEntity carrier, LivingEntity observer) {
        CheapTrickData data = CheapTrickData.get(server);
        if (!data.beginResolution(now(server))) {
            return;
        }
        try {
            Place place = new Place(carrier.level().dimension(), BackSeat.on(carrier));
            CheapTrickGrip.letGo(CheapTrickBodies.find(server));
            leaveBack(server, carrier, CheapTrickHunt.lockedOn(place, observer, now(server)));
            data.setHome(place);
            CheapTrickDamage.curse(carrier, CheapTrickBodies.find(server));
        } finally {
            data.finishResolution();
        }
    }

    /** Off this back, which it is on, without any harm. */
    static void leaveBack(MinecraftServer server, LivingEntity carrier, Loose state) {
        MobAggression.release(server, carrier.getUUID());
        CheapTrickChat.forgetPlayer(carrier.getUUID());
        carrier.removeData(CheapTrickAddon.RIDER);
        CheapTrickData.get(server).setLoose(state);
        CheapTrickEntity body = CheapTrickBodies.find(server);
        if (body != null) {
            body.hangAt(state.place().at(), state.health());
        }
        CheapTrickNetwork.sendToAll(server);
    }

    /** The loose body has reached its prey: whoever saw the back it left, or the host it was torn from. */
    static void touch(MinecraftServer server, LivingEntity prey, boolean looked) {
        if (TwohCompat.isUser(prey)) {
            CheapTrickErasure.erase(server, prey);
            return;
        }
        setCarrier(server, prey, looked);
        if (looked && prey instanceof ServerPlayer player) {
            CheapTrickChat.tell(player, Component.translatable("cheaptrickaddon.chat.transfer"));
        }
    }

    /** A host died whose back nobody had seen, or the only one the loose body is ever after: it dies with them. */
    static void died(LivingEntity being) {
        if (!(being.level() instanceof ServerLevel level) || EntitySimulations.isSimulated(being)) {
            return;
        }
        CheapTrickData data = CheapTrickData.get(level.getServer());
        if (data.isCarrier(being.getUUID()) || data.loose() != null && data.loose().prey().equals(being.getUUID())) {
            CheapTrickEntity body = CheapTrickBodies.find(level.getServer());
            if (body != null) {
                body.level().broadcastEntityEvent(body, EntityEvent.POOF);
            }
            assign(level.getServer(), null);
            being.removeData(CheapTrickAddon.RIDER);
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

    /** Given to this one, wherever it was before; null: it is gone from the world. */
    public static void assign(MinecraftServer server, @Nullable LivingEntity carrier) {
        setCarrier(server, carrier, false);
        if (carrier != null) {
            CheapTrickData.get(server).setHome(Place.of(carrier));
        }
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
        return CheapTrickConfig.enabled() && !CheapTrickData.get(player.server).exists();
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
            if (!data.isMirrorRevoked(player.getUUID()) && !data.exists()) {
                acquire(player);
            }
        }
        data.acknowledgeRevocation(player.getUUID());
        restoreHost(server, player);
    }
}
