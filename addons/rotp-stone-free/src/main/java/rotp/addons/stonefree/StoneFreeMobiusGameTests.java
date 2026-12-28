package rotp.addons.stonefree;

import java.util.List;

import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * R775: the Mobius Strip charges for the user's inversion at its highest level, whichever of two counted effects (the two
 * C-Moon add-ons' inversions) comes first. Two vanilla effects stand in for them.
 */
@GameTestHolder("rotp_sf_barrier_review")
@PrefixGameTestTemplate(false)
public final class StoneFreeMobiusGameTests {
    private StoneFreeMobiusGameTests() {}

    @GameTest(template = "empty", templateNamespace = "rotp_sf_barrier_review", timeoutTicks = 20)
    public static void twoInversionsCountAtTheHighestLevelInEitherOrder(GameTestHelper helper) {
        MobEffectInstance high = new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 100, 2);
        MobEffectInstance low = new MobEffectInstance(MobEffects.WEAKNESS, 100, 0);
        MobEffectInstance other = new MobEffectInstance(MobEffects.DIG_SPEED, 100, 4);
        java.util.function.Predicate<Holder<MobEffect>> counted =
                effect -> effect.equals(MobEffects.MOVEMENT_SLOWDOWN) || effect.equals(MobEffects.WEAKNESS);
        int lowFirst = StoneFreeServices.inversionLevel(List.of(low, other, high), counted);
        int highFirst = StoneFreeServices.inversionLevel(List.of(high, other, low), counted);
        int none = StoneFreeServices.inversionLevel(List.of(other), counted);
        helper.assertTrue(lowFirst == 3 && highFirst == 3 && none == 0,
                "the inversion level depends on the effects' order, or counts another effect: " + lowFirst + ", "
                        + highFirst + ", " + none);
        helper.succeed();
    }
}
