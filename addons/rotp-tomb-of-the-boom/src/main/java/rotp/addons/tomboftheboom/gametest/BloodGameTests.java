package rotp.addons.tomboftheboom.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.tomboftheboom.Blood;
import rotp.addons.tomboftheboom.BloodClock;
import rotp.addons.tomboftheboom.Magnetism;
import rotp.addons.tomboftheboom.TombAbility;
import rotp.addons.tomboftheboom.TombOfTheBoomAddon;
import rotp.core.impl.powers.vampirism.VampirismState;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(TombOfTheBoomAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BloodGameTests {
    private static final String MOD = TombOfTheBoomAddon.MOD_ID;

    private BloodGameTests() {}

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40)
    public static void unsummonedWoundSplashesNearestFourInSight(GameTestHelper h) {
        Cow user = SandGameTests.user(h);
        StandPower power = StandPower.get(user);
        power.setStamina(power.getMaxStamina() / 2);
        float before = power.getStamina();
        Cow distant = SandGameTests.cow(h, 11, 6);
        Cow blocked = SandGameTests.cow(h, 14, 3);
        h.setBlock(new BlockPos(13, 3, 3), Blocks.STONE);
        Cow a = SandGameTests.cow(h, 12, 4);
        Cow b = SandGameTests.cow(h, 10, 3);
        Cow c = SandGameTests.cow(h, 12, 1);
        Cow d = SandGameTests.cow(h, 12, 6);
        h.assertTrue(user.hurt(user.damageSources().mobAttack(a), 1), "Physical wound failed");
        for (Cow target : new Cow[] {a, b, c, d}) {
            h.assertTrue(Blood.tier(user, target) == 1 && Magnetism.isMarked(user, target),
                    "A visible target did not immediately become a magnet");
        }
        h.assertTrue(Blood.tier(user, distant) == 0 && Blood.tier(user, blocked) == 0,
                "A fifth or occluded body caught blood");
        h.assertTrue(power.getSummonedStand() == null && power.getStamina() == before,
                "The passive splash summoned the Stand or charged stamina");
        h.succeed();
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40)
    public static void heavyWoundAndBleedingReachFarther(GameTestHelper h) {
        Cow user = SandGameTests.user(h);
        Cow near = SandGameTests.cow(h, 12, 5);
        Cow far = SandGameTests.cow(h, 12, 7);
        NeoForge.EVENT_BUS.post(new LivingDamageEvent.Post(user, new DamageContainer(user.damageSources().magic(), 6)));
        NeoForge.EVENT_BUS.post(new LivingDamageEvent.Post(user, new DamageContainer(user.damageSources().fall(), 0.5F)));
        h.assertTrue(Blood.tier(user, near) == 0, "Magic or a subthreshold hit shed blood");
        h.assertTrue(user.hurt(user.damageSources().fall(), 6), "Heavy fall fixture failed");
        h.assertTrue(Blood.tier(user, near) == 2 && Blood.tier(user, far) == 1,
                "Heavy injury lost its extra reach or close stack");
        NeoForge.EVENT_BUS.post(new LivingDamageEvent.Post(user, new DamageContainer(user.damageSources().fall(), 6)));
        h.assertTrue(Blood.tier(user, near) == 2, "The same wound splashed twice");
        h.runAfterDelay(12, () -> {
            near.setPos(user.position().add(0, 0, 2));
            far.setPos(user.position().add(0, 0, 4));
            h.assertTrue(user.addEffect(new MobEffectInstance(ModStatusEffects.BLEEDING, 80, 0)),
                    "Bleeding was not applied");
            h.assertTrue(Blood.tier(user, near) == 3 && Blood.tier(user, far) == 2,
                    "New bleeding did not splash or exceeded saturation");
            h.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40)
    public static void activeBleedUsesHealthAndNoStamina(GameTestHelper h) {
        Cow user = SandGameTests.user(h);
        user.setPos(user.position().add(0, 0, 6));
        Cow control = SandGameTests.user(h);
        Cow rear = SandGameTests.cow(h, 12, 7);
        Cow front = SandGameTests.cow(h, 12, 14);
        Cow side = SandGameTests.cow(h, 8, 9);
        StandPower power = StandPower.get(user);
        StandPower other = StandPower.get(control);
        power.setStamina(power.getMaxStamina() / 3);
        other.setStamina(power.getStamina());
        float before = user.getHealth();
        h.assertTrue(power.getAbility("blood_letting").getStaminaCost(power) == 0 && Blood.canPay(user, false)
                && Blood.active(user), "The active bleed did not start for free");
        h.assertTrue(user.getHealth() == before - 2 && power.getStamina() == other.getStamina(),
                "Active bleed payment was not exactly two health");
        control.setHealth(user.getHealth());
        h.assertTrue(Blood.tier(user, rear) == 2 && Blood.tier(user, front) == 1 && Blood.tier(user, side) == 0
                && Magnetism.isMarked(user, rear) && Magnetism.isMarked(user, front),
                "Wrong radial or forward coverage, concentration or magnetism");
        h.runAfterDelay(6, () -> {
            h.assertTrue(power.getStamina() == other.getStamina(), "Blood magnets charged upkeep");
            h.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40)
    public static void lowHealthPaymentsNeverKillOrPartiallySpend(GameTestHelper h) {
        Cow user = SandGameTests.user(h);
        Cow victim = SandGameTests.cow(h, 12, 5);
        user.setHealth(2.5F);
        h.assertTrue(!Blood.canPay(user, false) && !Blood.active(user) && user.getHealth() == 2.5F
                && Blood.tier(user, victim) == 0, "The active cut broke the health reserve");
        h.assertTrue(Blood.canPay(user, true) && Blood.payVolley(user) && user.getHealth() == 1.5F
                && Blood.tier(user, victim) == 0, "The volley did not take one HP or made a radial splash");
        h.assertTrue(!Blood.canPay(user, true) && !Blood.payVolley(user) && user.getHealth() == 1.5F,
                "A second volley took the reserved heart fraction");
        user.setHealth(3);
        h.assertTrue(Blood.active(user) && user.getHealth() == 1, "Exactly three HP should fund a cut");
        h.succeed();
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40)
    public static void vampirePaysGaugeFirstThenHealth(GameTestHelper h) {
        Cow user = SandGameTests.user(h);
        PowerClass.PLAYER_POWER.attachGet(user).setPowerType(ModPlayerPowers.VAMPIRISM.get());
        var blood = VampirismState.get(user).blood();
        blood.setCurrent(75);
        user.setHealth(1);
        h.assertTrue(Blood.canPay(user, false) && blood.current() == 75 && Blood.active(user)
                && blood.current() == 25 && user.getHealth() == 1, "Bleeding failed to take exactly 50 gauge first");
        h.assertTrue(Blood.canPay(user, true) && Blood.payVolley(user) && blood.current() == 0
                && user.getHealth() == 1, "A coated volley did not take exactly 25 gauge");
        user.setHealth(6);
        blood.setCurrent(24);
        h.assertTrue(Blood.active(user) && user.getHealth() == 4 && Blood.payVolley(user)
                && user.getHealth() == 3 && blood.current() == 24, "An insufficient gauge was partially consumed");
        h.succeed();
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40)
    public static void woundedClawCapsAtTwoAndVolleySaturates(GameTestHelper h) {
        Cow user = SandGameTests.user(h);
        Cow victim = SandGameTests.cow(h, 12, 5);
        user.setHealth(user.getMaxHealth() * 0.8F);
        Blood.smear(user, victim);
        h.assertTrue(Blood.tier(user, victim) == 0, "A healthy claw drew blood");
        user.setHealth(user.getMaxHealth() * 0.7F);
        Blood.smear(user, victim);
        h.assertTrue(Blood.tier(user, victim) == 1 && Magnetism.isMarked(user, victim), "Missing first smear");
        Blood.smear(user, victim);
        Blood.smear(user, victim);
        h.assertTrue(Blood.tier(user, victim) == 2, "Smears alone should cap at two stacks");
        Blood.volleyHit(user, victim);
        Blood.volleyHit(user, victim);
        h.assertTrue(Blood.tier(user, victim) == 3, "Two further volleys should saturate the stain");
        Blood.smear(user, victim);
        h.assertTrue(Blood.tier(user, victim) == 3, "A claw reduced a saturated stain");
        h.succeed();
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40)
    public static void bleedingClawSmearsAtFullHealth(GameTestHelper h) {
        Cow user = SandGameTests.user(h);
        var stand = TombGameTests.summon(h, user);
        h.assertTrue(user.addEffect(new MobEffectInstance(ModStatusEffects.BLEEDING, 80, 0)),
                "Could not apply Bleeding to the caster");
        user.setHealth(user.getMaxHealth());
        // Spawn after the passive splash so only the claw can transfer blood.
        Cow victim = SandGameTests.cow(h, 12, 6);
        h.assertTrue(user.hasEffect(ModStatusEffects.BLEEDING) && user.getHealth() == user.getMaxHealth()
                && Blood.tier(user, victim) == 0, "Expected a full-health bleeding caster and a clean target");
        h.assertTrue(TombAbility.slash(user, stand, victim) && Blood.tier(user, victim) == 1
                && Magnetism.isMarked(user, victim), "A bleeding caster's claw did not leave a blood stain");
        h.succeed();
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40)
    public static void bloodBelongsToEachCasterAndDoesNotRecast(GameTestHelper h) {
        Cow first = SandGameTests.user(h);
        Cow second = SandGameTests.user(h);
        second.setPos(first.position().add(4, 0, 0));
        Cow target = SandGameTests.cow(h, 12, 5);
        Blood.volleyHit(first, target);
        Blood.volleyHit(second, target);
        Blood.volleyHit(second, target);
        var type = ModStandAbilities.EFFECT_CD_BLOOD_DROPS.get();
        var own = StandPower.get(first).userStandEffects;
        var their = StandPower.get(second).userStandEffects;
        var drops = own.getEffectTargeting(type, target).orElseThrow();
        h.assertTrue(drops != their.getEffectTargeting(type, target).orElseThrow()
                && Blood.tier(first, target) == 1 && Blood.tier(second, target) == 2, "Mixed caster drops or tiers");
        own.removeEffect(drops);
        Magnetism.cancelMarks(second, target);
        h.runAfterDelay(3, () -> {
            h.assertTrue(Blood.tier(first, target) == 0 && !Magnetism.isMarked(first, target),
                    "External removal left the first caster's stain or magnet");
            h.assertTrue(Blood.tier(second, target) == 2 && !Magnetism.isMarked(second, target),
                    "Cancellation recast magnetism or destroyed the other caster's stain");
            Blood.volleyHit(second, target);
            h.assertTrue(Blood.tier(second, target) == 3 && Magnetism.isMarked(second, target),
                    "Fresh blood did not restore a cancelled magnet");
            h.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 40)
    public static void bloodLifetimeUsesExactWeatherFractions(GameTestHelper h) {
        assertExpiry(h, new BloodClock(), false, false, 6000);
        assertExpiry(h, new BloodClock(), false, true, 1800);
        assertExpiry(h, new BloodClock(), true, true, 40);
        BloodClock mixed = new BloodClock();
        for (int i = 0; i < 3000; i++) mixed.tick(false, false);
        for (int i = 0; i < 450; i++) mixed.tick(false, true);
        assertExpiry(h, mixed, true, false, 10);
        h.succeed();
    }

    private static void assertExpiry(GameTestHelper h, BloodClock clock, boolean water, boolean rain, int ticks) {
        for (int i = 1; i < ticks; i++) {
            if (clock.tick(water, rain)) h.fail("Blood washed off early at tick " + i + " of " + ticks);
        }
        h.assertTrue(clock.tick(water, rain), "Blood remained after the full exposure of " + ticks + " ticks");
    }

    @GameTest(template = "empty", templateNamespace = MOD, timeoutTicks = 95)
    public static void resplashAtCapRefreshesTheWaterClock(GameTestHelper h) {
        Cow user = SandGameTests.user(h);
        Cow target = SandGameTests.cow(h, 12, 6);
        BlockPos feet = new BlockPos(12, 3, 6);
        target.setPos(Vec3.atBottomCenterOf(h.absolutePos(feet)));
        for (BlockPos wall : new BlockPos[] {feet.below(), feet.north(), feet.south(), feet.east(), feet.west()}) {
            h.setBlock(wall, Blocks.STONE);
        }
        for (int i = 0; i < 3; i++) Blood.volleyHit(user, target);
        h.assertTrue(Blood.tier(user, target) == 3, "The initial volley hits did not saturate the mark");
        h.setBlock(feet, Blocks.WATER);
        h.runAfterDelay(23, () -> {
            h.assertTrue(target.isInWaterOrBubble() && Blood.tier(user, target) == 3, "The initial soak failed");
            h.setBlock(feet, Blocks.AIR);
        });
        h.runAfterDelay(27, () -> {
            h.assertTrue(!target.isInWaterOrBubble(), "The wash basin did not drain");
            Blood.volleyHit(user, target);
            h.setBlock(feet, Blocks.WATER);
        });
        h.runAfterDelay(55, () -> h.assertTrue(Blood.tier(user, target) == 3 && Magnetism.isMarked(user, target),
                "Reapplying at saturation failed to refresh the mark"));
        h.runAfterDelay(74, () -> {
            h.assertTrue(Blood.tier(user, target) == 0 && !Magnetism.isMarked(user, target)
                    && StandPower.get(user).userStandEffects.getEffectTargeting(
                            ModStandAbilities.EFFECT_CD_BLOOD_DROPS.get(), target).isEmpty(),
                    "Washing left blood, a native mark or magnetism");
            h.succeed();
        });
    }
}
