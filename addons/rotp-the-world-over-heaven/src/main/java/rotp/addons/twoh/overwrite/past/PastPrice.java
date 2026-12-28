package rotp.addons.twoh.overwrite.past;

import java.util.Map;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteCost.LivingKind;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.revive.ReviveSnapshot;
import rotp.addons.twoh.overwrite.taken.TakenHitRules;
import rotp.core.api.overwrite.OperationSchema.Intent;
import rotp.core.api.overwrite.PriceTerms;
import rotp.core.api.overwrite.WriteRequest;

/**
 * What a rewrite costs, in souls before the factors of the realm and the server. A being weighs what it weighs for every
 * other overwrite. The points of a wound are the recorded ones, so a price does not change while the wound heals.
 */
final class PastPrice {
    private PastPrice() {}

    private static OverwriteCost cost() {
        return new OverwriteCost(OverwriteDefinitions.current().tuning());
    }

    private static LivingKind kind(int bits) {
        return OverwriteCost.livingKind((bits & ReviveSnapshot.BOSS) != 0, (bits & ReviveSnapshot.STAND_USER) != 0,
                (bits & ReviveSnapshot.PLAYER) != 0, (bits & ReviveSnapshot.HUMANOID) != 0, (bits & ReviveSnapshot.MONSTER) != 0);
    }

    private static LivingKind kind(ServerPlayer writer, LivingEntity being) {
        return being == writer ? LivingKind.SELF : kind(ReviveSnapshot.kindBitsOf(being));
    }

    /** By how much a being makes everything about it dearer; oneself costs the plain price. */
    static double weight(ServerPlayer writer, LivingEntity being) {
        return being == writer ? 1 : cost().livingFactor(kind(writer, being), being.getMaxHealth(), false);
    }

    /** For points of health that come back; for oneself the price of the last blow taken back. */
    static double back(ServerPlayer writer, LivingEntity being, double points) {
        if (being == writer) {
            var own = TakenHitRules.current();
            return Math.max(own.leastPriceSouls(), own.pricePerPointSouls() * points);
        }
        var prices = PastRules.current().prices().wounds();
        return weight(writer, being) * Math.max(prices.leastSouls(), prices.wholeHealthSouls() * points / being.getMaxHealth());
    }

    /** For points of health that are taken: that part of the whole life. */
    static double taken(ServerPlayer writer, LivingEntity being, double points) {
        return cost().harmLiving(kind(writer, being), points, being.getMaxHealth(), 1, 1).rawSouls();
    }

    /** For a being that is no more, as when it is erased. */
    static double erased(ServerPlayer writer, LivingEntity being) {
        return cost().eraseLiving(kind(writer, being), being.getHealth(), being.getMaxHealth(), 1).rawSouls();
    }

    /** For a life that comes back. */
    static double life(PastBody body, boolean ownFollower) {
        return cost().revive(kind(body.kindBits()), body.maxHealth(), ownFollower, 1).rawSouls();
    }

    /** What the writer pays in the end for something that costs the same in every Heaven. */
    static long paid(double souls) {
        double multiplier = TwohConfig.value(TwohConfig.SOUL_COST_MULTIPLIER) * TwohConfig.COST_MULTIPLIER_LIVING.get();
        return (long) Math.ceil(souls * multiplier);
    }

    /** What a benefit costs as an overwrite of its own; the plain base for one that has no price there. */
    static double benefit(String effect, int level) {
        var operation = OverwriteDefinitions.current().operation(PastProvider.BENEFIT);
        if (operation == null) return 0;
        double base = operation.options().contains(effect) ? operation.optionBaseCost(effect) : operation.baseCost();
        return base * level;
    }

    /** What this effect costs where effects are written on somebody, before the factor of the being; 0 for one that is not offered there. */
    static double offered(String effect, boolean beneficial) {
        var operation = OverwriteDefinitions.current().operation(beneficial ? PastProvider.BENEFIT : PastProvider.HARM);
        return operation != null && operation.enabled() && operation.options().contains(effect) ? operation.optionBaseCost(effect) : 0;
    }

    /**
     * The host multiplies by the option's base cost and by its own factor for the target, so both are taken out of the
     * total here.
     */
    static PriceTerms terms(WriteRequest request, LivingEntity being, Intent intent, double souls) {
        String option = request.parameters().option();
        double base = OverwriteDefinitions.current().operation(request.operationId()).optionBaseCost(option);
        double host = base * cost().livingFactor(kind(ReviveSnapshot.kindBitsOf(being)), being.getMaxHealth(), intent == Intent.BENEFICIAL);
        return new PriceTerms(option, 1, host == 0 ? 0 : souls / host, Map.of(), intent);
    }
}
