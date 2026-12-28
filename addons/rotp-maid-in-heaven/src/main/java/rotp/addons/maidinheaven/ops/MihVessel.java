package rotp.addons.maidinheaven.ops;

import java.util.UUID;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.neoforged.fml.ModList;

import rotp.addons.d4c.api.D4CLoveTrainVessel;
import rotp.addons.maidinheaven.backpack.DiscBackpack;
import rotp.addons.maidinheaven.config.MihConfig;
import rotp.core.api.stand.StandSlots;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

public final class MihVessel {
    private static final ResourceLocation TICKET = ResourceLocation.fromNamespaceAndPath("rotp_ttr", "ticket_to_ride");

    private MihVessel() {}

    private static boolean hasCorpseMod() {
        ModList mods = ModList.get();
        return mods != null && mods.isLoaded("rotp_d4c");
    }

    private static boolean supported() {
        return hasCorpseMod() && ModList.get().isLoaded(TICKET.getNamespace());
    }

    public static boolean supportsCorpsePanel(Predicate<CustomPacketPayload.Type<?>> hasChannel) {
        return hasCorpseMod() && D4CLoveTrainVessel.supportsCorpsePanel(hasChannel);
    }

    public static boolean supportsCorpsePanel(ServerPlayer owner) {
        return owner.connection != null && owner.connection.getConnection().channel() != null
                && supportsCorpsePanel(owner.connection::hasChannel);
    }

    public static void openCorpsePanel(ServerPlayer owner, Mob maid) {
        if (hasCorpseMod()) D4CLoveTrainVessel.openCorpsePanel(owner, maid);
    }

    public static boolean canToggle() {
        return supported() && MihConfig.allowDiscStandsForMaid() && MihDiscStands.available();
    }

    public static boolean isAllowed(Mob maid) {
        return supported() && D4CLoveTrainVessel.isAllowed(maid);
    }

    public static int stage(Mob maid) {
        return supported() ? D4CLoveTrainVessel.mummificationStage(maid) : 0;
    }

    public static boolean toggle(ServerPlayer owner, Mob maid) {
        if (!canToggle() || !maid.isAlive() || maid.level() != owner.level() || !MihMaids.isOwner(maid, owner)) {
            return false;
        }
        D4CLoveTrainVessel.setAllowed(maid, !D4CLoveTrainVessel.isAllowed(maid));
        return true;
    }

    public static boolean isCarrying(Mob maid) {
        return supported() && D4CLoveTrainVessel.isCarrying(maid);
    }

    static int protectedSlot(Mob maid) {
        if (isCarrying(maid)) {
            for (int slot = 1; slot <= StandSlots.extraSlots(maid); slot++) {
                StandPower power = StandSlots.power(maid, slot);
                if (power != null && power.getStandInstance().filter(MihVessel::isTicket).isPresent()) {
                    return slot;
                }
            }
        }
        return 0;
    }

    static boolean isTicket(StandInstance stand) {
        return TICKET.equals(stand.getStandId());
    }

    @Nullable
    public static UUID backingDisc(Mob maid) {
        if (protectedSlot(maid) == 0) {
            return null;
        }
        for (DiscBackpack.Entry entry : DiscBackpack.front(maid, MihDiscStands.FRONT_SCAN)) {
            StandInstance stand = DiscBackpack.standOf(entry.disc());
            if (stand != null && isTicket(stand)) {
                return entry.id();
            }
        }
        return null;
    }

    static boolean blocksMove(ServerPlayer owner, Mob maid, DiscBackpack.Entry entry) {
        if (!entry.id().equals(backingDisc(maid))) {
            return false;
        }
        MihOperations.refuse(owner, "vessel_disc");
        return true;
    }
}
