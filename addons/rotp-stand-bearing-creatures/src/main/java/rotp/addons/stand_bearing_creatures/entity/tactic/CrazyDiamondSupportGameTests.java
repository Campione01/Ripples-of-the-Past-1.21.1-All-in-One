package rotp.addons.stand_bearing_creatures.entity.tactic;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;

import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.stand_bearing_creatures.MobsWithPowersAddon;
import rotp.addons.stand_bearing_creatures.entity.goal.MobCreatureAIGameTests;
import rotp.addons.stand_bearing_creatures.entity.goal.StandPowerMobGoal;
import rotp.addons.stand_bearing_creatures.gametest.TemplateChunkLayout;
import rotp.addons.stand_bearing_creatures.util.MobPowerUtil;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.stand.StandSlots;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModSpecialActions;
import rotp.core.init.ModSoundEvents;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandStatFormulas;

@GameTestHolder(MobsWithPowersAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CrazyDiamondSupportGameTests {
    private static final String BATCH = "mwp_crazy_diamond_support";
    private static final ResourceLocation DIAMOND = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "crazy_diamond");
    private static final ResourceLocation POLICY = MobsWithPowersAddon.id(BATCH);
    private static final Predicate<LivingEntity> ELIGIBLE = target -> true;

    private CrazyDiamondSupportGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void combatBarrageHealsSixTimesWithoutAttackSideEffects(GameTestHelper helper) {
        try (Scene scene = new Scene(helper, 20)) {
            MobStandAI.setTargetSupplier(scene.healer, POLICY, mob -> scene.hostile);
            scene.begin(true, false);
            float finisher = scene.stand.getFinisherMeter();
            for (int tick = 1; tick <= 24; tick++) {
                scene.tick(1);
                int punches = tick / 4;
                helper.assertTrue(scene.target.getHealth() == 20 + punches * 1.5F,
                        "Combat support missed its 1.5 HP punch cadence at tick " + tick);
                scene.assertPaid(punches * 30);
            }
            helper.assertTrue(scene.stand.getCurStandAction() == null, "Combat barrage survived its 24th tick");
            helper.assertTrue(scene.target.hurtCalls == 0 && scene.target.knockbackCalls == 0
                            && scene.target.hurtTime == 0 && scene.target.getDeltaMovement().equals(Vec3.ZERO),
                    "Combat support attempted a hit reaction, damage or knockback on its ally");
            helper.assertTrue(scene.hostile.hurtCalls == 0 && scene.hostile.getHealth() == 60
                            && scene.stand.getFinisherMeter() == finisher,
                    "Combat support attacked the mob's hostile target or filled its finisher meter");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void emergencyAddsThreeHealthOnTheSixthPunch(GameTestHelper helper) {
        try (Scene scene = new Scene(helper, 10)) {
            scene.begin(true, true);
            scene.tick(23);
            helper.assertTrue(scene.target.getHealth() == 17.5F, "Emergency bonus arrived before the sixth punch");
            scene.assertPaid(220 * 5 / 6F);
            scene.tick(1);
            helper.assertTrue(scene.target.getHealth() == 22, "The sixth emergency punch did not add 3 HP");
            scene.assertPaid(220);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void calmBarrageEndsOnFullHealthAndPaysForTwoPunches(GameTestHelper helper) {
        try (Scene scene = new Scene(helper, 57)) {
            scene.begin(false, false);
            scene.tick(4);
            helper.assertTrue(scene.target.getHealth() == 59, "The first calm punch did not heal 2 HP");
            scene.assertPaid(132);
            scene.tick(4);
            helper.assertTrue(scene.target.getHealth() == 60 && scene.stand.getCurStandAction() == null,
                    "The calm barrage did not end as soon as the target reached full health");
            scene.tick(32);
            scene.assertPaid(144);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void calmBarrageStopsAfterTenPunchesAndNativeActionRoundTrips(GameTestHelper helper) {
        try (Scene scene = new Scene(helper, 20)) {
            scene.begin(false, false);
            scene.tick(4);
            EntityActionInstance action = scene.stand.getCurStandAction();
            ActionAnimIdentifier animation = ActionAnimIdentifier.getOrCreate("barrage", false);
            helper.assertTrue(action != null && action.getEntityAnim() == animation,
                    "The Stand's native action slot did not select Crazy Diamond's barrage animation");
            FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
            try {
                EntityActionInstance.encode(buffer, action);
                EntityActionInstance decoded = EntityActionInstance.decode(helper.getLevel(), buffer);
                helper.assertTrue(decoded != null && decoded.getEntityAnim() == animation
                                && decoded.getPhase() == ActionPhase.PERFORM && decoded.getPhaseTick() == 4
                                && decoded.standRotationTarget != null
                                && decoded.standRotationTarget.resolveEntityId(helper.getLevel()).getEntity() == scene.target,
                        "The core action snapshot did not preserve the active animation, phase or friendly target");
            }
            finally {
                buffer.release();
            }
            scene.tick(35);
            helper.assertTrue(scene.target.getHealth() == 38 && scene.stand.getCurStandAction() != null,
                    "The calm barrage did not retain its tenth punch until tick 40");
            scene.tick(1);
            helper.assertTrue(scene.target.getHealth() == 40 && scene.stand.getCurStandAction() == null,
                    "The calm barrage did not end after ten 2 HP punches at tick 40");
            scene.assertPaid(240);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void rangeChecksStartAtFiveAndStopPastSixWithoutChargingFuturePunches(GameTestHelper helper) {
        try (Scene scene = new Scene(helper, 20)) {
            scene.moveTarget(5.125);
            helper.assertTrue(!scene.start(scene.target, true, false, 0, ELIGIBLE),
                    "Crazy Diamond began beyond five blocks");
            scene.moveTarget(5);
            scene.begin(false, false);
            scene.moveTarget(6.125);
            scene.tick(1);
            helper.assertTrue(scene.stand.getCurStandAction() == null && scene.target.getHealth() == 20,
                    "Crazy Diamond did not stop before the first punch when the recipient left range");
            scene.assertPaid(0);
            scene.moveTarget(5);
            scene.begin(true, false);
            scene.moveTarget(6);
            scene.tick(4);
            helper.assertTrue(scene.target.getHealth() == 21.5F, "Crazy Diamond stopped at exactly six blocks");
            scene.moveTarget(6.125);
            scene.tick(1);
            helper.assertTrue(scene.stand.getCurStandAction() == null && scene.target.getHealth() == 21.5F,
                    "Crazy Diamond kept going past six blocks");
            scene.assertPaid(30);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void summoningBarrageStopsWhenThePatientLeavesRange(GameTestHelper helper) {
        try (Scene scene = new Scene(helper, 20, true)) {
            scene.begin(true, false);
            scene.moveTarget(6.125);
            scene.tickStand();
            helper.assertTrue(scene.stand.getCurStandAction() == null && scene.target.getHealth() == 20,
                    "Crazy Diamond kept its support action on an out-of-range patient during the summon lock");
            scene.assertPaid(0);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void summoningBarrageStopsWhenThePatientDies(GameTestHelper helper) {
        try (Scene scene = new Scene(helper, 20, true)) {
            scene.begin(true, false);
            scene.target.kill();
            helper.assertTrue(!scene.target.isAlive(), "Fixture could not kill the patient");
            scene.tickStand();
            helper.assertTrue(scene.stand.getCurStandAction() == null,
                    "Crazy Diamond kept its support action on a dead patient during the summon lock");
            scene.assertPaid(0);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void stunnedBarragePausesForAValidPatientAndStopsWhenTheyLeaveRange(GameTestHelper helper) {
        try (Scene scene = new Scene(helper, 20)) {
            scene.begin(true, false);
            scene.tick(4);
            EntityActionInstance barrage = scene.stand.getCurStandAction();
            scene.stunStand();
            scene.tickStand();
            helper.assertTrue(scene.stand.getCurStandAction() == barrage && barrage.getPhaseTick() == 4,
                    "A valid support action did not pause while Crazy Diamond was stunned");
            scene.moveTarget(6.125);
            scene.tickStand();
            helper.assertTrue(ModStatusEffects.isStunned(scene.stand) && scene.stand.getCurStandAction() == null
                            && scene.target.getHealth() == 21.5F,
                    "Crazy Diamond kept its support action on an out-of-range patient through Stand stun");
            scene.assertPaid(30);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void stunnedBarrageEndsOnRetractionAndSummoningBarrageEndsOnDeathOrRecall(GameTestHelper helper) {
        try (Scene scene = new Scene(helper, 20)) {
            scene.begin(true, false);
            scene.stunStand();
            scene.stand.retract();
            scene.tickStand();
            helper.assertTrue(scene.stand.getCurStandAction() == null && scene.target.getHealth() == 20,
                    "A stunned Crazy Diamond kept its support action when it started retracting");
            scene.assertPaid(0);
        }
        try (Scene scene = new Scene(helper, 20, true)) {
            scene.begin(true, false);
            StandSlots.unsummonAll(scene.healer);
            helper.assertTrue(!scene.power.isSummoned() && scene.stand.getCurStandAction() == null,
                    "Recalling Crazy Diamond during its summon lock kept the support action");
            scene.assertPaid(0);
        }
        try (Scene scene = new Scene(helper, 20, true)) {
            scene.begin(true, false);
            scene.healer.kill();
            helper.assertTrue(!scene.healer.isAlive(), "Fixture could not kill the user");
            if (!scene.stand.isRemoved()) {
                scene.tickStand();
            }
            helper.assertTrue(scene.stand.getCurStandAction() == null && scene.target.getHealth() == 20,
                    "Crazy Diamond kept its support action when its user died during the summon lock");
            scene.assertPaid(0);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void supportBarrageFollowsTheNativeRandomImpactRhythmAndMix(GameTestHelper helper) {
        try (Scene scene = new Scene(helper, 20); ImpactLog impacts = new ImpactLog(scene)) {
            scene.begin(true, false);
            long seed = 8291L;
            scene.stand.getRandom().setSeed(seed);
            RandomSource expectedRandom = RandomSource.create(seed);
            double nextImpactTick = 4;
            int sampleCount = 0;
            boolean sampledBetweenPunches = false;
            for (int tick = 1; tick <= 24; tick++) {
                scene.tick(1);
                boolean due = tick >= nextImpactTick;
                int expectedCount = sampleCount + (due ? 1 : 0);
                helper.assertTrue(impacts.events.size() == expectedCount,
                        "Crazy Diamond's native randomized impact rhythm differed at active tick " + tick);
                if (due) {
                    sampledBetweenPunches |= tick % 4 != 0;
                    float mean = 250.0F / Math.max(40,
                            StandStatFormulas.getBarrageHitsPerSecond(20 * scene.stand.getStandEfficiency()));
                    float gap = (float) expectedRandom.nextGaussian() + mean;
                    nextImpactTick = tick + (double) gap;
                    float volume = 0.5F + expectedRandom.nextFloat() * 0.25F;
                    float pitch = 0.85F + expectedRandom.nextFloat() * 0.3F;
                    var impact = impacts.events.get(sampleCount++);
                    helper.assertTrue(impact.getOriginalVolume() == volume && impact.getOriginalPitch() == pitch,
                            "Crazy Diamond support impact did not use the native randomized mix");
                }
            }
            helper.assertTrue(sampledBetweenPunches, "The fixture requires an impact between healing punches");
            scene.tick(4);
            helper.assertTrue(impacts.events.size() == sampleCount, "The last impact continued after the healing barrage stopped");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void silentCrazyDiamondHealsWithoutPlayingBarrageImpacts(GameTestHelper helper) {
        try (Scene scene = new Scene(helper, 20); ImpactLog impacts = new ImpactLog(scene)) {
            scene.stand.setSilent(true);
            scene.begin(true, false);
            scene.tick(4);
            helper.assertTrue(scene.target.getHealth() == 21.5F && impacts.events.isEmpty(),
                    "A silent Crazy Diamond lost its heal or emitted the barrage sample");
            scene.assertPaid(30);
            scene.stand.setSilent(false);
            scene.tick(1);
            helper.assertTrue(scene.target.getHealth() == 21.5F && impacts.events.size() == 1,
                    "Unmuting an active barrage did not restore sound between healing punches");
            scene.moveTarget(6.125);
            scene.tick(8);
            helper.assertTrue(impacts.events.size() == 1 && scene.stand.getCurStandAction() == null,
                    "A canceled barrage sent another impact");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 90)
    public static void scheduledBarragePausesThroughSummonLockAndHeldUseThenAbortsOutOfRange(GameTestHelper helper) {
        ScheduledScene scene = new ScheduledScene(helper);
        helper.startSequence()
                .thenWaitUntil(scene::findGoalBarrage)
                .thenExecute(scene::stunUserDuringSummon)
                .thenWaitUntil(() -> helper.assertTrue(scene.stand.summonLockTicks == 0,
                        "Waiting for Crazy Diamond's summon lock to expire"))
                .thenExecuteAfter(4, () -> scene.check(() -> {
                    helper.assertTrue(ModStatusEffects.isStunned(scene.healer), "The user stun expired early");
                    scene.assertPaused(0, 12.0F);
                    helper.assertTrue(scene.power.getStamina() == scene.power.getMaxStamina(),
                            "The paused first punch spent stamina");
                    scene.healer.removeEffect(ModStatusEffects.STUN);
                }))
                .thenWaitUntil(() -> helper.assertTrue(scene.owner.getHealth() > 12.0F,
                        "The scheduled barrage did not resume when the user recovered"))
                .thenExecute(() -> scene.check(() -> {
                    scene.assertPaused(4, 14.0F);
                    MobCreatureAIGameTests.refuseSummons(scene.healer, true, false);
                    helper.assertTrue(MobStandAI.think(scene.healer) == MobStandAI.Think.HELD,
                            "The fixture did not block the user's summon key");
                }))
                .thenExecuteAfter(3, () -> scene.check(() -> {
                    scene.assertPaused(4, 14.0F);
                    scene.owner.setPos(scene.healer.position().add(6.125D, 0, 0));
                }))
                .thenExecuteAfter(1, () -> {
                    try (scene) {
                        helper.assertTrue(MobStandAI.think(scene.healer) == MobStandAI.Think.HELD
                                        && scene.stand.getCurStandAction() == null && scene.owner.getHealth() == 14.0F,
                                "The scheduled barrage did not clear an out-of-range patient while the user was held");
                    }
                })
                .thenSucceed();
    }

    private static final class ImpactLog implements AutoCloseable {
        final List<PlayLevelSoundEvent.AtPosition> events = new ArrayList<>();
        private final Consumer<PlayLevelSoundEvent.AtPosition> listen;

        ImpactLog(Scene scene) {
            listen = event -> {
                if (event.getLevel() == scene.helper.getLevel() && event.getSound() != null
                        && event.getSound().value() == ModSoundEvents.CRAZY_DIAMOND_PUNCH_BARRAGE.get()
                        && event.getPosition().distanceToSqr(scene.origin) < 25.0D) {
                    Vec3 center = new Vec3(scene.target.getX(), scene.target.getY(0.5D), scene.target.getZ());
                    scene.helper.assertTrue(event.getPosition().equals(center),
                            "Crazy Diamond support impacts did not play at the patient's center");
                    events.add(event);
                }
            };
            NeoForge.EVENT_BUS.addListener(PlayLevelSoundEvent.AtPosition.class, listen);
        }

        @Override
        public void close() {
            NeoForge.EVENT_BUS.unregister(listen);
        }
    }

    private static final class ScheduledScene implements AutoCloseable {
        final GameTestHelper helper;
        final Wolf healer;
        final Cow owner;
        final StandPower power;
        StandEntity stand;
        EntityActionInstance barrage;

        ScheduledScene(GameTestHelper helper) {
            this.helper = helper;
            ServerLevel level = helper.getLevel();
            Vec3 center = TemplateChunkLayout.absolute(helper, new Vec3(3.5, 4, 3.5), 0, 11, 0, 8);
            owner = EntityType.COW.create(level);
            helper.assertTrue(owner != null, "Fixture could not create a Crazy Diamond patient");
            owner.setNoGravity(true);
            owner.setPos(center.add(2, 0, 0));
            owner.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.0D);
            owner.getAttribute(Attributes.MAX_HEALTH).setBaseValue(20.0D);
            owner.setHealth(12.0F);
            owner.getPersistentData().putBoolean(MobPowerUtil.PROCESSED_TAG, true);
            healer = EntityType.WOLF.create(level);
            helper.assertTrue(healer != null, "Fixture could not create a Crazy Diamond user");
            healer.setOwnerUUID(owner.getUUID());
            healer.setTame(true, false);
            healer.setNoGravity(true);
            healer.setPos(center);
            healer.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.0D);
            healer.getPersistentData().putBoolean(MobPowerUtil.PROCESSED_TAG, true);
            check(() -> {
                helper.assertTrue(level.addFreshEntity(owner) && level.addFreshEntity(healer)
                                && CreatureBonds.isBondedTo(healer, owner.getUUID()),
                        "Fixture could not add its patient and bonded Crazy Diamond user");
                helper.assertTrue(healer.goalSelector.getAvailableGoals().stream().anyMatch(goal -> goal.getGoal() instanceof StandPowerMobGoal),
                        "Fixture has no installed Stand goal");
                helper.assertTrue(MobPowerUtil.grantStand(healer, JojoRegistries.DEFAULT_STANDS_REG.get(DIAMOND), true),
                        "Fixture could not grant Crazy Diamond");
            });
            power = StandSlots.basePower(healer);
            power.setStamina(power.getMaxStamina());
        }

        void findGoalBarrage() {
            stand = power.getSummonedStandEntity();
            barrage = stand == null ? null : stand.getCurStandAction();
            helper.assertTrue(barrage != null && barrage.getEntityAnim() == ActionAnimIdentifier.getOrCreate("barrage", false),
                    "The scheduled Stand goal did not summon Crazy Diamond for its owner");
        }

        void stunUserDuringSummon() {
            check(() -> {
                helper.assertTrue(stand.summonLockTicks > 0 && barrage.getPhaseTick() == 0,
                        "Fixture missed Crazy Diamond's natural summon lock");
                healer.addEffect(new MobEffectInstance(ModStatusEffects.STUN, 40));
                helper.assertTrue(ModStatusEffects.isStunned(healer) && MobStandAI.think(healer) == MobStandAI.Think.HELD,
                        "Fixture could not stun the user during the summon lock");
            });
        }

        void assertPaused(float phaseTick, float health) {
            helper.assertTrue(power.getSummonedStandEntity() == stand && stand.getCurStandAction() == barrage
                            && barrage.getPhaseTick() == phaseTick && owner.getHealth() == health,
                    "Crazy Diamond did not preserve the same treatment at phase tick " + phaseTick + " and health " + health);
        }

        void check(Runnable assertion) {
            try {
                assertion.run();
            }
            catch (RuntimeException failure) {
                close();
                throw failure;
            }
        }

        @Override
        public void close() {
            MobCreatureAIGameTests.refuseSummons(healer, false, false);
            StandSlots.unsummonAll(healer);
            healer.discard();
            owner.discard();
        }
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void selfDeniedAndBusyCastsLeaveStaminaAndTheActionUntouched(GameTestHelper helper) {
        try (Scene scene = new Scene(helper, 20)) {
            scene.healer.setHealth(3);
            helper.assertTrue(!scene.start(scene.healer, false, false, 0, ELIGIBLE),
                    "Crazy Diamond began healing its own user");
            MobStandAI.setUse(scene.healer, POLICY, MobStandAI.Use.DENY);
            helper.assertTrue(!scene.start(scene.target, false, false, 0, ELIGIBLE),
                    "Crazy Diamond began under Stand use DENY");
            MobStandAI.setUse(scene.healer, POLICY, MobStandAI.Use.ALLOW);
            EntityActionInstance block = ModSpecialActions.STAND_ENTITY_BLOCK.get()
                    .initActionOnAbilityUse(helper.getLevel(), scene.healer, scene.stand, null);
            scene.stand.getStandActionComponent().setAction(block, scene.healer, SyncType.NO_SYNC);
            helper.assertTrue(!scene.start(scene.target, true, false, 0, ELIGIBLE)
                            && scene.stand.getCurStandAction() == block,
                    "The healing barrage replaced an occupied Stand action");
            scene.stand.getStandActionComponent().setAction(null, scene.healer, SyncType.NO_SYNC);
            helper.assertTrue(scene.healer.getHealth() == 3 && scene.target.getHealth() == 20,
                    "A rejected healing barrage changed health");
            scene.assertPaid(0);
            scene.begin(false, false);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void eligibilityLossAndStaminaFloorEndTheBarrageWithoutAnUnpaidPunch(GameTestHelper helper) {
        try (Scene scene = new Scene(helper, 20)) {
            boolean[] eligible = {true};
            helper.assertTrue(scene.start(scene.target, false, false, 0, target -> eligible[0]),
                    "Crazy Diamond did not start against the eligible ally");
            scene.tick(4);
            eligible[0] = false;
            scene.tick(1);
            helper.assertTrue(scene.stand.getCurStandAction() == null && scene.target.getHealth() == 22,
                    "The barrage did not end when the selected ally became ineligible");
            scene.assertPaid(132);

            float floor = scene.power.getMaxStamina() * 0.2F;
            scene.power.setStamina(floor + scene.cost(132) + scene.cost(6));
            helper.assertTrue(!scene.start(scene.target, true, false, 0.2F, ELIGIBLE),
                    "Crazy Diamond started a combat barrage without its full cost above the floor");
            helper.assertTrue(scene.start(scene.target, false, false, 0.2F, ELIGIBLE),
                    "A calm barrage with enough stamina for its first punch did not start");
            scene.tick(8);
            helper.assertTrue(scene.stand.getCurStandAction() == null && scene.target.getHealth() == 24,
                    "The second calm punch occurred even though it would spend the stamina floor");
            helper.assertTrue(Math.abs(scene.power.getStamina() - floor - scene.cost(6)) < 0.01F,
                    "An unaffordable follow-up punch took stamina");
        }
        helper.succeed();
    }

    private static final class Scene implements AutoCloseable {
        final GameTestHelper helper;
        final Vec3 origin;
        final RecordingWolf healer;
        final RecordingWolf target;
        final RecordingWolf hostile;
        final StandPower power;
        final StandEntity stand;
        final float initialStamina;

        Scene(GameTestHelper helper, float health) {
            this(helper, health, false);
        }

        Scene(GameTestHelper helper, float health, boolean startDuringSummonLock) {
            this.helper = helper;
            origin = TemplateChunkLayout.absolute(helper, new Vec3(3.5, 4, 3.5), 0, 11, 0, 8);
            healer = wolf(origin);
            target = wolf(origin.add(2, 0, 0));
            hostile = wolf(origin.add(0, 0, 2));
            UUID owner = UUID.randomUUID();
            healer.setOwnerUUID(owner);
            target.setOwnerUUID(owner);
            healer.setTame(true, false);
            target.setTame(true, false);
            target.setHealth(health);
            helper.assertTrue(MobPowerUtil.grantStand(healer, JojoRegistries.DEFAULT_STANDS_REG.get(DIAMOND), true),
                    "Fixture could not give the caster Crazy Diamond");
            power = StandSlots.basePower(healer);
            helper.assertTrue(StandSlots.summon(healer, 0), "Fixture could not summon Crazy Diamond");
            stand = power.getSummonedStandEntity();
            helper.assertTrue(stand != null && !power.isStaminaInfinite(), "Fixture requires Crazy Diamond and finite stamina");
            if (startDuringSummonLock) {
                helper.assertTrue(stand.summonLockTicks > 0, "Fixture requires Crazy Diamond's natural summon lock");
            }
            else {
                int summonLock = stand.summonLockTicks;
                for (int tick = 0; tick < summonLock; tick++) {
                    tickStand();
                }
                helper.assertTrue(stand.summonLockTicks == 0, "Crazy Diamond's summon lock did not count down");
            }
            power.setStamina(power.getMaxStamina());
            initialStamina = power.getStamina();
        }

        private RecordingWolf wolf(Vec3 position) {
            RecordingWolf wolf = new RecordingWolf(helper.getLevel());
            wolf.setPos(position);
            wolf.setNoAi(true);
            wolf.setNoGravity(true);
            wolf.getAttribute(Attributes.MAX_HEALTH).setBaseValue(60);
            wolf.setHealth(60);
            helper.getLevel().addFreshEntity(wolf);
            return wolf;
        }

        void moveTarget(double distance) {
            target.setPos(origin.add(distance, 0, 0));
        }

        boolean start(LivingEntity recipient, boolean combat, boolean emergency, float floor,
                Predicate<LivingEntity> eligibility) {
            return CrazyDiamondSupportBarrage.start(healer, power, recipient, combat, emergency, floor, eligibility);
        }

        void begin(boolean combat, boolean emergency) {
            helper.assertTrue(start(target, combat, emergency, 0, ELIGIBLE),
                    "Crazy Diamond did not start a healing barrage on its eligible ally");
        }

        void tick(int ticks) {
            for (int tick = 0; tick < ticks; tick++) {
                stand.getStandActionComponent().tick();
            }
        }

        void tickStand() {
            helper.getLevel().tickNonPassenger(stand);
        }

        void stunStand() {
            stand.addEffect(new MobEffectInstance(ModStatusEffects.STUN, 40));
            helper.assertTrue(ModStatusEffects.isStunned(stand), "Fixture could not stun Crazy Diamond");
        }

        float cost(float nominal) {
            return power.getStaminaCostShare(nominal * power.getMaxStamina() / 1000);
        }

        void assertPaid(float nominal) {
            helper.assertTrue(Math.abs(power.getStamina() - (initialStamina - cost(nominal))) < 0.01F,
                    "Crazy Diamond did not charge only the landed punches at nominal cost " + nominal);
        }

        @Override
        public void close() {
            StandSlots.unsummonAll(healer);
            healer.discard();
            target.discard();
            hostile.discard();
        }
    }

    private static final class RecordingWolf extends Wolf {
        int hurtCalls;
        int knockbackCalls;

        RecordingWolf(Level level) {
            super(EntityType.WOLF, level);
        }

        @Override
        public boolean hurt(DamageSource source, float amount) {
            hurtCalls++;
            return super.hurt(source, amount);
        }

        @Override
        public void knockback(double strength, double x, double z) {
            knockbackCalls++;
            super.knockback(strength, x, z);
        }
    }
}
