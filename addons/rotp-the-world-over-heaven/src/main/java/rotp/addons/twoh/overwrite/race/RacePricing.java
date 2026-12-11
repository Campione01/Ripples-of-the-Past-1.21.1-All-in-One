package rotp.addons.twoh.overwrite.race;

import java.util.Map;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.Npc;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteCost.LivingKind;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.race.RaceOrder.Field;
import rotp.addons.twoh.overwrite.race.RaceOrder.Operation;
import rotp.core.api.entity.BossLikeEntities;
import rotp.core.api.entity.Humanoids;
import rotp.core.api.stand.StandSlots;

public final class RacePricing {
    private RacePricing() {}

    static double base(Operation operation, Map<Field, Double> before, Map<Field, Double> after) {
        if (operation == Operation.SUNLIGHT) return 250;
        if (operation == Operation.HAMON_HALF) return 320;
        return after.entrySet().stream().mapToDouble(entry -> {
            Field field = entry.getKey();
            double difference = Math.abs(entry.getValue() - before.get(field));
            if (field == Field.MODE) {
                return difference == 0 || operation == Operation.PILLARMAN_STAGE && before.get(Field.STAGE) < 3 ? 0 : 120;
            }
            return difference * rate(field);
        }).sum();
    }

    private static double rate(Field field) {
        return switch (field) {
            case STRENGTH, CONTROL -> 24;
            case BREATHING -> 4;
            case LESSON -> 90;
            case FULL_POWER -> 300;
            case STAGE -> 240;
            case MODE -> throw new IllegalArgumentException("Mode has a flat price");
            case XP -> 0.30;
            case TRAINING -> 8;
            case RESOLVE -> 3;
        };
    }

    static long quote(OverwriteCost cost, double base, LivingKind kind, float maxHealth, boolean beneficial,
            double multiplier) {
        return cost.price(base, 1, cost.livingFactor(kind, maxHealth, beneficial), 1, false, 1, multiplier).souls();
    }

    static long quote(ServerPlayer author, LivingEntity target, double base, boolean beneficial) {
        var kind = OverwriteCost.livingKind(BossLikeEntities.is(target), StandSlots.holdsAnyStand(target),
                target instanceof ServerPlayer, target instanceof Npc || Humanoids.is(target.getType(), author.serverLevel()),
                target instanceof Enemy);
        double multiplier = TwohConfig.value(TwohConfig.SOUL_COST_MULTIPLIER) * TwohConfig.value(TwohConfig.COST_MULTIPLIER_LIVING);
        return quote(new OverwriteCost(OverwriteDefinitions.current().tuning()), base, kind, target.getMaxHealth(), beneficial, multiplier);
    }
}
