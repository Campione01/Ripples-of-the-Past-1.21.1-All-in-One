package rotp.core.api.timestop;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;

/** Add-ons describe their highest form. The core applies the current Stand's Resolve cap. */
public final class TimeStopViewProviders {
    private static final Map<ResourceLocation, Predicate<ServerPlayer>> HIGHEST_FORMS = new ConcurrentHashMap<>();

    private TimeStopViewProviders() {}

    public static void register(ResourceLocation standType, Predicate<ServerPlayer> highestForm) {
        if (HIGHEST_FORMS.putIfAbsent(standType, highestForm) != null) {
            throw new IllegalStateException("Duplicate time-stop view provider for " + standType);
        }
    }

    /** Returns the conditional sight grant without consulting or modifying movement permissions. */
    public static boolean canSee(ServerPlayer player) {
        StandPower power = PowerClass.STAND.get(player);
        if (power == null || !power.hasPower()) {
            return false;
        }
        Predicate<ServerPlayer> highestForm = HIGHEST_FORMS.get(power.getPowerType().getId());
        return highestForm != null && power.getResolveLevel() >= power.getMaxResolveLevel()
                && highestForm.test(player);
    }
}
