package com.cheaptrick.addon.logic;

import com.cheaptrick.addon.CheapTrickAddon;
import com.cheaptrick.addon.data.CheapTrickData;
import com.cheaptrick.addon.data.CheapTrickData.Loose;
import com.cheaptrick.addon.data.CheapTrickData.Place;
import com.cheaptrick.addon.entity.BackSeat;
import com.cheaptrick.addon.entity.CheapTrickEntity;
import javax.annotation.Nullable;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import rotp.core.api.healing.CrazyDiamondRestoreExtension;
import rotp.core.api.healing.ExternalRestoreContext;
import rotp.core.api.healing.ExternalRestoreResult;
import rotp.core.api.healing.LivingRestoreContext;
import rotp.core.api.healing.RestoreAugmentation;
import rotp.core.init.power.ModStands;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** The ways to be rid of Cheap Trick that hurt nobody. */
public final class CheapTrickRescue {
    private CheapTrickRescue() {}

    /**
     * Off this back, without any harm, and back to where it came from.
     *
     * @return false when this one does not carry it
     */
    public static boolean sendHome(LivingEntity host) {
        CheapTrickData data = dataOf(host);
        if (data == null || !data.isCarrier(host.getUUID())) {
            return false;
        }
        MinecraftServer server = host.getServer();
        long now = CheapTrickManager.now(server);
        Place seat = new Place(host.level().dimension(), BackSeat.on(host));
        CheapTrickGrip.letGo(CheapTrickBodies.find(server));
        CheapTrickManager.leaveBack(server, host, homeward(server, data, CheapTrickHunt.tornFrom(seat, host, null, now)));
        return true;
    }

    /** The loose body, back to where it came from; its prey has five seconds of peace. False when it is not loose. */
    private static boolean sendHome(CheapTrickEntity body) {
        CheapTrickData data = dataOf(body);
        if (data == null || data.loose() == null) {
            return false;
        }
        MinecraftServer server = body.getServer();
        long now = CheapTrickManager.now(server);
        CheapTrickGrip.letGo(body);
        data.setLoose(homeward(server, data, data.loose().hanging(now + CheapTrickHunt.TORN_OFF_TICKS)));
        return true;
    }

    /** It flies home; to another level it does not fly, it is there. */
    private static Loose homeward(MinecraftServer server, CheapTrickData data, Loose from) {
        Place home = data.home();
        if (home == null || server.getLevel(home.level()) == null) {
            return from;
        }
        boolean here = home.level().equals(from.place().level());
        return new Loose(here ? from.place() : home, from.health(), from.prey(), null, here ? home : null, from.calmUntil());
    }

    /**
     * Cheap Trick on a disc, and nowhere else any more.
     *
     * @param hostOrBody who carries it, or its body, on a back or loose
     * @return empty when it is not there
     */
    public static ItemStack takeDisc(Entity hostOrBody) {
        CheapTrickData data = dataOf(hostOrBody);
        if (data == null) {
            return ItemStack.EMPTY;
        }
        LivingEntity from = hostOrBody instanceof CheapTrickEntity body && CheapTrickBodies.isKnown(body) && body.isAlive() ? body
                : hostOrBody instanceof LivingEntity host && data.isCarrier(host.getUUID()) ? host : null;
        if (from == null) {
            return ItemStack.EMPTY;
        }
        ItemStack disc = StandDiscItem.withStand(new StandInstance(CheapTrickAddon.CHEAP_TRICK.get()));
        CheapTrickManager.assign(hostOrBody.getServer(), null);
        StandDiscItem.markPutOut(from, disc);
        return disc;
    }

    /** A blow of Crazy Diamond on the body on a back restores it to where it was. */
    public static boolean isRestoredBy(DamageSource blow) {
        return isCrazyDiamond(blow.getDirectEntity());
    }

    private static boolean isCrazyDiamond(@Nullable Entity striker) {
        return striker instanceof StandEntity stand && ModStands.CRAZY_DIAMOND.getId().equals(stand.getStandType());
    }

    @Nullable
    private static CheapTrickData dataOf(Entity entity) {
        return entity.level() instanceof ServerLevel level ? CheapTrickData.get(level.getServer()) : null;
    }

    /** Crazy Diamond's restoring: of the host, from whatever side, or of the body itself. */
    public static final class Restoring implements CrazyDiamondRestoreExtension {
        @Override
        public ExternalRestoreResult restoreExternal(ExternalRestoreContext context) {
            if (!(context.target() instanceof CheapTrickEntity body)) {
                return ExternalRestoreResult.unhandled();
            }
            LivingEntity host = body.host();
            boolean sent = host != null ? sendHome(host) : sendHome(body);
            return ExternalRestoreResult.handled(sent, sent, 0);
        }

        @Override
        public RestoreAugmentation afterLivingRestoreAttempt(LivingRestoreContext context) {
            return CheapTrickManager.isCarrier(context.target()) && sendHome(context.target())
                    ? new RestoreAugmentation(true, true, 0) : RestoreAugmentation.none();
        }
    }
}
