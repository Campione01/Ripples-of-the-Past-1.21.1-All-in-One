package rotp.addons.twoh.realm;

import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleSupplier;

import net.minecraft.server.level.ServerPlayer;
import rotp.addons.twoh.CorpsePower;
import rotp.addons.twoh.TwohCorpsePower;

public final class RealmEvolution {
    private static volatile Settings settings = new Settings(() -> true, () -> 2.0);

    private RealmEvolution() {}

    public record Settings(BooleanSupplier corpseUnlocks, DoubleSupplier regenBase) {
        public Settings {
            Objects.requireNonNull(corpseUnlocks);
            Objects.requireNonNull(regenBase);
        }
    }

    public static Settings configure(BooleanSupplier corpseUnlocks, DoubleSupplier regenBase) {
        Settings previous = settings;
        settings = new Settings(corpseUnlocks, regenBase);
        return previous;
    }

    public static void configureCorpseUnlocks(BooleanSupplier corpseUnlocks) {
        configure(corpseUnlocks, settings.regenBase());
    }

    public static int absorbedParts(ServerPlayer player) {
        return absorbedParts(player, settings.corpseUnlocks());
    }

    static double soulRegenMultiplier(ServerPlayer player) {
        Settings current = settings;
        return Math.pow(current.regenBase().getAsDouble(),
                TwohCorpsePower.effectiveParts(absorbedParts(player, current.corpseUnlocks())));
    }

    private static int absorbedParts(ServerPlayer player, BooleanSupplier corpseUnlocks) {
        if (!corpseUnlocks.getAsBoolean() || !CorpsePower.hasAbsorbedPublication()) {
            return CorpsePower.PART_COUNT;
        }
        return CorpsePower.absorbedParts(player);
    }
}
