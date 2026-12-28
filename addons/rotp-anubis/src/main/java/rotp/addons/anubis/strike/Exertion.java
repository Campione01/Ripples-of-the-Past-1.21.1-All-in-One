package rotp.addons.anubis.strike;

import java.util.Optional;

import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.mechanics.resolve.ResolveModeEffect;

/**
 * What the blade's moves take from whoever makes them: the stamina of their Stand, or without one what they have eaten. A creature
 * does not tire. Server only.
 */
public final class Exertion {
    /** A plain slash of ten stamina points tires somebody without a Stand as much as any blow does in the game. */
    private static final float EXHAUSTION_OF_A_STAMINA_POINT = 0.01F;

    private Exertion() {}

    /** Whether they have that much strength left. Changes nothing. */
    public static boolean canPay(LivingEntity holder, float staminaPoints) {
        Optional<StandPower> stand = staminaOf(holder);
        if (stand.isPresent()) {
            // In Resolve the core lets a Stand go on without any left.
            return stand.get().isStaminaInfinite() || stand.get().getStamina() >= stand.get().getStaminaCostShare(staminaPoints)
                    || ResolveModeEffect.getResolveEffectLvl(holder) >= 0;
        }
        return !(holder instanceof Player player) || player.hasInfiniteMaterials() || player.level().getDifficulty() == Difficulty.PEACEFUL
                || player.getFoodData().getFoodLevel() > 0;
    }

    /** Takes it, or as much of it as is left. */
    public static void pay(LivingEntity holder, float staminaPoints) {
        if (staminaPoints <= 0) {
            return;
        }
        Optional<StandPower> stand = staminaOf(holder);
        if (stand.isPresent()) {
            stand.get().consumeStamina(staminaPoints);
        } else if (holder instanceof Player player) {
            player.causeFoodExhaustion(staminaPoints * EXHAUSTION_OF_A_STAMINA_POINT);
        }
    }

    /** Empty for whoever has no Stand, or one that does not tire. */
    static Optional<StandPower> staminaOf(LivingEntity holder) {
        return StandPower.getOptional(holder).filter(StandPower::hasPower).filter(StandPower::usesStamina);
    }
}
