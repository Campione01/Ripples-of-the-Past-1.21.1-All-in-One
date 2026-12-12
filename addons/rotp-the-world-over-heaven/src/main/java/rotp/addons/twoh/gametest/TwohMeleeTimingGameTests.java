package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.commands.arguments.EntityAnchorArgument.Anchor;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.impl.stands._entitybase.StandEntityBarrageAbility;
import rotp.core.impl.stands._entitybase.StandEntityHeavyPunchAbility.StandEntityHeavyPunch;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.target.ActionTarget;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohMeleeTimingGameTests {
    private static final short ATTACK = 91;
    private static final int BARRAGE_HOLD_TICKS = 20;

    private TwohMeleeTimingGameTests() {}

    @GameTest(template = "empty")
    public static void twohLightChainMatchesStarPlatinum(GameTestHelper helper) {
        var platinum = coreStand("star_platinum");
        var twoh = TheWorldOverHeavenAddon.TWOH.get();
        for (int speed : new int[] {18, 23}) {
            List<List<AttackTick>> reference = lightChain(helper, platinum, speed, false);
            helper.assertValueEqual(lightChain(helper, twoh, speed, false), reference, "Light combo at speed " + speed);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void twohBarrageMatchesStarPlatinumCadence(GameTestHelper helper) {
        var platinum = coreStand("star_platinum");
        var twoh = TheWorldOverHeavenAddon.TWOH.get();
        for (int speed : new int[] {18, 23}) {
            var reference = barrage(helper, platinum, speed, false);
            var actual = barrage(helper, twoh, speed, false);
            helper.assertValueEqual(actual.ticks(), reference.ticks(), "Barrage at speed " + speed);
            helper.assertValueEqual(actual.maxHoldTicks(), reference.maxHoldTicks() + 5,
                    "TWOH's extra durability adds five ticks to the natural hold limit");
        }
        helper.assertValueEqual(barrage(helper, twoh, 18, true).ticks(), barrage(helper, platinum, 18, true).ticks(),
                "Barrage with a live speed change");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void twohOrdinaryHeavyMatchesStarPlatinum(GameTestHelper helper) {
        var platinum = coreStand("star_platinum");
        var twoh = TheWorldOverHeavenAddon.TWOH.get();
        for (int speed : new int[] {18, 23}) {
            List<AttackTick> reference = heavy(helper, platinum, speed, false);
            helper.assertValueEqual(heavy(helper, twoh, speed, false), reference, "Ordinary heavy at speed " + speed);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void twohLightSamplesSpeedOnPhaseEntry(GameTestHelper helper) {
        var twoh = TheWorldOverHeavenAddon.TWOH.get();
        var platinum = coreStand("star_platinum");
        helper.assertValueEqual(lightChain(helper, twoh, 18, true), lightChain(helper, platinum, 18, true),
                "Light combo with a live speed change");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void twohHeavySamplesSpeedOnRecoveryEntry(GameTestHelper helper) {
        var twoh = TheWorldOverHeavenAddon.TWOH.get();
        var platinum = coreStand("star_platinum");
        helper.assertValueEqual(heavy(helper, twoh, 18, true), heavy(helper, platinum, 18, true),
                "Ordinary heavy with a live speed change");
        helper.succeed();
    }

    private static StandType coreStand(String name) {
        return JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc(name));
    }

    private static List<List<AttackTick>> lightChain(GameTestHelper helper, StandType type, int speed, boolean changeSpeed) {
        List<List<AttackTick>> chain = new ArrayList<>();
        try (var scene = new Scene(helper, type, speed)) {
            for (int member = 1; member <= 4; member++) {
                if (changeSpeed) {
                    scene.setSpeed(18);
                }
                String name = member == 1 ? "punch" : "punch" + member;
                var action = scene.press("punch", name, InputMethod.CLICK);
                if (type == TheWorldOverHeavenAddon.TWOH.get()) {
                    helper.assertValueEqual(scene.power.getAbility(name).getTranslationKey(),
                            scene.power.getAbility("punch").getTranslationKey(), name + " shares the combo root");
                }
                if (changeSpeed) {
                    scene.setSpeed(23);
                }
                List<AttackTick> windup = scene.advanceTo(action, ActionPhase.PERFORM);
                // The formula rolls fractional continuation windups independently for each Stand. Compare the
                // remaining ticks at each sampled PERFORM entry, and check the legal windup and hit offset separately.
                int windupTicks = windup.size();
                int minWindup = member == 1 || speed == 18 ? 1 : 0;
                int maxWindup = member == 1 || speed == 23 ? 1 : 2;
                helper.assertTrue(windupTicks >= minWindup && windupTicks <= maxWindup,
                        name + " windup at speed " + speed + ": " + windupTicks);
                helper.assertValueEqual((float) windupTicks, action.phasesLength.getFloat(ActionPhase.WINDUP), name + " windup length");
                helper.assertValueEqual(totalHits(windup), 0, name + " cannot hit during windup");

                int perform = changeSpeed || speed == 23 ? 1 : 3;
                int recovery = changeSpeed ? 8 : perform * 4;
                helper.assertValueEqual(action.getCurPhaseLength(), (float) perform, name + " perform length");
                if (changeSpeed) {
                    // PERFORM keeps its entry length. RECOVERY uses the next speed, distinct from the one at press.
                    scene.setSpeed(20);
                }
                List<AttackTick> ticks = scene.advanceTo(action, ActionPhase.RECOVERY);
                assertSingleStrike(helper, name, ticks, perform);
                helper.assertValueEqual(action.getCurPhaseLength(), (float) recovery, name + " recovery length");
                if (member == 4) {
                    ticks.addAll(scene.advanceTo(action, null));
                } else {
                    ticks.add(scene.tick(action));
                }
                helper.assertValueEqual(totalHits(ticks), 1, name + " total hits through recovery");
                chain.add(ticks);
            }
        }
        return chain;
    }

    private static BarrageTrace barrage(GameTestHelper helper, StandType type, int speed, boolean changeSpeed) {
        try (var scene = new Scene(helper, type, speed)) {
            int maxHoldTicks = StandEntityBarrageAbility.getBarrageHoldDurationMax(scene.stand);
            int durability = (int) type.getStandStats().durability(speed == 23 ? 1 : 0);
            helper.assertValueEqual(maxHoldTicks, 20 + durability * 5, "Barrage's native hold limit");
            var action = scene.press("barrage", "barrage", InputMethod.HOLD);
            List<AttackTick> ticks = new ArrayList<>();
            for (int tick = 0; tick < BARRAGE_HOLD_TICKS; tick++) {
                if (changeSpeed && tick == BARRAGE_HOLD_TICKS / 2) {
                    scene.setSpeed(23);
                }
                helper.assertValueEqual(action.getPhase(), ActionPhase.PERFORM, "Barrage hold tick " + tick);
                AttackTick sample = scene.tick(action);
                helper.assertTrue(sample.hits() > 0, "Barrage did not hit the stationary target at tick " + tick);
                ticks.add(sample);
            }
            int expectedHits = changeSpeed ? 144 : speed == 18 ? 124 : 164;
            helper.assertValueEqual(totalHits(ticks), expectedHits, "Barrage hits in twenty held ticks");
            AbilityInput.keyRelease(ATTACK, scene.user);
            int recovery = changeSpeed || speed == 23 ? 2 : 4;
            helper.assertValueEqual(action.getPhase(), ActionPhase.RECOVERY, "Barrage release starts recovery");
            helper.assertValueEqual(action.getCurPhaseLength(), (float) recovery, "Barrage recovery length");
            var tail = scene.advanceTo(action, null);
            helper.assertValueEqual(tail.size(), recovery, "Barrage recovery ticks");
            helper.assertValueEqual(totalHits(tail), 0, "Barrage recovery cannot hit");
            ticks.addAll(tail);
            return new BarrageTrace(ticks, maxHoldTicks);
        }
    }

    private static List<AttackTick> heavy(GameTestHelper helper, StandType type, int speed, boolean changeSpeed) {
        try (var scene = new Scene(helper, type, speed)) {
            // Resolve 1 exposes Star Platinum's finisher meter even at the fixture's lower speed.
            if (scene.power.getResolveLevel() == 0) {
                scene.power.setResolveLevel(1);
            }
            scene.stand.setFinisherMeter(0.4F);
            var action = scene.press("heavy_punch", "heavy_punch", InputMethod.CLICK);
            helper.assertTrue(action instanceof StandEntityHeavyPunch heavy && heavy.finisherValue == 0.4F
                    && scene.stand.getFinisherMeter() == 0, "Ordinary heavy saved its finisher before spending the meter");
            if (changeSpeed) {
                scene.setSpeed(23);
            }
            List<AttackTick> ticks = scene.advanceTo(action, ActionPhase.PERFORM);
            helper.assertValueEqual(ticks.size(), speed == 18 ? 10 : 6, "Heavy keeps its admission windup");
            helper.assertValueEqual(totalHits(ticks), 0, "Heavy cannot hit during windup");
            var strike = scene.advanceTo(action, ActionPhase.RECOVERY);
            assertSingleStrike(helper, "Ordinary heavy", strike, 1);
            int recovery = changeSpeed || speed == 23 ? 6 : 10;
            helper.assertValueEqual(action.getCurPhaseLength(), (float) recovery, "Heavy recovery uses its saved finisher");
            var tail = scene.advanceTo(action, null);
            helper.assertValueEqual(tail.size(), recovery, "Heavy recovery ticks");
            helper.assertValueEqual(totalHits(tail), 0, "Heavy recovery cannot hit");
            ticks.addAll(strike);
            ticks.addAll(tail);
            return ticks;
        }
    }

    private static int totalHits(List<AttackTick> ticks) {
        return ticks.stream().mapToInt(AttackTick::hits).sum();
    }

    private static void assertSingleStrike(GameTestHelper helper, String name, List<AttackTick> ticks, int perform) {
        helper.assertValueEqual(ticks.size(), perform, name + " perform ticks");
        helper.assertTrue(ticks.getFirst().phase() == ActionPhase.PERFORM && ticks.getFirst().hits() == 1
                && totalHits(ticks) == 1, name + " hits exactly on the first perform tick");
    }

    private record AttackTick(ActionPhase phase, float elapsed, float length, int hits) {}
    private record BarrageTrace(List<AttackTick> ticks, int maxHoldTicks) {}

    // Step the real action component without stepping AI or physics, so each attack meets the same stationary target.
    private static final class Scene implements AutoCloseable {
        final GameTestHelper helper;
        final TwohMockPlayer user;
        final StandPower power;
        final StandEntity stand;
        final HitCow target;

        Scene(GameTestHelper helper, StandType type, int speed) {
            this.helper = helper;
            user = new TwohMockPlayer(helper);
            power = PowerClass.STAND.attachGet(user);
            target = new HitCow(helper);
            try {
                Vec3 origin = helper.absoluteVec(new Vec3(2.5, 12, 2.5));
                user.moveTo(origin.x, origin.y, origin.z, 0, 0);
                user.getData(ModDataAttachmentTypes.PLAYER_BROADCASTED_SETTINGS.get()).standAttackTargetLock = false;
                helper.assertTrue(helper.getLevel().addFreshEntity(user), "Could not add the Stand user");
                helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).applied(),
                        "Could not grant " + type.getId());
                power.setResolveLevel(speed == 23 ? power.getMaxResolveLevel() : 0);
                power.setStamina(power.getMaxStamina());
                helper.assertTrue(type.summon(user, power), "Could not summon " + type.getId());
                stand = power.getSummonedStandEntity();
                helper.assertTrue(stand != null && !stand.isArmsOnlyMode(), "Expected a fully summoned Stand");
                stand.summonLockTicks = 0;
                stand.gradualSummonWeaknessTicks = 0;
                stand.moveTo(origin.x, origin.y, origin.z, 0, 0);
                StandEntity.updateStandStatAttributes(stand, user);
                stand.updateStrengthMultipliers();
                // The registration test owns the base and developed stats. Here both actions see the same effective speed.
                setSpeed(speed);
                target.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.0);
                target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
                target.setHealth(1000);
                target.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
                target.moveTo(origin.x, origin.y, origin.z + 1.5);
                helper.assertTrue(helper.getLevel().addFreshEntity(target), "Could not add the stationary target");
                target.removeFreeWill();
            } catch (RuntimeException | Error error) {
                close();
                throw error;
            }
        }

        void setSpeed(int speed) {
            stand.getAttribute(Attributes.ATTACK_SPEED).setBaseValue(speed);
            helper.assertValueEqual(stand.getAttackSpeed(), (double) speed, "Changed effective attack speed");
        }

        EntityActionInstance press(String baseName, String expectedName, InputMethod method) {
            ActionTarget aim = new ActionTarget(target);
            LivingComponentAction.getComponent(user).entityAim.setTarget(aim);
            LivingComponentAction.getComponent(stand).entityAim.setTarget(aim);
            user.lookAt(Anchor.EYES, target.getBoundingBox().getCenter());
            stand.lookAt(Anchor.EYES, target.getBoundingBox().getCenter());
            var base = power.getAbility(baseName);
            // The fixture steps several action ticks inside one server tick. Resolve the current move on each press.
            var selected = power.recomputeAvailableMoves().getContextVariationContainer(base);
            helper.assertTrue(selected != null, "No registered input for " + baseName);
            helper.assertValueEqual(selected.ability.name(), expectedName, "Selected input for " + baseName);
            helper.assertTrue(AbilityInput.withConditionCheck(selected, user, method), "Condition check refused " + expectedName);
            BufferingState state = BufferingState.clickOnly();
            var held = AbilityInput.keyPress(ATTACK, selected.ability, user, null, method, 0, state, base.getAbilityId());
            EntityActionInstance action = stand.getCurStandAction();
            helper.assertTrue(state.isActionSuccess && action != null && action.ability == selected.ability,
                    "Real input did not install " + expectedName);
            if (method == InputMethod.CLICK) {
                AbilityInput.keyRelease(ATTACK, user);
            } else {
                helper.assertTrue(held != null, "Barrage was not held");
            }
            return action;
        }

        List<AttackTick> advanceTo(EntityActionInstance action, ActionPhase next) {
            List<AttackTick> ticks = new ArrayList<>();
            for (int i = 0; action.getPhase() != next && !action.isOver() && i < 40; i++) {
                ticks.add(tick(action));
            }
            helper.assertTrue(action.getPhase() == next, "Expected phase " + next + ", got " + action.getPhase());
            return ticks;
        }

        AttackTick tick(EntityActionInstance action) {
            ActionPhase phase = action.getPhase();
            float elapsed = action.getPhaseTick();
            float length = action.getCurPhaseLength();
            int before = target.hits;
            LivingComponentAction.getComponent(stand).tick();
            return new AttackTick(phase, elapsed, length, target.hits - before);
        }

        @Override
        public void close() {
            AbilityInput.keyRelease(ATTACK, user);
            if (power.isSummoned()) {
                power.getPowerType().forceUnsummon(user, power);
            }
            target.discard();
            user.discard();
        }
    }

    private static final class HitCow extends Cow {
        int hits;

        HitCow(GameTestHelper helper) {
            super(EntityType.COW, helper.getLevel());
        }

        @Override
        public boolean hurt(DamageSource source, float amount) {
            boolean hurt = super.hurt(source, amount);
            if (hurt && source.getDirectEntity() instanceof StandEntity && source.is(ModDamageTypes.STAND_ATTACK)
                    && source instanceof DamageSourceModified modified) {
                hits += Math.max(1, modified.jojo_ripples$barrageHitsCount());
            }
            return hurt;
        }
    }
}
