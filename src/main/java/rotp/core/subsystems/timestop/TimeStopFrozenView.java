package rotp.core.subsystems.timestop;

import java.util.Set;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import rotp.core.JojoModConfig;
import rotp.core.api.timestop.TimeStopViewProviders;
import rotp.core.impl.stands.theworld.TimeStopAbility;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;

final class TimeStopFrozenView {
    private static final Set<ResourceLocation> ALWAYS_VISIBLE_STANDS = Set.of(
            ResourceLocation.fromNamespaceAndPath("rotp_mih", "made_in_heaven"),
            ResourceLocation.fromNamespaceAndPath("rotp_cm", "cmoon"),
            ResourceLocation.fromNamespaceAndPath("cmoon_rm", "cmoon"),
            ResourceLocation.fromNamespaceAndPath("geraddon", "ger_stand"));

    private TimeStopFrozenView() {}

    static boolean shouldFreeze(ServerPlayer player) {
        if (JojoModConfig.getCommonConfigInstance(false).frozenPlayersCanSee.get()) {
            return false;
        }
        StandPower power = PowerClass.STAND.get(player);
        if (power == null || !power.hasPower()) {
            return true;
        }
        return !ALWAYS_VISIBLE_STANDS.contains(power.getPowerType().getId())
                && power.getMoveset().abilities.values().stream().noneMatch(
                        ability -> ability instanceof TimeStopAbility && ability.isAbilityUnlocked(power))
                && !TimeStopViewProviders.canSee(player);
    }
}
