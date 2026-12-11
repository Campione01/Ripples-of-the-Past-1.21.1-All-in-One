package rotp.addons.twoh;

import rotp.addons.twoh.item.DioDiaryItem;
import rotp.core.api.sinner.SinnerSoulLedger;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Shared ascension conditions for item use, the diary, and progress cues. */
public final class HeavenPlace {
    private static final int NEW_MOON = 4;
    private static final int MOON_CYCLE = 8;

    private HeavenPlace() {}

    public enum Missing {
        STAND, SOULS, STAR, PLACE, MOON, FRIEND, PASSWORDS, COURAGE, NONE
    }

    public static boolean atPlace(Player player) {
        return distance(player) <= radius();
    }

    public static double distance(Player player) {
        if (!player.level().dimension().equals(dimension())) {
            return Double.POSITIVE_INFINITY;
        }
        double dx = player.getX() - (x() + 0.5);
        double dz = player.getZ() - (z() + 0.5);
        return Math.hypot(dx, dz);
    }

    public static boolean isNewMoonNight(Player player) {
        Level level = player.level();
        return level.getMoonPhase() == NEW_MOON && isNight(level) && skyOpen(player);
    }

    public static int nightsUntilNewMoon(Level level) {
        return (NEW_MOON - level.getMoonPhase() + MOON_CYCLE) % MOON_CYCLE;
    }

    public static Missing firstMissing(Player player, ItemStack diary) {
        StandPower power = StandPower.get(player);
        if (!diary.is(TwohItems.DIO_DIARY.get()) || !player.isAlive() || power == null || !power.canUsePower()
                || power.getPowerType() != ModStands.THE_WORLD.get() || !power.isSummoned()) {
            return Missing.STAND;
        }
        if (!SinnerSoulLedger.isComplete(diary)) {
            return Missing.SOULS;
        }
        if (!DioDiaryItem.hasStar(diary)) {
            return Missing.STAR;
        }
        if (needsPlace() && !atPlace(player)) {
            return Missing.PLACE;
        }
        if (needsMoon() && !isNewMoonNight(player)) {
            return Missing.MOON;
        }
        if (player instanceof ServerPlayer serverPlayer) {
            if (TwohAscensionRequirements.friend(serverPlayer).isEmpty()) {
                return Missing.FRIEND;
            }
            if (!TwohAscensionRequirements.allAdvancementsComplete(serverPlayer)) {
                return Missing.PASSWORDS;
            }
        }
        return Missing.NONE;
    }

    public static boolean needsPlace() {
        return TwohConfig.value(TwohConfig.ASCENSION_NEEDS_PLACE);
    }

    public static boolean needsMoon() {
        return TwohConfig.value(TwohConfig.ASCENSION_NEEDS_NEW_MOON);
    }

    public static int x() {
        return TwohConfig.value(TwohConfig.HEAVEN_PLACE_X);
    }

    public static int z() {
        return TwohConfig.value(TwohConfig.HEAVEN_PLACE_Z);
    }

    public static int radius() {
        return TwohConfig.value(TwohConfig.HEAVEN_PLACE_RADIUS);
    }

    public static ResourceKey<Level> dimension() {
        var id = ResourceLocation.parse(TwohConfig.value(TwohConfig.HEAVEN_PLACE_DIMENSION));
        return ResourceKey.create(Registries.DIMENSION, id);
    }

    public static boolean isNight(Level level) {
        long time = level.getDayTime() % 24000L;
        return time >= 13000L && time <= 23000L;
    }

    public static boolean skyOpen(Player player) {
        return player.level().canSeeSky(BlockPos.containing(player.getEyePosition()));
    }
}
