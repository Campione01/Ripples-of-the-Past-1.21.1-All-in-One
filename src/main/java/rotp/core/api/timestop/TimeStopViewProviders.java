package rotp.core.api.timestop;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;

/** Add-ons describe their highest form and any resistance that grants sight. */
public final class TimeStopViewProviders {
    private static final Map<ResourceLocation, ViewProvider> PROVIDERS = new ConcurrentHashMap<>();

    private record ViewProvider(Predicate<ServerPlayer> highestForm, Predicate<ServerPlayer> resistanceActive) {}

    private TimeStopViewProviders() {}

    public static void register(ResourceLocation standType, Predicate<ServerPlayer> highestForm) {
        register(standType, highestForm, player -> false);
    }

    /** The resistance predicate must check whether the player is currently resisting a foreign stop. */
    public static void register(ResourceLocation standType, Predicate<ServerPlayer> highestForm,
            Predicate<ServerPlayer> resistanceActive) {
        if (PROVIDERS.putIfAbsent(standType, new ViewProvider(highestForm, resistanceActive)) != null) {
            throw new IllegalStateException("Duplicate time-stop view provider for " + standType);
        }
    }

    /** Returns the conditional sight grant without consulting or modifying movement permissions. */
    public static boolean canSee(ServerPlayer player) {
        StandPower power = PowerClass.STAND.get(player);
        if (power == null || !power.hasPower()) {
            return false;
        }
        ViewProvider provider = PROVIDERS.get(power.getPowerType().getId());
        return provider != null && ((power.getResolveLevel() >= power.getMaxResolveLevel()
                && provider.highestForm().test(player)) || provider.resistanceActive().test(player));
    }
}
