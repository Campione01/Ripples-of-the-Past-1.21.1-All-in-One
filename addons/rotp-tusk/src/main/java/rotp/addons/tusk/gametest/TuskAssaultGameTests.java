package rotp.addons.tusk.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.TuskConfig;
import rotp.addons.tusk.ability.TuskMountedBarrageAbility;
import rotp.addons.tusk.ability.TuskMountedHeavyAbility;
import rotp.addons.tusk.compat.TuskGoldenSpin;
import rotp.addons.tusk.compat.TuskSpinApi;
import rotp.addons.tusk.effect.InfiniteSpinEffect;
import rotp.addons.tusk.entity.NailEntity;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.core.JojoModConfig;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.impl.stands._entitybase.StandEntityHeavyPunchAbility;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.ModGamerules;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandStatFormulas;

@GameTestHolder(TuskAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TuskAssaultGameTests {
    private static final String ADVANCE = "tusk_advance";
    private static final String MOUNTED = "tusk_mounted_assault";
    private static final int IDLE = 0;
    private static final int NAIL_BARRAGE = 3;
    private static final int ADVANCING = 4;
    private static final int ADVANCE_GRAB = 5;
    private static final int MOUNTED_INTRO = 6;
    private static final int MOUNTED_SECTOR = 9;
    private static final int MOUNTED_FIRST_HEAVY = 10;
    private static final int MOUNTED_FINISH = 12;

    private TuskAssaultGameTests() {}

    @GameTest(template = "empty", batch = "tusk_b4_k1", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void advanceGrabsATargetAheadAndBarrages(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskAdvance");
            var stand = fixture.stand();
            var target = sturdyZombie(fixture, fixture.feet.add(0, 0, 2.5));
            var trace = new AssaultTrace(helper, stand, target);
            float health = target.getHealth();
            TuskSpinApi.reportGoldenSpin(fixture.owner, false, 0.75F);
            TuskNailGameTests.click(fixture, ADVANCE);
            helper.assertTrue(stand.isNailAssaultBusy() && !stand.isAdvanceGolden()
                            && TuskAddon.state(fixture.owner).getCavalrySpin() == 600,
                    "An ordinary Advance took partial Spin or started golden");
            long deadline = helper.getTick() + 15;
            helper.startSequence().thenWaitUntil(() -> {
                helper.assertTrue(helper.getTick() <= deadline, "Advance missed the 15-tick grab window");
                helper.assertTrue(stand.getNailPhase() == ADVANCE_GRAB, "Advance has not grabbed the target ahead");
                assertGrabSlow(helper, target);
            }).thenWaitUntil(() -> {
                helper.assertTrue(trace.hits.size() >= 2, "Waiting for two real Advance Barrage hits");
            }).thenExecute(() -> {
                helper.assertTrue(target.getHealth() < health && stand.getNailPhase() == ADVANCE_GRAB,
                        "Advance Barrage did not reduce the grabbed target's health");
                helper.assertTrue(!InfiniteSpinEffect.active(target), "Partial Spin gave Advance an infinite rotation");
                assertGrabSlow(helper, target);
                assertBarrage(helper, stand, trace.hits);
                assertNoStandHitInterval(helper, target, trace.hits);
                assertZeroKnockback(helper, trace, trace.hits);
            }).thenSucceed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_b4_k2", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void advanceEndsBeyondTheStandRange(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskAdvanceRange");
            var stand = fixture.stand();
            double[] lastActiveDistance = {0};
            fixture.click(ADVANCE);
            helper.startSequence().thenWaitUntil(() -> {
                helper.assertTrue(stand.getNailPhase() == ADVANCING, "Untargeted Advance did not start in phase 4");
            }).thenWaitUntil(() -> {
                double distance = stand.distanceTo(fixture.owner);
                if (stand.getNailPhase() == ADVANCING) {
                    lastActiveDistance[0] = distance;
                }
                helper.assertTrue(stand.getNailPhase() == IDLE, "Untargeted Advance has not ended at range");
            }).thenExecute(() -> {
                double last = lastActiveDistance[0];
                helper.assertTrue(near(stand.getMaxRange(), 11) && last >= 10.79 && last < 11,
                        "Phase 4 should end when its next 0.2-block step reaches range 11, last active distance " + last);
            }).thenSucceed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_b4_k3", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void goldenAdvanceAppliesInfiniteSpin(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskGoldAdvance");
            var stand = fixture.stand();
            var target = sturdyZombie(fixture, fixture.feet.add(0, 0, 2.5));
            var trace = new AssaultTrace(helper, stand, target);
            TuskAct4NailGameTests.onFinish(helper, () -> InfiniteSpinEffect.clear(target));
            TuskSpinApi.reportGoldenSpin(fixture.owner, true, 1.0F);
            helper.assertTrue(TuskGoldenSpin.active(fixture.owner), "Setup: the start of Advance was not golden");
            TuskNailGameTests.click(fixture, ADVANCE);
            helper.assertTrue(stand.isAdvanceGolden() && !TuskGoldenSpin.active(fixture.owner)
                            && TuskAddon.state(fixture.owner).getCavalrySpin() == 400,
                    "Golden Advance must spend exactly half the gauge as it starts");
            helper.startSequence().thenWaitUntil(() -> {
                helper.assertTrue(!trace.hits.isEmpty(), "Waiting for the first golden Advance Barrage hit");
            }).thenExecute(() -> {
                helper.assertTrue(trace.hits.size() == 1, "The first Advance Barrage hit was not observed alone");
                helper.assertTrue(!TuskGoldenSpin.active(fixture.owner) && InfiniteSpinEffect.active(target)
                                && InfiniteSpinEffect.isGolden(target)
                                && InfiniteSpinEffect.appliedBy(target, fixture.owner.getUUID())
                                && target.hasEffect(TuskAddon.INFINITE_SPIN),
                        "The first Advance hit did not apply Infinite Spin from the start-of-Advance snapshot");
                TuskSpinApi.reportGoldenSpin(fixture.owner, true, 1.0F);
                helper.assertTrue(!stand.beginAdvance() && TuskAddon.state(fixture.owner).getCavalrySpin() == 800,
                        "A rejected Advance during the barrage spent the new gauge");
            }).thenSucceed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_b4_k4", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void ridingNailImpactPunchesAndBlastsTheGround(GameTestHelper helper) {
        riddenNailCrater(helper, true);
    }

    @GameTest(template = "empty", batch = "tusk_b4_k5", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void noCraterWhenBlockBreakingIsOff(GameTestHelper helper) {
        riddenNailCrater(helper, false);
    }

    @GameTest(template = "empty", batch = "tusk_b5_dragon", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void riddenNailAssaultHitsDragonHead(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskDragon");
            var stand = fixture.stand();
            EnderDragon target = EntityType.ENDER_DRAGON.create(fixture.level);
            helper.assertTrue(target != null, "Could not create the test dragon");
            target.setNoAi(true);
            target.setNoGravity(true);
            target.setPos(fixture.feet.add(0, 0, 6));
            for (var part : target.getSubEntities()) {
                part.setPos(target.position());
            }
            target.head.setPos(fixture.feet.add(0, 1, 4));

            record Hit(int swings, float damage, boolean spinActive) {}
            var hits = new ArrayList<Hit>();
            Consumer<LivingDamageEvent.Post> damage = event -> {
                if (event.getEntity() == target && event.getSource().getDirectEntity() == stand
                        && event.getSource().is(ModDamageTypes.STAND_ATTACK)) {
                    var source = (DamageSourceModified) event.getSource();
                    hits.add(new Hit(source.jojo_ripples$barrageHitsCount(), event.getNewDamage(),
                            InfiniteSpinEffect.active(target)));
                }
            };
            TuskAct4NailGameTests.onFinish(helper, () -> {
                NeoForge.EVENT_BUS.unregister(damage);
                InfiniteSpinEffect.clear(target);
                target.discard();
            });
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, LivingDamageEvent.Post.class, damage);
            helper.assertTrue(fixture.level.addFreshEntity(target), "Could not add the test dragon");

            // Enter at the carrier handoff to exercise the finisher without the opening nail's spin.
            var nail = TuskAddon.NAIL_ENTITY.get().create(fixture.level);
            helper.assertTrue(nail != null, "Could not create the nail carrier");
            nail.setPos(fixture.feet.add(0, 1, 2));
            stand.attachNailCarrier(nail);
            boolean started = stand.beginNailImpact(nail, target.head, false);
            nail.discard();
            helper.assertTrue(started && stand.getNailPhase() == NAIL_BARRAGE, "Nail Barrage did not start");
            float multiplier = JojoModConfig.getCommonConfigInstance(false).standDamageMultiplier.get().floatValue();
            float damagePerSwing = StandStatFormulas.getBarrageHitDamage(stand.getAttackDamage(), stand.getPrecision())
                    * multiplier;

            helper.startSequence().thenWaitUntil(() -> {
                helper.assertTrue(stand.getNailPhase() == IDLE, "The dragon's nail assault has not finished");
            }).thenExecute(() -> {
                var barrage = hits.stream().filter(hit -> hit.swings() > 0).toList();
                var impact = hits.stream().filter(hit -> hit.swings() == 0).toList();
                var wrongBarrage = barrage.stream()
                        .filter(hit -> !near(hit.damage(), hit.swings() * damagePerSwing)).findFirst().orElse(null);
                boolean barrageHitHead = !barrage.isEmpty() && wrongBarrage == null;
                boolean impactHitHead = impact.size() == 1 && near(impact.getFirst().damage(), multiplier);
                helper.assertTrue(barrageHitHead && impactHitHead,
                        "Nail Barrage head damage matched " + barrageHitHead + " (expected " + damagePerSwing
                                + " per swing across " + barrage.size() + " hits, first mismatch " + wrongBarrage
                                + "). Nail Impact head damage matched " + impactHitHead + " (expected " + multiplier
                                + ", observed " + impact + ")");
                helper.assertTrue(!impact.getFirst().spinActive() && InfiniteSpinEffect.active(target)
                                && InfiniteSpinEffect.appliedBy(target, fixture.owner.getUUID())
                                && target.hasEffect(TuskAddon.INFINITE_SPIN),
                        "The impact punch did not start the dragon's Infinite Spin");
            }).thenSucceed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_b4_k6", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void mountedAssaultNeedsANail(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskNoMountNail");
            mount(helper, fixture);
            TuskSpinApi.reportGoldenSpin(fixture.owner, true, 1.0F);
            var state = TuskAddon.state(fixture.owner);
            var available = TuskNailGameTests.resolved(fixture, MOUNTED);
            helper.assertTrue(available != null && AbilityInput.withConditionCheck(available, fixture.owner, InputMethod.CLICK),
                    "Setup: Mounted Assault was unavailable before exhausting the nails");
            for (int slot = 0; slot < 10; slot++) {
                state.setNailCooldown(slot, 200);
            }
            var empty = TuskNailGameTests.resolved(fixture, MOUNTED);
            helper.assertTrue(state.getNailCount() == 0 && (empty == null
                            || !AbilityInput.withConditionCheck(empty, fixture.owner, InputMethod.CLICK)),
                    "Mounted Assault admitted a user with all ten slots recovering");
            var stand = fixture.stand();
            helper.assertTrue(!stand.beginMountedAssault() && stand.getNailPhase() == IDLE && state.getNailCount() == 0,
                    "The controller began Mounted Assault or changed nail availability with no nail ready");
            helper.assertTrue(state.getCavalrySpin() == 800 && state.isInfiniteSpinning(),
                    "Mounted Assault spent Spin without a nail");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_b4_k7", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void mountedAssaultHitsTheSectorAndFinishesWithTheGroundBlast(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskMounted");
            var stand = fixture.stand();
            setBlockBreaking(helper, fixture, true);
            mount(helper, fixture);
            var target = sturdyZombie(fixture, fixture.feet.add(0, 0, 4));
            var flank = sturdyZombie(fixture, fixture.feet.add(1.4, 0, 4.3));
            var floor = dirtFloor(helper, fixture, target.blockPosition().below());
            var trace = new AssaultTrace(helper, stand, target, flank);
            assertMountedPartsHaveNoKey(helper, fixture);
            boolean[] ran = new boolean[2];
            TuskSpinApi.reportGoldenSpin(fixture.owner, false, 0.75F);
            TuskNailGameTests.click(fixture, MOUNTED);
            helper.assertTrue(stand.getNailPhase() == MOUNTED_INTRO && !stand.isMountedGolden()
                            && TuskAddon.state(fixture.owner).getCavalrySpin() == 600,
                    "An ordinary Mounted Assault took partial Spin or started golden");
            helper.assertTrue(TuskAddon.state(fixture.owner).getNailCount() == 9,
                    "Starting Mounted Assault should spend one nail");
            helper.startSequence().thenWaitUntil(() -> {
                ran[0] |= stand.getCurStandAction() instanceof TuskMountedBarrageAbility.MountedBarrageAction;
                ran[1] |= stand.getCurStandAction() instanceof TuskMountedHeavyAbility.MountedHeavyAction;
                helper.assertTrue(stand.getNailPhase() == IDLE, "Mounted Assault has not finished");
            }).thenExecute(() -> {
                helper.assertTrue(ran[0] && ran[1], "The Mounted Assault controller no longer runs its parts: "
                        + TuskMountedBarrageAbility.NAME + " " + ran[0] + ", " + TuskMountedHeavyAbility.NAME + " " + ran[1]);
                var sector = trace.atPhase(MOUNTED_SECTOR);
                helper.assertTrue(sector.stream().anyMatch(hit -> hit.target() == target)
                                && sector.stream().anyMatch(hit -> hit.target() == flank),
                        "The phase-9 sector did not hurt both targets, observed " + sector.size() + " hits");
                assertBarrage(helper, stand, sector);
                var heavy = trace.atPhase(MOUNTED_FIRST_HEAVY);
                var finalHeavy = trace.atPhase(MOUNTED_FINISH);
                helper.assertTrue(heavy.size() == 1 && finalHeavy.size() == 1,
                        "Expected one mounted impact and one mounted finisher, observed " + heavy.size() + "/" + finalHeavy.size());
                for (var hit : List.of(heavy.getFirst(), finalHeavy.getFirst())) {
                    assertDamage(helper, hit, StandStatFormulas.getHeavyAttackDamage(stand.getAttackDamage()), false);
                    assertZeroKnockback(helper, trace, List.of(hit));
                    helper.assertTrue(!StandEntity.isStandAttackInvulnerable(hit.target()),
                            "Mounted Heavy left Stand attack immunity");
                }
                assertBlast(helper, stand, trace, finalHeavy.getFirst(), 3);
                helper.assertTrue(floor.stream().anyMatch(pos -> fixture.level.getBlockState(pos).isAir()),
                        "Mounted Heavy did not break the dirt under its target");
            }).thenSucceed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_b4_k8", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void assaultCooldownsFollowTheConfig(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskAssaultCd");
            var stand = fixture.stand();
            var power = fixture.power();
            ModConfigSpec.IntValue setting = TuskConfig.SPEC.getValues().get(List.of("act4", "advanceBarrageCooldownTicks"));
            int before = setting.get();
            TuskAct4NailGameTests.onFinish(helper, () -> setting.set(before));
            setting.set(40);
            helper.assertTrue(TuskConfig.assaultCooldownTicks(0) == 40, "Setup: the SERVER cooldown did not read 40");
            fixture.click(ADVANCE);
            helper.startSequence().thenWaitUntil(() -> {
                helper.assertTrue(stand.getNailPhase() == ADVANCING, "Advance did not start in Survival");
            }).thenExecute(() -> {
                helper.assertTrue(power.getAbilityCooldown(ADVANCE) == 0, "Advance starts its cooldown after it ends");
            }).thenWaitUntil(() -> {
                helper.assertTrue(stand.getNailPhase() == IDLE, "Waiting for the end of Survival Advance");
            }).thenExecute(() -> {
                int left = power.getAbilityCooldown(ADVANCE);
                var checked = TuskNailGameTests.resolved(fixture, ADVANCE);
                helper.assertTrue(power.getAbilityCooldownTotal(ADVANCE) == 40 && (left == 40 || left == 39)
                                && (checked == null || !AbilityInput.withConditionCheck(checked, fixture.owner, InputMethod.CLICK)),
                        "Survival Advance was not blocked by the configured 40-tick cooldown, remaining " + left);
            }).thenWaitUntil(() -> {
                helper.assertTrue(power.getAbilityCooldown(ADVANCE) == 0, "Waiting for the live cooldown clock to expire");
            }).thenExecute(() -> {
                var checked = TuskNailGameTests.resolved(fixture, ADVANCE);
                helper.assertTrue(checked != null && AbilityInput.withConditionCheck(checked, fixture.owner, InputMethod.CLICK),
                        "Advance stayed unavailable after the cooldown finished");
                fixture.owner.setGameMode(GameType.CREATIVE);
                fixture.click(ADVANCE);
            }).thenWaitUntil(() -> {
                helper.assertTrue(stand.getNailPhase() == ADVANCING, "Advance did not start in Creative");
            }).thenWaitUntil(() -> {
                helper.assertTrue(stand.getNailPhase() == IDLE, "Waiting for the end of Creative Advance");
            }).thenExecute(() -> {
                try {
                    helper.assertTrue(power.getAbilityCooldown(ADVANCE) == 0 && power.isUserCreative(),
                            "Creative Advance should finish with zero cooldown");
                } finally {
                    setting.set(before);
                }
            }).thenSucceed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_b4_k9", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void disablerCancelsAnAssault(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskOtherAssault");
            var caster = new TuskFixture(helper, "TuskDisabler");
            caster.owner.setPos(fixture.feet.add(-4, 0, 0));
            var stand = fixture.stand();
            var target = sturdyZombie(fixture, fixture.feet.add(0, 0, 2.5));
            target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 400, 2, true, false, false));
            fixture.click(ADVANCE);
            helper.startSequence().thenWaitUntil(() -> {
                helper.assertTrue(stand.getNailPhase() == ADVANCE_GRAB, "Setup: Advance did not grab the target");
                assertGrabSlow(helper, target);
            }).thenExecute(() -> {
                NeoForge.EVENT_BUS.post(new StandNullificationEvent.Others(caster.owner, fixture.level,
                        caster.owner.position(), 8, TuskAddon.id("gametest_disabler")));
                var restored = target.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
                helper.assertTrue(stand.getNailPhase() == IDLE && !stand.isNailAssaultBusy(),
                        "Another player's Disabler did not cancel the grab");
                helper.assertTrue(restored != null && restored.getAmplifier() == 2 && restored.getDuration() > 380
                                && restored.isAmbient() && !restored.isVisible() && !restored.showIcon(),
                        "The victim did not recover its original Slowness after cancellation");
            }).thenSucceed();
        });
    }

    private static void riddenNailCrater(GameTestHelper helper, boolean breakBlocks) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, breakBlocks ? "TuskNailCrater" : "TuskNailNoCrater");
            var stand = fixture.stand();
            var target = sturdyZombie(fixture, fixture.feet.add(0, 0, 6));
            target.getAttribute(Attributes.ARMOR).setBaseValue(18);
            target.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0);
            var floor = dirtFloor(helper, fixture, target.blockPosition().below());
            var trace = new AssaultTrace(helper, stand, target);
            float health = target.getHealth();
            long[] openingSpinStartedAt = {-1};
            setBlockBreaking(helper, fixture, breakBlocks);
            TuskAct4NailGameTests.onFinish(helper, () -> InfiniteSpinEffect.clear(target));
            TuskAct4NailGameTests.fire(helper, fixture, 35, true, nail -> {
                helper.assertTrue(nail.isInfiniteNail() && stand.getNailPhase() == 2 && stand.carriesNail(nail),
                        "Setup: the charged nail did not carry ACT4");
                helper.startSequence().thenWaitUntil(() -> {
                    helper.assertTrue(stand.getNailPhase() == NAIL_BARRAGE, "The ridden nail has not started Nail Barrage");
                }).thenExecute(() -> {
                    helper.assertTrue(stand.nailSpinAppliedEarly(target) && InfiniteSpinEffect.active(target),
                            "The hurting nail did not apply Infinite Spin before the impact punch");
                    openingSpinStartedAt[0] = InfiniteSpinEffect.startedAt(target);
                }).thenWaitUntil(() -> {
                    helper.assertTrue(stand.getNailPhase() == IDLE, "The ridden nail assault has not finished");
                }).thenExecute(() -> {
                    helper.assertTrue(trace.hits.size() >= 3 && target.getHealth() < health,
                            "Expected multiple Nail Barrage hits and an impact punch, observed " + trace.hits.size());
                    var barrage = trace.hits.subList(0, trace.hits.size() - 1);
                    var impact = trace.hits.getLast();
                    assertBarrage(helper, stand, barrage);
                    assertNoStandHitInterval(helper, target, barrage);
                    assertZeroKnockback(helper, trace, barrage);
                    assertDamage(helper, impact, 1, true);
                    helper.assertTrue(modified(helper, impact).jojo_ripples$barrageHitsCount() == 0,
                            "The impact punch incorrectly reported barrage hits");
                    assertImpactKnockback(helper, trace, impact);
                    assertBlast(helper, stand, trace, impact, 1);
                    helper.assertTrue(InfiniteSpinEffect.active(target) && InfiniteSpinEffect.appliedBy(target, fixture.owner.getUUID())
                                    && target.hasEffect(TuskAddon.INFINITE_SPIN)
                                    && InfiniteSpinEffect.startedAt(target) == openingSpinStartedAt[0],
                            "The impact punch did not preserve the opening nail's Infinite Spin");
                    if (breakBlocks) {
                        helper.assertTrue(floor.stream().anyMatch(pos -> fixture.level.getBlockState(pos).isAir()),
                                "The impact punch did not break the dirt floor");
                    } else {
                        helper.assertTrue(floor.stream().allMatch(pos -> fixture.level.getBlockState(pos).is(Blocks.DIRT)),
                                "The impact punch changed the floor while block breaking was off");
                    }
                }).thenSucceed();
            });
        });
    }

    // Pass 4g try 2: on foot the Guided Assault only grabs with Slowness X; once the user is out of reach it ends and
    // leaves the target no rotation and no slowness.
    @GameTest(template = "empty", batch = "tusk_b4_k10", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void advanceOnFootLeavesNoInfiniteSpin(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskFootAdvance");
            var stand = fixture.stand();
            var target = sturdyZombie(fixture, fixture.feet.add(0, 0, 2.5));
            var trace = new AssaultTrace(helper, stand, target);
            TuskAct4NailGameTests.onFinish(helper, () -> InfiniteSpinEffect.clear(target));
            helper.assertTrue(!TuskGoldenSpin.active(fixture.owner), "Setup: the user on foot holds a Golden Spin");
            fixture.click(ADVANCE);
            helper.startSequence().thenWaitUntil(() -> {
                helper.assertTrue(trace.hits.size() >= 2, "Waiting for two Advance Barrage hits");
            }).thenExecute(() -> {
                assertGrabSlow(helper, target);
                helper.assertTrue(!InfiniteSpinEffect.active(target) && !target.hasEffect(TuskAddon.INFINITE_SPIN),
                        "An Advance on foot applied Infinite Spin");
                fixture.owner.teleportTo(fixture.feet.x + 12, fixture.feet.y, fixture.feet.z - 6);
            }).thenWaitUntil(() -> {
                helper.assertTrue(stand.getNailPhase() == IDLE, "The Advance did not end with the user out of reach");
            }).thenIdle(25).thenExecute(() -> {
                helper.assertTrue(!InfiniteSpinEffect.active(target) && !target.hasEffect(TuskAddon.INFINITE_SPIN)
                                && !target.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),
                        "The ended Advance on foot left a rotation or its slowness on the target");
            }).thenSucceed();
        });
    }

    // A golden Guided Assault's rotation is the target's own: it keeps pulsing after the assault has ended.
    @GameTest(template = "empty", batch = "tusk_b4_k11", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void goldenAdvanceSpinOutlastsTheAssault(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskGoldAdvanceLasts");
            var stand = fixture.stand();
            var target = sturdyZombie(fixture, fixture.feet.add(0, 0, 2.5));
            var trace = new AssaultTrace(helper, stand, target);
            TuskAct4NailGameTests.onFinish(helper, () -> InfiniteSpinEffect.clear(target));
            TuskSpinApi.reportGoldenSpin(fixture.owner, true, 1.0F);
            // With Spin loaded its own end-of-tick report (an empty gauge here) replaces this one, so the Advance must
            // start in this tick.
            TuskNailGameTests.click(fixture, ADVANCE);
            helper.assertTrue(stand.isAdvanceGolden(), "Setup: the Advance did not start golden");
            int[] step = new int[1];
            float[] health = new float[1];
            helper.startSequence().thenWaitUntil(() -> {
                helper.assertTrue(!trace.hits.isEmpty() && InfiniteSpinEffect.active(target),
                        "Waiting for the golden Advance to put the rotation on");
            }).thenExecute(() -> {
                fixture.owner.teleportTo(fixture.feet.x + 12, fixture.feet.y, fixture.feet.z - 6);
            }).thenWaitUntil(() -> {
                helper.assertTrue(stand.getNailPhase() == IDLE, "The Advance did not end with the user out of reach");
            }).thenExecute(() -> {
                step[0] = InfiniteSpinEffect.step(target);
                health[0] = target.getHealth();
            }).thenWaitUntil(() -> {
                helper.assertTrue(InfiniteSpinEffect.active(target) && target.hasEffect(TuskAddon.INFINITE_SPIN)
                                && InfiniteSpinEffect.step(target) >= step[0] + 2 && target.getHealth() < health[0],
                        "The golden Advance's rotation has not kept pulsing after the assault: step "
                                + InfiniteSpinEffect.step(target) + " from " + step[0]);
            }).thenSucceed();
        });
    }

    // 0.8.2fix toggles the rotation: a second golden assault that hits a spinning target ends it.
    @GameTest(template = "empty", batch = "tusk_b4_k12", timeoutTicks = TuskFixture.TIMEOUT_TICKS + 300)
    public static void secondGoldenMountedAssaultEndsTheSpin(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskMountedTwice");
            var stand = fixture.stand();
            fixture.owner.setGameMode(GameType.CREATIVE);
            mount(helper, fixture);
            Vec3 spot = fixture.feet.add(0, 0, 4);
            var target = sturdyZombie(fixture, spot);
            var trace = new AssaultTrace(helper, stand, target);
            TuskAct4NailGameTests.onFinish(helper, () -> InfiniteSpinEffect.clear(target));
            int[] firstHits = new int[1];
            Runnable heal = () -> target.setHealth(target.getMaxHealth());
            Runnable goldenAssault = () -> {
                target.moveTo(spot.x, spot.y, spot.z, 0.0F, 0.0F);
                target.setDeltaMovement(Vec3.ZERO);
                heal.run();
                TuskSpinApi.reportGoldenSpin(fixture.owner, true, 1.0F);
                TuskNailGameTests.click(fixture, MOUNTED);
                helper.assertTrue(stand.getNailPhase() == MOUNTED_INTRO && stand.isMountedGolden()
                                && !TuskGoldenSpin.active(fixture.owner)
                                && TuskAddon.state(fixture.owner).getCavalrySpin() == 400,
                        "Golden Mounted Assault must spend half at the start, even in Creative");
            };
            Runnable goldenConduit = () -> {
                heal.run();
                helper.assertTrue(fixture.level.getEntity(stand.getNailEntityId()) instanceof NailEntity nail
                                && nail.isMountedConduit() && nail.isInfiniteNail() && nail.carrierGolden(),
                        "Waiting for the mounted nail to carry the golden snapshot after payment");
            };
            goldenAssault.run();
            helper.startSequence().thenWaitUntil(goldenConduit).thenWaitUntil(() -> {
                heal.run();
                helper.assertTrue(stand.getNailPhase() == IDLE, "The first golden Mounted Assault has not finished");
            }).thenExecute(() -> {
                firstHits[0] = trace.atPhase(MOUNTED_SECTOR).size();
                helper.assertTrue(firstHits[0] > 0 && InfiniteSpinEffect.active(target)
                                && InfiniteSpinEffect.isGolden(target) && target.hasEffect(TuskAddon.INFINITE_SPIN),
                        "Setup: the first golden Mounted Assault left no golden Infinite Spin, sector hits "
                                + firstHits[0]);
            }).thenWaitUntil(() -> {
                heal.run();
                var checked = TuskNailGameTests.resolved(fixture, MOUNTED);
                helper.assertTrue(!stand.isNailAssaultBusy() && checked != null
                                && AbilityInput.withConditionCheck(checked, fixture.owner, InputMethod.CLICK),
                        "Waiting for Mounted Assault to be available again");
            }).thenExecute(goldenAssault).thenWaitUntil(goldenConduit).thenWaitUntil(() -> {
                heal.run();
                helper.assertTrue(stand.getNailPhase() == IDLE, "The second golden Mounted Assault has not finished");
            }).thenExecute(() -> {
                int secondHits = trace.atPhase(MOUNTED_SECTOR).size() - firstHits[0];
                helper.assertTrue(secondHits > 0, "Setup: the second golden Mounted Assault did not hit the target");
                helper.assertTrue(!InfiniteSpinEffect.active(target) && !target.hasEffect(TuskAddon.INFINITE_SPIN),
                        "The second golden hit did not end the Infinite Spin: " + (InfiniteSpinEffect.active(target)
                                ? "golden " + InfiniteSpinEffect.isGolden(target) + ", step " + InfiniteSpinEffect.step(target)
                                : "no state") + ", effect " + target.hasEffect(TuskAddon.INFINITE_SPIN));
            }).thenSucceed();
        });
    }

    private static Zombie sturdyZombie(TuskFixture fixture, Vec3 position) {
        var target = fixture.spawnStillZombie(position);
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(500);
        target.setHealth(target.getMaxHealth());
        return target;
    }

    @GameTest(template = "empty", batch = "tusk_mounted_dragon", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void mountedSectorHitsOnlyTheExposedDragonTail(GameTestHelper helper) {
        BlockPos origin = helper.absolutePos(new BlockPos(1, 12, 1));
        rotp.addons.tusk.GameTestChunkTickets.aroundOrigin(helper)
                .coverBox(origin.getX(), origin.getZ(), origin.getX() + 16, origin.getZ() + 8)
                .whenTicking(() -> {}, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskSector");
            mount(helper, fixture);
            var dragon = EntityType.ENDER_DRAGON.create(fixture.level);
            dragon.setNoAi(true);
            dragon.setNoGravity(true);
            dragon.setPos(fixture.feet.add(16, 0, 4));
            helper.assertTrue(fixture.level.addFreshEntity(dragon), "Could not add the dragon");
            TuskAct4NailGameTests.onFinish(helper, dragon::discard);
            for (var part : dragon.getSubEntities()) part.setPos(dragon.position());
            dragon.getSubEntities()[3].setPos(fixture.feet.add(0, 1, 4));
            float before = dragon.getHealth();
            fixture.click(MOUNTED);
            helper.startSequence().thenWaitUntil(() -> {
                helper.assertTrue(fixture.stand().getNailPhase() == MOUNTED_SECTOR && dragon.getHealth() < before,
                        "The mounted sector missed the exposed tail while the body was outside");
            }).thenSucceed();
        });
    }

    private static void mount(GameTestHelper helper, TuskFixture fixture) {
        var horse = EntityType.HORSE.create(fixture.level);
        helper.assertTrue(horse != null, "Could not create the test horse");
        horse.setNoAi(true);
        horse.setNoGravity(true);
        horse.setTamed(true);
        horse.moveTo(fixture.feet.x, fixture.feet.y, fixture.feet.z, 0, 0);
        TuskAct4NailGameTests.onFinish(helper, horse::discard);
        helper.assertTrue(fixture.level.addFreshEntity(horse) && fixture.owner.startRiding(horse, true),
                "Could not mount the mock player on the test horse");
    }

    // The controls screen and the skills overview list only what addToControlSchemeEditing admits.
    private static void assertMountedPartsHaveNoKey(GameTestHelper helper, TuskFixture fixture) {
        var moveset = fixture.power().getMoveset();
        for (String name : List.of(TuskMountedBarrageAbility.NAME, TuskMountedHeavyAbility.NAME)) {
            var ability = moveset.getAbility(name);
            helper.assertTrue(ability != null, "Tusk's moveset lost " + name + ", which Mounted Assault starts by name");
            helper.assertTrue(!ability.addToControlSchemeEditing(),
                    name + " is offered as a key of its own on the controls screen");
        }
    }

    private static void setBlockBreaking(GameTestHelper helper, TuskFixture fixture, boolean enabled) {
        var rule = fixture.level.getGameRules().getRule(ModGamerules.BREAK_BLOCKS);
        boolean before = rule.get();
        TuskAct4NailGameTests.onFinish(helper, () -> rule.set(before, fixture.level.getServer()));
        rule.set(enabled, fixture.level.getServer());
    }

    private static List<BlockPos> dirtFloor(GameTestHelper helper, TuskFixture fixture, BlockPos center) {
        var floor = new ArrayList<BlockPos>();
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-2, 0, -2), center.offset(2, 0, 2))) {
            BlockPos block = pos.immutable();
            var before = fixture.level.getBlockState(block);
            TuskAct4NailGameTests.onFinish(helper, () -> fixture.level.setBlockAndUpdate(block, before));
            fixture.level.setBlockAndUpdate(block, Blocks.DIRT.defaultBlockState());
            floor.add(block);
        }
        return floor;
    }

    private static void assertGrabSlow(GameTestHelper helper, Zombie target) {
        var slow = target.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
        helper.assertTrue(slow != null && slow.getAmplifier() == 9, "The grab did not apply Slowness X");
    }

    private static DamageSourceModified modified(GameTestHelper helper, StandHit hit) {
        helper.assertTrue(hit.source() instanceof DamageSourceModified, "The outgoing hit lacks the core damage source fields");
        return (DamageSourceModified) hit.source();
    }

    private static void assertBarrage(GameTestHelper helper, TuskEntity stand, List<StandHit> hits) {
        for (var hit : hits) {
            int count = modified(helper, hit).jojo_ripples$barrageHitsCount();
            helper.assertTrue(count > 0, "The barrage damage source does not identify its swing count");
            assertDamage(helper, hit, count * StandStatFormulas.getBarrageHitDamage(stand.getAttackDamage(), stand.getPrecision()),
                    false);
        }
    }

    private static void assertDamage(GameTestHelper helper, StandHit hit, float raw, boolean piercesArmor) {
        float multiplier = JojoModConfig.getCommonConfigInstance(false).standDamageMultiplier.get().floatValue();
        float expected = raw * multiplier;
        float armored = CombatRules.getDamageAfterAbsorb(hit.target(), expected, hit.source(), hit.armor(), hit.toughness());
        helper.assertTrue(!piercesArmor || armored < expected - 0.1F, "Setup: armor would not measurably reduce the impact");
        if (!piercesArmor) {
            expected = armored;
        }
        helper.assertTrue(near(hit.damage(), expected),
                "Expected " + expected + " damage after armor, observed " + hit.damage() + " in phase " + hit.phase());
        helper.assertTrue(modified(helper, hit).jojo_ripples$standInvulTicks() == 0,
                "An assault hit in phase " + hit.phase() + " set a Stand invulnerability interval");
    }

    private static void assertNoStandHitInterval(GameTestHelper helper, Zombie target, List<StandHit> hits) {
        long interval = hits.get(1).tick() - hits.getFirst().tick();
        helper.assertTrue(interval > 0 && interval < 10 && !StandEntity.isStandAttackInvulnerable(target),
                "Two successive assault hits should land without Stand immunity, interval " + interval);
    }

    private static void assertZeroKnockback(GameTestHelper helper, AssaultTrace trace, List<StandHit> hits) {
        for (var hit : hits) {
            var pushes = trace.pushes.stream().filter(push -> push.target() == hit.target() && push.source() == hit.source()).toList();
            helper.assertTrue(near(modified(helper, hit).jojo_ripples$knockbackMultiplier(), 0)
                            && !pushes.isEmpty() && pushes.stream().allMatch(push -> near(push.strength(), 0)),
                    "The hit in phase " + hit.phase() + " did not suppress real knockback: " + pushes);
        }
    }

    private static void assertImpactKnockback(GameTestHelper helper, AssaultTrace trace, StandHit impact) {
        var source = modified(helper, impact);
        helper.assertTrue(near(source.jojo_ripples$addKnockback(), 0.2) && near(source.jojo_ripples$knockbackMultiplier(), 1),
                "Nail Impact should add 0.2 to normal knockback");
        helper.assertTrue(trace.pushes.stream().anyMatch(push -> push.target() == impact.target() && push.source() == impact.source()
                        && near(push.requested(), 0.4) && near(push.strength(), 0.6) && push.direction().dot(push.away()) > 0.99),
                "The real Nail Impact knockback did not increase by 0.2 away from Tusk");
    }

    private static void assertBlast(GameTestHelper helper, TuskEntity stand, AssaultTrace trace, StandHit hit, int damageFactor) {
        helper.assertTrue(trace.blasts.size() == 1, "Expected exactly one heavy punch blast, observed " + trace.blasts.size());
        var blast = trace.blasts.getFirst();
        var explosion = blast.explosion();
        helper.assertTrue(blast.phase() == hit.phase() && blast.tick() == hit.tick() && !blast.affected().contains(hit.target())
                        && explosion.center().distanceToSqr(hit.targetPosition()) < 0.01
                        && near(explosion.radius(), StandEntityHeavyPunchAbility.calcExplosionRadius(stand))
                        && near(explosion.getEntityDamageAmount(hit.target(), 1),
                                StandEntityHeavyPunchAbility.calcExplosionDamage(stand) * damageFactor),
                "The finishing hit did not produce its own centered ground blast with the direct victim excluded");
    }

    private static boolean near(double actual, double expected) {
        return Math.abs(actual - expected) <= 0.01;
    }

    private record StandHit(Zombie target, DamageSource source, long tick, int phase, float damage, int armor,
                            float toughness, Vec3 targetPosition) {}

    private record Push(Zombie target, DamageSource source, float requested, float strength, Vec3 direction, Vec3 away) {}

    private record Blast(StandEntityHeavyPunchAbility.HeavyPunchExplosion explosion, long tick, int phase,
                         List<Entity> affected) {}

    private static final class AssaultTrace {
        private final List<StandHit> hits = new ArrayList<>();
        private final List<Push> pushes = new ArrayList<>();
        private final List<Blast> blasts = new ArrayList<>();

        AssaultTrace(GameTestHelper helper, TuskEntity stand, Zombie... targets) {
            var observed = Set.of(targets);
            Consumer<LivingDamageEvent.Post> damage = event -> {
                if (event.getEntity() instanceof Zombie target && observed.contains(target)
                        && event.getSource().getDirectEntity() == stand && !event.getSource().is(DamageTypeTags.IS_EXPLOSION)
                        && event.getNewDamage() > 0) {
                    hits.add(new StandHit(target, event.getSource(), helper.getLevel().getGameTime(), stand.getNailPhase(),
                            event.getNewDamage(), target.getArmorValue(), (float) target.getAttributeValue(Attributes.ARMOR_TOUGHNESS),
                            target.position()));
                }
            };
            Consumer<LivingKnockBackEvent> knockback = event -> {
                if (event.getEntity() instanceof Zombie target && observed.contains(target)) {
                    var source = DamageSourceModified.currentKnockbackSource(target);
                    if (source != null && source.getDirectEntity() == stand && !source.is(DamageTypeTags.IS_EXPLOSION)) {
                        Vec3 direction = new Vec3(-event.getRatioX(), 0, -event.getRatioZ()).normalize();
                        Vec3 away = target.position().subtract(stand.position()).multiply(1, 0, 1).normalize();
                        pushes.add(new Push(target, source, event.getOriginalStrength(), event.getStrength(), direction, away));
                    }
                }
            };
            Consumer<ExplosionEvent.Detonate> explosion = event -> {
                if (event.getLevel() == helper.getLevel()
                        && event.getExplosion() instanceof StandEntityHeavyPunchAbility.HeavyPunchExplosion blast
                        && blast.getDirectSourceEntity() == stand) {
                    blasts.add(new Blast(blast, helper.getLevel().getGameTime(), stand.getNailPhase(),
                            List.copyOf(event.getAffectedEntities())));
                }
            };
            TuskAct4NailGameTests.onFinish(helper, () -> {
                NeoForge.EVENT_BUS.unregister(damage);
                NeoForge.EVENT_BUS.unregister(knockback);
                NeoForge.EVENT_BUS.unregister(explosion);
            });
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, LivingDamageEvent.Post.class, damage);
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, LivingKnockBackEvent.class, knockback);
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ExplosionEvent.Detonate.class, explosion);
        }

        List<StandHit> atPhase(int phase) {
            return hits.stream().filter(hit -> hit.phase() == phase).toList();
        }
    }
}
