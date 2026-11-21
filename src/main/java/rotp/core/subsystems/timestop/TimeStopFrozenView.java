package rotp.core.subsystems.timestop;

import java.util.Set;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import rotp.core.JojoModConfig;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;

final class TimeStopFrozenView {
    private static final Set<ResourceLocation> VIEW_ONLY_STANDS = Set.of(
            ResourceLocation.fromNamespaceAndPath("geraddon", "ger_stand"),
            ResourceLocation.fromNamespaceAndPath("rotp_mih", "made_in_heaven"),
            ResourceLocation.fromNamespaceAndPath("rotp_cm", "cmoon"),
            ResourceLocation.fromNamespaceAndPath("cmoon_rm", "cmoon"),
            ResourceLocation.fromNamespaceAndPath("jumping_jack_flash", "jumping_jack_flash"));

    private TimeStopFrozenView() {}

    static boolean shouldFreeze(ServerPlayer player, boolean canSee, boolean canMove) {
        if (canSee || canMove || JojoModConfig.getCommonConfigInstance(false).frozenPlayersCanSee.get()) {
            return false;
        }
        StandPower power = PowerClass.STAND.get(player);
        StandType stand = power != null && power.hasPower() ? power.getPowerType() : null;
        return !isViewOnlyStand(stand != null ? stand.getId() : null);
    }

    static boolean isViewOnlyStand(@Nullable ResourceLocation standId) {
        return standId != null && VIEW_ONLY_STANDS.contains(standId);
    }
}
