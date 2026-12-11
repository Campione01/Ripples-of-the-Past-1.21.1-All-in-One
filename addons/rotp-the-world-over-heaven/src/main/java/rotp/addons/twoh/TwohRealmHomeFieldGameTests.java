package rotp.addons.twoh;

import java.io.IOException;
import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.realm.RealmArrivalFixtures;
import rotp.addons.twoh.realm.RealmService;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.timestop.TimeStopBehaviorPolicies;
import rotp.core.init.ModDamageTypes;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.util.functions.DamageUtil;

/**
 * Unwired-audit C2, C3 and C12 (12-03): the home field's values reach what they are for. In the own realm the aura
 * armor takes 35 % and blocks Stand attacks below its threshold, cooldowns run twice as fast and a time stop starts at
 * no stamina; out of it the ordinary 20 %, no Stand block, ordinary cooldowns and the ordinary startup cost.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohRealmHomeFieldGameTests {
    private static final String COOLDOWN = "barrage";

    private TwohRealmHomeFieldGameTests() {}

    @GameTest(template = "empty", batch = "twoh_home_field", timeoutTicks = 100)
    public static void c2AuraArmorInTheRealmTakes35AndBlocksStandAttacks(GameTestHelper helper) throws IOException {
        inRealm(helper, (caster, power) -> {
            var stand = power.getSummonedStandEntity();
            var standAttack = DamageUtil.make(helper.getLevel(), ModDamageTypes.STAND_ATTACK, stand, caster);
            helper.assertTrue(reduce(caster, standAttack, 10).isCanceled(), "C2_REALM_STAND_ATTACK_NOT_BLOCKED");
            var big = reduce(caster, caster.damageSources().generic(), 40);
            helper.assertTrue(!big.isCanceled() && Math.abs(big.getAmount() - 26.0F) < 1.0E-4,
                    "C2_REALM_REDUCTION " + big.getAmount());
        });
    }

    @GameTest(template = "empty", batch = "twoh_home_field", timeoutTicks = 100)
    public static void c2AuraArmorOutsideTheRealmStays20WithoutTheStandBlock(GameTestHelper helper) {
        var caster = caster(helper);
        var power = twoh(helper, caster);
        var stand = power.getSummonedStandEntity();
        var standAttack = DamageUtil.make(helper.getLevel(), ModDamageTypes.STAND_ATTACK, stand, caster);
        var hit = reduce(caster, standAttack, 10);
        helper.assertTrue(!hit.isCanceled() && Math.abs(hit.getAmount() - 8.0F) < 1.0E-4,
                "C2_OUTSIDE_STAND_ATTACK " + hit.isCanceled() + " " + hit.getAmount());
        var big = reduce(caster, caster.damageSources().generic(), 40);
        helper.assertTrue(!big.isCanceled() && Math.abs(big.getAmount() - 32.0F) < 1.0E-4,
                "C2_OUTSIDE_REDUCTION " + big.getAmount());
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_home_field", timeoutTicks = 100)
    public static void c3CooldownsRunTwiceAsFastOnlyInTheRealm(GameTestHelper helper) throws IOException {
        var outside = twoh(helper, caster(helper));
        helper.assertValueEqual(cooldownAfter(outside, 100, 50), 50, "C3_OUTSIDE_COOLDOWN");
        inRealm(helper, (caster, power) -> {
            helper.assertValueEqual(cooldownAfter(power, 100, 50), 0, "C3_REALM_COOLDOWN");
            RealmService.back(caster);
            helper.assertTrue(!TwohRealm.isInOwnRealm(caster), "C3_STILL_IN_THE_REALM");
            helper.assertValueEqual(cooldownAfter(power, 100, 50), 50, "C3_AFTER_THE_REALM_COOLDOWN");
        });
    }

    @GameTest(template = "empty", batch = "twoh_home_field", timeoutTicks = 100)
    public static void c12TimeStopStartsAtNoStaminaOnlyInTheRealm(GameTestHelper helper) throws IOException {
        var outside = twoh(helper, caster(helper));
        helper.assertTrue(startupCost(outside, 40.0F) == 40.0F, "C12_OUTSIDE_STARTUP " + startupCost(outside, 40.0F));
        inRealm(helper, (caster, power) -> helper.assertTrue(startupCost(power, 40.0F) == 0.0F,
                "C12_REALM_STARTUP " + startupCost(power, 40.0F)));
    }

    private interface InRealm {
        void run(TwohMockPlayer caster, StandPower power);
    }

    private static void inRealm(GameTestHelper helper, InRealm body) throws IOException {
        var heaven = TwohRealmGameTests.heavenLevel(helper.getLevel());
        var caster = caster(helper);
        var power = twoh(helper, caster);
        helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(caster), 60) && caster.level() == heaven
                && TwohRealm.isInOwnRealm(caster), "HOME_FIELD_SEND");
        helper.runAfterDelay(2, () -> {
            helper.assertTrue(power.getSummonedStandEntity() != null && power.getSummonedStandEntity().level() == heaven,
                    "HOME_FIELD_STAND_NOT_IN_THE_REALM");
            try {
                body.run(caster, power);
            } finally {
                if (TwohRealm.isInOwnRealm(caster)) RealmService.back(caster);
            }
            helper.succeed();
        });
    }

    private static TwohMockPlayer caster(GameTestHelper helper) {
        var caster = new TwohMockPlayer(helper);
        caster.setPos(helper.absoluteVec(new Vec3(0.5, 2, 0.5)));
        caster.setNoGravity(true);
        helper.getLevel().addNewPlayer(caster);
        return caster;
    }

    private static StandPower twoh(GameTestHelper helper, TwohMockPlayer caster) {
        var type = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(caster);
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).applied()
                && type.summon(caster, power), "HOME_FIELD could not summon TWOH");
        power.setStamina(power.getMaxStamina());
        return power;
    }

    private static LivingIncomingDamageEvent reduce(LivingEntity target, DamageSource source, float amount) {
        var event = new LivingIncomingDamageEvent(target, new DamageContainer(source, amount));
        TwohAuraArmor.protect(event);
        return event;
    }

    /** What is left of a {@code total}-tick cooldown after {@code ticks} of the power's own ticks. */
    private static int cooldownAfter(StandPower power, int total, int ticks) {
        power.setAbilityCooldown(COOLDOWN, total);
        for (int i = 0; i < ticks; i++) power.tick();
        int left = power.getAbilityCooldown(COOLDOWN);
        power.setAbilityCooldown(COOLDOWN, 0);
        return left;
    }

    /** The core's resolution of a time stop's startup stamina (what TimeStopAbility pays). */
    private static float startupCost(StandPower power, float cost) {
        var timeStop = power.getMoveset().getAbility("time_stop");
        return TimeStopBehaviorPolicies.resolveStartupCost(power, timeStop.getAbilityId(), null, cost).resolve(cost);
    }
}
