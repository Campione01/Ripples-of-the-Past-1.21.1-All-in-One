package rotp.addons.stand_bearing_creatures.entity.tactic;

import java.util.function.Consumer;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.stand_bearing_creatures.MobsWithPowersAddon;
import rotp.addons.stand_bearing_creatures.entity.goal.StandPowerMobGoal;
import rotp.addons.stand_bearing_creatures.entity.tactic.FriendlyStandSupport.Kind;
import rotp.addons.stand_bearing_creatures.gametest.TemplateChunkLayout;
import rotp.addons.stand_bearing_creatures.gametest.MobStandPoolGameTests;
import rotp.addons.stand_bearing_creatures.util.MobPowerUtil;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandSlots;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModSpecialActions;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

@GameTestHolder(MobsWithPowersAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FriendlySupportHandoffGameTests {
    private static final String BATCH = "mwp_friendly_support_handoff";
    private static final ResourceLocation POLICY = ResourceLocation.fromNamespaceAndPath(MobsWithPowersAddon.MOD_ID, BATCH);
    private static final ResourceLocation STAR = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "star_platinum");
    private static final Kind CREAM = Kind.CREAM_STARTER;
    private static final Kind DIAMOND = Kind.CRAZY_DIAMOND;
    private static final Kind GOLD = Kind.GOLD_EXPERIENCE;

    private FriendlySupportHandoffGameTests() {}

    @GameTest(template = "empty", batch = BATCH + "_calm_gone", timeoutTicks = 335)
    public static void fullyRetractedCalmCreamDoesNotLockTheFirstBattleRescue(GameTestHelper helper) {
        rescueAfterCalmCream(helper, false);
    }

    @GameTest(template = "empty", batch = BATCH + "_denied", timeoutTicks = 335)
    public static void deniedCalmCreamDoesNotLockTheFirstBattleRescue(GameTestHelper helper) {
        rescueAfterCalmCream(helper, true);
    }

    private static void rescueAfterCalmCream(GameTestHelper helper, boolean deny) {
        Scene scene = new Scene(helper, STAR, CREAM.id, 320);
        scene.owner.setHealth(12);
        StandEntity[] calm = { null };
        long[] calmReadyAt = { -1 };
        long[] battleAt = { -1 };
        long[] nativeAt = { -1 };
        scene.observe(tick -> {
            if (calm[0] == null) {
                scene.check(tick.time() < scene.started + 45, "The goal missed the initial calm treatment");
                if (tick.creamReadyAt() == 0) {
                    return;
                }
                scene.check(tick.second() != null && tick.first() == null && tick.health() == 18
                                && tick.creamReadyAt() == tick.time() + 240,
                        "The fixture did not start with a calm Cream Starter treatment");
                calm[0] = tick.second();
                calmReadyAt[0] = tick.creamReadyAt();
                if (deny) {
                    MobStandAI.setUse(scene.wolf, POLICY, MobStandAI.Use.DENY);
                }
                return;
            }

            if (deny && tick.time() == calmReadyAt[0] - 240 + 3) {
                scene.check(MobStandAI.use(scene.wolf) == MobStandAI.Use.DENY && gone(scene.second, calm[0]),
                        "DENIED did not remove the calm Stand during its display");
            }
            if (battleAt[0] < 0) {
                if (tick.time() >= calmReadyAt[0]) {
                    scene.check(gone(scene.second, calm[0]) && !scene.first.isSummoned()
                                    && TacticCooldowns.ready(scene.wolf, CREAM.casterKey)
                                    && TacticCooldowns.ready(scene.owner, CREAM.recipientKey),
                            "The new fight must start with both Stands gone and both Cream Starter cooldowns expired");
                    MobStandAI.setUse(scene.wolf, POLICY, MobStandAI.Use.PASS);
                    scene.startBattle();
                    battleAt[0] = tick.time();
                }
                return;
            }

            if (nativeAt[0] < 0) {
                scene.check(tick.time() < battleAt[0] + 6, "The first native Star Platinum failed to manifest");
                if (tick.first() != null) {
                    scene.check(tick.second() == null, "Cream Starter came out before the opening wound");
                    nativeAt[0] = tick.time();
                    scene.wound(5);
                }
                return;
            }

            scene.check(tick.time() <= nativeAt[0] + 20,
                    "The opening rescue missed its first combat poll after the previous Cream Starter was fully gone");
            if (tick.creamReadyAt() > calmReadyAt[0]) {
                scene.check(tick.second() != null && tick.first() == null && tick.health() == 9
                                && tick.creamReadyAt() == tick.time() + 200 && scene.owner.hasEffect(MobEffects.ABSORPTION),
                        "Cream Starter did not take over and rescue the owner in the opening combat window");
                scene.finish();
            }
        });
    }

    @GameTest(template = "empty", batch = BATCH + "_two_hybrids", timeoutTicks = 160)
    public static void bothHybridsFightAgainAfterCrazyDiamondTreats(GameTestHelper helper) {
        Scene scene = new Scene(helper, DIAMOND.id, GOLD.id, 145);
        scene.startBattle();
        long[] castAt = { -1 };
        boolean[] wounded = { false };
        scene.observe(tick -> {
            if (!wounded[0] && tick.first() != null && tick.second() != null) {
                scene.wound(5);
                wounded[0] = true;
                return;
            }
            if (castAt[0] < 0) {
                scene.check(tick.time() < scene.started + 45, "The installed goal missed Crazy Diamond's combat barrage");
                if (tick.diamondReadyAt() == 0) {
                    return;
                }
                scene.check(wounded[0] && tick.diamondBarrage() && tick.diamondReadyAt() == tick.time() + 280,
                        "The fixture did not start a combat healing barrage after both hybrids had manifested");
                castAt[0] = tick.time();
            }
            if (tick.time() == castAt[0] + 80) {
                scene.check(!tick.diamondBarrage() && tick.health() >= 17 && tick.goldReadyAt() == 0,
                        "Crazy Diamond's barrage did not finish healing the combat wound before handback");
                scene.check(tick.first() != null && tick.second() != null && scene.enemy.getTarget() == scene.owner,
                        "Gold Experience could not rejoin Crazy Diamond after the completed barrage and switch window");
                scene.finish();
            }
        });
    }

    @GameTest(template = "empty", batch = BATCH + "_gold_in_place", timeoutTicks = 100)
    public static void manifestedGoldTreatsWithoutFlickeringItsCombatPartner(GameTestHelper helper) {
        Scene scene = new Scene(helper, GOLD.id, STAR, 85);
        scene.startBattle();
        StandEntity[] gold = { null };
        StandEntity[] star = { null };
        long[] castAt = { -1 };
        scene.observe(tick -> {
            if (gold[0] == null) {
                scene.check(tick.time() < scene.started + 10, "The goal failed to summon both native fighters");
                if (tick.first() != null && tick.second() != null) {
                    gold[0] = tick.first();
                    star[0] = tick.second();
                    scene.wound(5);
                }
                return;
            }

            scene.check(tick.first() == gold[0] && tick.second() == star[0],
                    "Gold Experience's instant support interrupted either of the original fighting manifestations");
            if (castAt[0] < 0) {
                scene.check(tick.time() < scene.started + 45, "Gold Experience did not treat the combat wound");
                if (tick.goldReadyAt() == 0) {
                    return;
                }
                scene.check(tick.goldReadyAt() == tick.time() + 320 && tick.health() >= 8
                                && scene.owner.hasEffect(MobEffects.REGENERATION),
                        "Gold Experience did not instantly heal the wound while remaining on the field");
                castAt[0] = tick.time();
            }
            if (tick.time() == castAt[0] + 25) {
                scene.finish();
            }
        });
    }

    @GameTest(template = "empty", batch = BATCH + "_ordinary_display", timeoutTicks = 125)
    public static void calmCreamKeepsItsDisplayAgainstAnotherOrdinaryTreatment(GameTestHelper helper) {
        Scene scene = new Scene(helper, CREAM.id, GOLD.id, 110);
        scene.owner.setHealth(5);
        StandEntity[] cream = { null };
        long[] castAt = { -1 };
        scene.observe(tick -> {
            if (cream[0] == null) {
                scene.check(tick.time() < scene.started + 45, "The installed goal missed the first calm treatment");
                if (tick.creamReadyAt() == 0) {
                    return;
                }
                scene.check(tick.first() != null && tick.second() == null && tick.health() == 11
                                && tick.creamReadyAt() == tick.time() + 240,
                        "Cream Starter did not leave the owner with an ordinary wound for Gold Experience");
                cream[0] = tick.first();
                castAt[0] = tick.time();
            }
            long age = tick.time() - castAt[0];
            if (age < 50) {
                scene.check(tick.first() == cream[0] && tick.goldReadyAt() == 0 && tick.health() == 11,
                        "The ordinary Gold Experience treatment cut off the 50-tick calm display at age " + age);
                return;
            }

            scene.check(age <= 70, "Gold Experience still ignored the ordinary wound after the display expired");
            if (tick.goldReadyAt() > 0) {
                scene.check(tick.second() != null && tick.goldReadyAt() == tick.time() + 400
                                && tick.health() >= 13 && scene.owner.hasEffect(MobEffects.REGENERATION),
                        "Gold Experience did not treat the same wound after the calm display");
                scene.finish();
            }
        });
    }

    @GameTest(template = "empty", batch = BATCH + "_combat_display", timeoutTicks = 125)
    public static void calmCreamKeepsItsDisplayWhenCombatBegins(GameTestHelper helper) {
        Scene scene = new Scene(helper, CREAM.id, STAR, 110);
        scene.owner.setHealth(12);
        StandEntity[] cream = { null };
        long[] castAt = { -1 };
        scene.observe(tick -> {
            if (cream[0] == null) {
                scene.check(tick.time() < scene.started + 45, "The installed goal missed the calm treatment");
                if (tick.creamReadyAt() == 0) {
                    return;
                }
                scene.check(tick.first() != null && tick.second() == null && tick.health() == 18
                                && tick.creamReadyAt() == tick.time() + 240,
                        "The fixture did not complete a calm Cream Starter treatment before combat");
                cream[0] = tick.first();
                castAt[0] = tick.time();
                scene.startBattle();
            }
            long age = tick.time() - castAt[0];
            if (age < 50) {
                scene.check(tick.first() == cream[0], "Combat handback cut off the 50-tick calm display at age " + age);
                return;
            }

            scene.check(age <= 70, "Star Platinum could not take back combat duty after the calm display");
            if (tick.first() == null && tick.second() != null) {
                scene.finish();
            }
        });
    }

    @GameTest(template = "empty", batch = BATCH + "_native_retracting", timeoutTicks = 150)
    public static void supportTakingOverFromFirstNativeRetractionLocksTheHandback(GameTestHelper helper) {
        supportAfterFirstNativeRetraction(helper, true);
    }

    @GameTest(template = "empty", batch = BATCH + "_native_gone", timeoutTicks = 150)
    public static void fullyRetractedFirstNativeStandDoesNotLockSupportHandback(GameTestHelper helper) {
        supportAfterFirstNativeRetraction(helper, false);
    }

    private static void supportAfterFirstNativeRetraction(GameTestHelper helper, boolean duringRetraction) {
        Scene scene = new Scene(helper, STAR, CREAM.id, 135);
        StandEntity[] firstNative = { null };
        long[] castAt = { -1 };
        boolean[] sawRetraction = { false };
        boolean[] wounded = { false };
        scene.observe(tick -> {
            if (scene.enemy == null) {
                // The 19th idle goal tick starts recall. Poll support on the next one, while the wolf's
                // shorter Stand reach still leaves it outside the arrival radius. Movement caps the parked distance.
                if (tick.wolfTick() >= 18) {
                    scene.startBattle();
                }
                return;
            }
            if (firstNative[0] == null) {
                scene.check(tick.first() != null && tick.second() == null && tick.creamReadyAt() == 0,
                        "The first threat failed to produce a native Star Platinum manifestation");
                firstNative[0] = tick.first();
                // Park the Stand outside the two-block arrival radius, then let target loss recall it.
                firstNative[0].setCanFollowUser(false);
                firstNative[0].setPos(scene.center.add(8, 0, 0));
                scene.setBattleTarget(false);
                return;
            }
            if (castAt[0] < 0) {
                sawRetraction[0] |= tick.retracting() == firstNative[0];
                boolean gone = gone(scene.first, firstNative[0]);
                if (!wounded[0] && sawRetraction[0] && (duringRetraction ? tick.retracting() == firstNative[0] : gone)) {
                    scene.wound(5);
                    wounded[0] = true;
                }
                if (tick.creamReadyAt() == 0) {
                    return;
                }
                scene.check(wounded[0] && tick.second() != null && tick.first() == null && tick.health() == 9
                                && tick.creamReadyAt() == tick.time() + 200,
                        "The goal did not take over with a combat rescue");
                scene.check(duringRetraction ? tick.retractingBeforeGoal() == firstNative[0]
                                : tick.retractingBeforeGoal() == null && gone,
                        "The rescue did not occur in the intended first-native retraction state");
                castAt[0] = tick.time();
                scene.setBattleTarget(true);
                return;
            }

            long age = tick.time() - castAt[0];
            if (duringRetraction && age < 60) {
                scene.check(tick.first() == null && tick.second() != null,
                        "A rescue that interrupted a native retraction lost its 60-tick handback lock at age " + age);
                return;
            }
            scene.check(age <= (duringRetraction ? 80 : 20),
                    "Star Platinum missed its first eligible handback after the rescue");
            if (tick.first() != null) {
                scene.check(tick.first() != firstNative[0] && tick.second() == null,
                        "The combat handback did not manifest a fresh Star Platinum and free the support slot");
                scene.finish();
            }
        });
    }

    private record Tick(long time, int wolfTick, StandEntity first, StandEntity second,
            StandEntity retracting, StandEntity retractingBeforeGoal, float health,
            long creamReadyAt, long diamondReadyAt, long goldReadyAt, boolean diamondBarrage) {}

    private static final class Scene {
        final GameTestHelper helper;
        final ServerLevel level;
        final long started;
        final Vec3 center;
        final Cow owner;
        final ObservedWolf wolf;
        final StandPower first;
        final StandPower second;
        final Vec3 ownerPosition;
        final Vec3 enemyPosition;
        Husk enemy;
        private Tick sampled;
        private StandEntity retractingBeforeGoal;
        private boolean finished;

        Scene(GameTestHelper helper, ResourceLocation firstId, ResourceLocation secondId, int watchdogTicks) {
            this.helper = helper;
            level = helper.getLevel();
            started = level.getGameTime();
            center = TemplateChunkLayout.absolute(helper, new Vec3(2.5, 4, 2.5), 0.5, 12, 0.5, 5);
            ownerPosition = center.add(2, 0, 0.5);
            enemyPosition = center.add(2.5, 0, -0.5);

            owner = new Cow(EntityType.COW, level);
            owner.getAttribute(Attributes.MAX_HEALTH).setBaseValue(20);
            owner.setHealth(20);
            owner.setInvulnerable(true);
            add(owner, ownerPosition);

            wolf = new ObservedWolf(level);
            wolf.setOwnerUUID(owner.getUUID());
            wolf.setTame(true, false);
            wolf.setHealth(wolf.getMaxHealth());
            wolf.setInvulnerable(true);
            add(wolf, center);
            helper.assertTrue(CreatureBonds.isBondedTo(wolf, owner.getUUID()) && !wolf.isNoAi()
                            && wolf.goalSelector.getAvailableGoals().stream().anyMatch(goal -> goal.getGoal() instanceof StandPowerMobGoal),
                    "Fixture requires a bonded wolf ticking its installed Stand goal and native AI");
            helper.assertTrue(MobStandPoolGameTests.grantForTest(wolf, JojoRegistries.DEFAULT_STANDS_REG.get(firstId)),
                    "Fixture could not grant its primary Stand " + firstId);
            first = StandPower.get(wolf);
            first.setStamina(first.getMaxStamina());
            helper.assertTrue(StandSlots.enable(wolf, POLICY, 1), "Fixture could not enable the extra Stand slot");
            second = StandSlots.power(wolf, 1);
            helper.assertTrue(StandPowerTransitions.insert(second,
                            new StandInstance(JojoRegistries.DEFAULT_STANDS_REG.get(secondId))).applied(),
                    "Fixture could not grant its secondary Stand " + secondId);
            second.setStamina(second.getMaxStamina());

            setBattleTarget(false);
            wolf.beforeTick = () -> {
                pin(wolf, center);
                pin(owner, ownerPosition);
                if (enemy != null) {
                    pin(enemy, enemyPosition);
                    if (enemy.getTarget() != owner) {
                        enemy.setTarget(owner);
                    }
                }
                retractingBeforeGoal = retracting(first);
            };
            wolf.afterTick = () -> sampled = new Tick(level.getGameTime(), wolf.tickCount, manifested(first), manifested(second),
                    retracting(first), retractingBeforeGoal, owner.getHealth(), readyAt(CREAM), readyAt(DIAMOND), readyAt(GOLD),
                    CrazyDiamondSupportBarrage.isActive(first.getSummonedStandEntity()));
            helper.runAfterDelay(watchdogTicks, () -> check(finished, "The scenario stalled"));
        }

        void startBattle() {
            enemy = new Husk(EntityType.HUSK, level);
            enemy.setInvulnerable(true);
            add(enemy, enemyPosition);
            enemy.setTarget(owner);
            setBattleTarget(true);
        }

        void setBattleTarget(boolean fighting) {
            MobStandAI.setTargetOverride(wolf, POLICY, ignored -> fighting ? enemy : null);
        }

        void wound(float remaining) {
            owner.setHealth(remaining + 1);
            owner.setInvulnerable(false);
            boolean hit = owner.hurt(owner.damageSources().mobAttack(enemy), 1);
            owner.setInvulnerable(true);
            pin(owner, ownerPosition);
            check(hit && owner.getHealth() == remaining, "The enemy's hit did not leave the intended wound");
        }

        private long readyAt(Kind kind) {
            return wolf.getPersistentData().getLong(kind.casterKey);
        }

        private void add(Mob mob, Vec3 at) {
            mob.setNoGravity(true);
            mob.setPersistenceRequired();
            mob.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
            mob.getPersistentData().putBoolean(MobPowerUtil.PROCESSED_TAG, true);
            mob.setPos(at);
            helper.assertTrue(level.addFreshEntity(mob) && level.isPositionEntityTicking(mob.blockPosition()),
                    "The fixture actor is outside the ticking template chunk");
        }

        void observe(Consumer<Tick> observation) {
            long[] last = { Long.MIN_VALUE };
            helper.onEachTick(() -> {
                if (finished || sampled == null || sampled.time() == last[0]) {
                    return;
                }
                check(last[0] == Long.MIN_VALUE || sampled.time() == last[0] + 1, "The fixture skipped an entity tick");
                last[0] = sampled.time();
                observation.accept(sampled);
            });
        }

        void check(boolean condition, String message) {
            if (!condition) {
                close();
                helper.fail(message + " [last wolf tick " + sampled + "]");
            }
        }

        void finish() {
            close();
            helper.succeed();
        }

        private void close() {
            finished = true;
            MobStandAI.clear(wolf, POLICY);
            StandSlots.unsummonAll(wolf);
            wolf.discard();
            owner.discard();
            if (enemy != null) {
                enemy.discard();
            }
        }
    }

    private static void pin(Mob mob, Vec3 position) {
        mob.setDeltaMovement(Vec3.ZERO);
        mob.setPos(position);
    }

    private static boolean gone(StandPower power, StandEntity oldStand) {
        return !power.isSummoned() && power.getSummonedStandEntity() == null && oldStand.isRemoved();
    }

    private static StandEntity manifested(StandPower power) {
        StandEntity stand = power.getSummonedStandEntity();
        return power.isSummoned() && stand != null && stand.isAlive() && stand.isAddedToLevel()
                && !stand.isBeingRetracted() && !playingUnsummon(stand) ? stand : null;
    }

    private static StandEntity retracting(StandPower power) {
        StandEntity stand = power.getSummonedStandEntity();
        return power.isSummoned() && stand != null && stand.isAlive() && stand.isAddedToLevel()
                && stand.isBeingRetracted() && playingUnsummon(stand) ? stand : null;
    }

    private static boolean playingUnsummon(StandEntity stand) {
        var action = stand.getCurStandAction();
        return action != null && !action.isOver() && action.ability == ModSpecialActions.STAND_UNSUMMON.get();
    }

    private static final class ObservedWolf extends Wolf {
        Runnable beforeTick = () -> {};
        Runnable afterTick = () -> {};

        ObservedWolf(ServerLevel level) {
            super(EntityType.WOLF, level);
        }

        @Override
        public void tick() {
            beforeTick.run();
            super.tick();
            afterTick.run();
        }
    }
}
