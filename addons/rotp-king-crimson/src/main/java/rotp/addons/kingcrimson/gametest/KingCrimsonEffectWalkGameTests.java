package rotp.addons.kingcrimson.gametest;

import rotp.addons.kingcrimson.ability.KingCrimsonTimeEraseAbility;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.standpower.StandPower;

/**
 * R773 pass 3, a server crash: an erase that ends inside the game's own walk over its user's effects (removeAllEffects,
 * as D4C's spine rescue, /effect clear, Kraft Work and Made in Heaven's reset call it; the expiry in tickEffects) ends at
 * once, and its own effect changes come after the walk. Milk and the totem never walk over the erase: it is uncurable.
 */
@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonEffectWalkGameTests {
    private static final int CHARGE = KingCrimsonTimeEraseAbility.CHARGE_TICKS;
    private static final String ERASE = "kingcrimson_timeerase";

    private KingCrimsonEffectWalkGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 80, batch = "rotp_kingcrimson_effect_walk_clear")
    public static void clearingEveryEffectEndsTheEraseCleanly(GameTestHelper helper) {
        KingCrimsonEraseFixture fixture = new KingCrimsonEraseFixture(helper);
        fixture.floor(6, 6);
        ServerPlayer user = fixture.player("kc-walk-clear", 2.5D, 2.0D, 2.5D);
        StandPower power = fixture.kingCrimson(user, 4);
        user.addEffect(new MobEffectInstance(MobEffects.POISON, 400));
        helper.runAfterDelay(2, () -> fixture.guarded(() -> helper.assertTrue(fixture.holdErase(user).isActionSuccess,
                "Setup: the erase key was refused")));
        helper.runAfterDelay(3 + CHARGE, () -> fixture.guarded(() -> {
            helper.assertTrue(KingCrimsonEraseFixture.erasing(user) && user.hasEffect(KingCrimsonAddon.TIME_ERASE)
                    && !user.hasEffect(MobEffects.POISON), "Setup: the erase does not run, or kept the poison on");
            user.removeAllEffects();
            helper.assertTrue(!KingCrimsonEraseFixture.erasing(user), "the erase ran on after every effect was cleared");
        }));
        helper.runAfterDelay(5 + CHARGE, () -> fixture.guarded(() -> {
            assertEndedCleanly(helper, user, power);
            helper.assertTrue(user.hasEffect(MobEffects.POISON), "the poison the erase held back did not come back");
            fixture.release(user, KingCrimsonEraseFixture.ERASE_KEY);
            fixture.succeed();
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 80, batch = "rotp_kingcrimson_effect_walk_expiry")
    public static void anExpiringEraseEffectEndsTheEraseCleanly(GameTestHelper helper) {
        KingCrimsonEraseFixture fixture = new KingCrimsonEraseFixture(helper);
        fixture.floor(6, 6);
        ServerPlayer user = fixture.player("kc-walk-expiry", 2.5D, 2.0D, 2.5D);
        StandPower power = fixture.kingCrimson(user, 4);
        helper.runAfterDelay(2, () -> fixture.guarded(() -> helper.assertTrue(fixture.holdErase(user).isActionSuccess,
                "Setup: the erase key was refused")));
        helper.runAfterDelay(3 + CHARGE, () -> fixture.guarded(() -> {
            helper.assertTrue(KingCrimsonEraseFixture.erasing(user), "Setup: the erase does not run");
            // the effect runs out before the erase's own end, as when its user's time runs faster than the world's
            user.forceAddEffect(new MobEffectInstance(KingCrimsonAddon.TIME_ERASE, 1, 0, false, false, true), null);
            user.doTick();
            user.doTick();
            helper.assertTrue(!KingCrimsonEraseFixture.erasing(user), "the erase ran on after its effect expired");
        }));
        helper.runAfterDelay(5 + CHARGE, () -> fixture.guarded(() -> {
            assertEndedCleanly(helper, user, power);
            fixture.release(user, KingCrimsonEraseFixture.ERASE_KEY);
            fixture.succeed();
        }));
    }

    private static void assertEndedCleanly(GameTestHelper helper, ServerPlayer user, StandPower power) {
        helper.assertTrue(!user.hasEffect(KingCrimsonAddon.TIME_ERASE) && !user.hasEffect(MobEffects.INVISIBILITY)
                        && !user.hasEffect(ModStatusEffects.FULL_INVISIBILITY),
                "the erase left its effects on: " + user.getActiveEffects());
        helper.assertTrue(power.getAbilityCooldown(ERASE) > 0, "the erase's end set no cooldown");
    }
}
