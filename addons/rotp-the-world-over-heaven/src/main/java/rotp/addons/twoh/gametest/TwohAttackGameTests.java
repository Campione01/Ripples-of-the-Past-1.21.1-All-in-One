package rotp.addons.twoh.gametest;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohCorpsePartIdsGameTests;
import rotp.addons.twoh.TwohCorpsePower;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.TwohTuning;
import rotp.addons.twoh.TwohAttacks;
import rotp.addons.twoh.TwohErosion;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.TwohTestIsolation;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.timestop.TimeStopBehaviorPolicies;
import rotp.core.customobjects.entity_projectile.KnifeEntity;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModGamerules;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.util.functions.DamageUtil;

import net.minecraft.commands.arguments.EntityAnchorArgument.Anchor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.boss.EnderDragonPart;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohAttackGameTests {
    private static final int READY = 24;

    private TwohAttackGameTests() {}

    @GameTest(template = "empty", batch = "twohAttackGriefing", timeoutTicks = 65)
    public static void b17TakedownRespectsBlockRules(GameTestHelper helper) {
        Scene s = new Scene(helper);
        helper.runAtTickTime(READY, () -> {
            BlockPos impact = BlockPos.containing(s.origin.add(2, 1, 0));
            var rules = s.level.getGameRules();
            var mobGriefing = rules.getRule(GameRules.RULE_MOBGRIEFING);
            var standGriefing = rules.getRule(ModGamerules.BREAK_BLOCKS);
            boolean mobWasEnabled = mobGriefing.get();
            boolean standWasEnabled = standGriefing.get();
            try {
                standGriefing.set(true, s.level.getServer());
                mobGriefing.set(false, s.level.getServer());
                s.setBlock(impact, Blocks.GLASS);
                s.punchBlock(impact);
                helper.assertTrue(s.level.getBlockState(impact).is(Blocks.GLASS),
                        "Takedown broke glass with mobGriefing disabled");

                mobGriefing.set(true, s.level.getServer());
                s.punchBlock(impact);
                helper.assertTrue(s.level.getBlockState(impact).isAir(),
                        "Takedown did not reach the breakable positive-control block");

                s.setBlock(impact, Blocks.BEDROCK);
                s.punchBlock(impact);
                helper.assertTrue(s.level.getBlockState(impact).is(Blocks.BEDROCK),
                        "Takedown damaged bedrock");
                helper.succeed();
            }
            finally {
                mobGriefing.set(mobWasEnabled, s.level.getServer());
                standGriefing.set(standWasEnabled, s.level.getServer());
            }
        });
    }

    @GameTest(template = "empty", batch = "twohAttackLightning", timeoutTicks = 110)
    public static void b19LightningIsFreeVisualAndUnblockable(GameTestHelper helper) {
        Scene s = new Scene(helper);
        Vec3 aim = s.origin.add(6, s.user.getEyeHeight(), 0);
        BlockPos impact = BlockPos.containing(aim);
        Vec3 blinkDestination = Vec3.atBottomCenterOf(impact.above());
        Vec3 center = new Vec3(impact.getX(), aim.y, aim.z);
        s.setBlock(impact, Blocks.OXIDIZED_COPPER);
        s.setBlock(impact.north(), Blocks.BEDROCK);
        Skeleton shield = s.mob(EntityType.SKELETON, blinkDestination.add(0.65, 0, 0));
        shield.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHIELD));
        shield.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(Items.CARVED_PUMPKIN));
        Villager villager = s.mob(EntityType.VILLAGER, center.add(0, 0, 2.25));
        Creeper creeper = s.mob(EntityType.CREEPER, center.add(0, 0, -2.25));
        Cow outside = s.mob(EntityType.COW, center.add(0, 4, 0));
        record BoltHit(UUID id, Vec3 impact, float requested, float dealt, float blocked, boolean facingShield) {}
        List<BoltHit> shieldHits = new ArrayList<>();
        float shieldStartingHealth = shield.getHealth();
        var blockableType = s.level.damageSources().mobAttack(s.user).typeHolder();
        Consumer<LivingDamageEvent.Post> witnessDamage = event -> {
            DamageSource source = event.getSource();
            if (event.getEntity() == shield && source.getEntity() == s.user
                    && source.getDirectEntity() instanceof LightningBolt bolt) {
                DamageSource blockable = new DamageSource(blockableType, bolt, s.user);
                shieldHits.add(new BoltHit(bolt.getUUID(), bolt.position(), event.getOriginalDamage(),
                        event.getNewDamage(), event.getBlockedDamage(), shield.isDamageSourceBlocked(blockable)));
            }
        };
        NeoForge.EVENT_BUS.addListener(witnessDamage);
        s.afterTest = () -> NeoForge.EVENT_BUS.unregister(witnessDamage);
        Vec3 shieldAim = blinkDestination.add(0, shield.getEyeHeight(), 0);
        Map<UUID, Vec3> bolts = new HashMap<>();
        Vec3[] landing = {null};
        AABB area = new AABB(center, center).inflate(5, 7, 5);

        helper.onEachTick(() -> {
            if (TwohAttacks.isChargingLightning(s.user)) {
                s.user.getLookControl().setLookAt(aim.x, aim.y, aim.z, 180, 180);
                shield.getLookControl().setLookAt(shieldAim.x, shieldAim.y, shieldAim.z, 180, 180);
            }
            for (LightningBolt bolt : s.level.getEntitiesOfClass(LightningBolt.class, area)) {
                if (bolts.putIfAbsent(bolt.getUUID(), bolt.position()) == null) {
                    if (landing[0] == null) {
                        landing[0] = s.user.position();
                    }
                    s.tracked.add(bolt);
                }
                helper.assertTrue(bolt.getBlocksSetOnFire() == 0, "Lightning lit a fire");
            }
        });
        helper.runAtTickTime(READY - 5, () -> {
            shield.lookAt(Anchor.EYES, shieldAim);
            shield.startUsingItem(InteractionHand.MAIN_HAND);
        });
        helper.runAtTickTime(READY, () -> {
            helper.assertTrue(shield.isBlocking(), "Lightning fixture did not raise its shield");
            helper.assertTrue(TwohSoulEnergy.get(s.user) == 0, "B19 fixture began with souls");
            s.aim(aim, new ActionTarget(impact, Direction.WEST));
            s.press("lightning_strike");
            helper.assertTrue(TwohAttacks.isChargingLightning(s.user), "Lightning failed to enter its windup");
        });
        helper.runAtTickTime(READY + 58, () -> {
            helper.assertTrue(!TwohAttacks.isChargingLightning(s.user), "Lightning remained charging");
            helper.assertTrue(landing[0] != null && landing[0].distanceToSqr(blinkDestination) < 1.0,
                    "Lightning blink at the first bolt was " + landing[0] + ", expected " + blinkDestination
                            + "; caster now at " + s.user.position() + " and " + bolts.size() + " bolts observed");
            helper.assertTrue(bolts.size() == TwohTuning.LIGHTNING_BOLT_COUNT,
                    "Lightning emitted " + bolts.size() + " bolts with zero souls");
            helper.assertTrue(bolts.values().stream().allMatch(position ->
                    position.distanceToSqr(center) <= Math.pow(3.01, 2)),
                    "A bolt landed beyond the 3-block cluster around the ground hit");
            helper.assertTrue(!shieldHits.isEmpty() && shieldHits.getFirst().impact().distanceToSqr(center) < 0.001
                            && shieldHits.getFirst().facingShield(),
                    "The center strike did not land against a raised and facing shield: " + shieldHits);
            helper.assertTrue(shieldHits.stream().map(BoltHit::id).distinct().count() == shieldHits.size()
                            && shieldHits.stream().allMatch(hit -> hit.requested() == TwohTuning.LIGHTNING_DAMAGE
                                    && hit.dealt() == TwohTuning.LIGHTNING_DAMAGE && hit.blocked() == 0),
                    "Each bolt that hits the witness must deal 8 unblockable damage: " + shieldHits);
            double total = shieldHits.stream().mapToDouble(BoltHit::dealt).sum();
            helper.assertTrue(Math.abs(shieldStartingHealth - shield.getHealth() - total) < 0.001,
                    "The witness took damage outside its recorded bolt hits: health " + shield.getHealth()
                            + ", hits " + shieldHits);
            helper.assertTrue(outside.getHealth() == 100,
                    "Lightning damaged an entity outside every bolt's hit radius");
            helper.assertTrue(villager.isAlive() && s.level.getEntitiesOfClass(Witch.class, area).isEmpty(),
                    "Visual lightning converted the villager");
            helper.assertTrue(creeper.isAlive() && !creeper.isPowered(), "Visual lightning charged the creeper");
            helper.assertTrue(s.level.getBlockState(impact).is(Blocks.OXIDIZED_COPPER)
                            && s.level.getBlockState(impact.north()).is(Blocks.BEDROCK),
                    "Visual lightning changed the test blocks");
            helper.assertTrue(TwohSoulEnergy.get(s.user) == 0 && s.power.isAbilityOnCooldown("lightning_strike"),
                    "Lightning used souls or failed to set its cooldown");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohAttackKnives", timeoutTicks = 115)
    public static void b20KnivesRechargeAndVolleyWorksForFree(GameTestHelper helper) {
        Scene s = new Scene(helper);
        Cow target = s.mob(EntityType.COW, s.origin.add(7, 0, 0));
        Set<UUID> knives = new HashSet<>();
        KnifeEntity[] first = {null};
        double[] initialZ = {0};
        boolean[] steered = {false};
        List<Long> volleyTicks = new ArrayList<>();
        helper.onEachTick(() -> {
            for (KnifeEntity knife : s.level.getEntitiesOfClass(KnifeEntity.class, s.area,
                    projectile -> projectile.getOwner() == s.user)) {
                if (knives.add(knife.getUUID())) {
                    s.tracked.add(knife);
                    if (first[0] == null) {
                        first[0] = knife;
                        initialZ[0] = knife.getDeltaMovement().z;
                        target.setPos(target.position().add(0, 0, 1.4));
                    }
                    if (helper.getTick() >= READY + 55) {
                        volleyTicks.add(helper.getTick());
                    }
                }
                if (knife == first[0] && knife.getDeltaMovement().z > initialZ[0] + 0.025) {
                    steered[0] = true;
                }
            }
        });
        for (int i = 0; i < TwohTuning.KNIFE_CHARGES; i++) {
            helper.runAtTickTime(READY + i * 8, () -> {
                s.aim(target.getBoundingBox().getCenter(), new ActionTarget(target));
                s.press("knife_attack");
            });
        }
        helper.runAtTickTime(READY + 34, () -> {
            helper.assertTrue(knives.size() == 4 && !s.tryPress("knife_attack"),
                    "Knife Attack failed to give four throws before refusing a fifth");
            helper.assertTrue(steered[0] && target.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),
                    "A moving target neither steered the knife nor received slowness");
            helper.assertTrue(TwohSoulEnergy.get(s.user) == 0, "Knife Attack charged souls");
        });
        helper.runAtTickTime(READY + 45, () -> s.press("knife_attack"));
        helper.runAtTickTime(READY + 55, () -> {
            helper.assertTrue(knives.size() == 5, "The first charge did not return after two seconds");
            s.press("knife_volley");
        });
        helper.runAtTickTime(READY + 76, () -> {
            helper.assertTrue(knives.size() == 9 && volleyTicks.size() == 4
                            && volleyTicks.stream().distinct().count() == 4,
                    "Volley must emit four knives on distinct ticks");
            helper.assertTrue(TwohSoulEnergy.get(s.user) == 0 && s.power.isAbilityOnCooldown("knife_volley"),
                    "Volley used souls or failed to set its cooldown");
            helper.succeed();
        });
    }

    // The volley test in this batch can share our chunk. Let it finish before stopping time.
    @GameTest(template = "empty", batch = "twohAttackKnives", setupTicks = 116, timeoutTicks = 125)
    public static void summonedKnifeResumesFlightAfterAbsoluteStop(GameTestHelper helper) {
        Scene s = new Scene(helper);
        var state = s.level.getData(ModDataAttachmentTypes.TIME_STOP.get());
        s.afterTest = () -> state.endAbsoluteStopForDepartingOwner(s.user);
        helper.runAtTickTime(READY, () -> {
            int stopTicks = 80;
            var stop = TimeStopState.Instance.of(s.user.getId(), stopTicks, stopTicks, s.user.chunkPosition(), 1, s.user,
                    "the_world_time_stop").withAbsolute(TimeStopBehaviorPolicies.isAbsolute(s.power));
            helper.assertTrue(state.tryPutInstance(stop) && state.getInstance(stop.id())
                    .filter(active -> active.absolute() && active.isActive()).isPresent(),
                    "TWOH did not start an absolute stop");

            s.aim(s.user.getEyePosition().add(24, 0, 0), ActionTarget.EMPTY);
            s.press("knife_attack");
            EntityActionInstance attack = s.stand.getCurStandAction();
            attack.setPhaseStart(ActionPhase.PERFORM);
            attack._tickAction();
            var knives = s.level.getEntitiesOfClass(KnifeEntity.class, s.area, knife -> knife.getOwner() == s.user);
            s.tracked.addAll(knives);
            helper.assertTrue(knives.size() == 1, "Knife Attack did not summon exactly one knife");
            KnifeEntity knife = knives.getFirst();
            helper.assertTrue(!knife.shouldBeSaved() && state.isTimeStopped(knife) && !state.shouldFreeze(knife)
                    && knife.canMoveInStoppedTime() && knife.getDeltaMovement().x > 1,
                    "The summoned knife was not flying forward under its owner's absolute stop");

            Vec3[] last = {knife.position()};
            for (int i = 1; i <= 5; i++) {
                int tick = i;
                helper.runAfterDelay(tick, () -> {
                    helper.assertTrue(knife.isAlive() && state.isTimeStopped(knife) && knife.getX() - last[0].x > 1
                            && knife.getDeltaMovement().x > 1 && knife.canMoveInStoppedTime() == (tick < 5),
                            "Expected five clear flight ticks, failed at " + tick + " with " + knife.getDeltaMovement());
                    last[0] = knife.position();
                });
            }
            boolean[] frozenAfterFlight = {false};
            helper.runAfterDelay(7, () -> {
                frozenAfterFlight[0] = state.shouldFreeze(knife);
                helper.assertTrue(knife.isAlive() && state.isTimeStopped(knife) && knife.position().equals(last[0])
                                && (frozenAfterFlight[0] || knife.tickCount > 5),
                        "The knife did not wait in midair after its five free ticks");
            });
            helper.runAfterDelay(stopTicks - 10, () -> {
                helper.assertTrue(knife.isAlive() && state.isTimeStopped(knife) && knife.position().equals(last[0]),
                        "The suspended knife must outlast its 60-tick flight limit during an absolute stop");
            });
            helper.runAfterDelay(stopTicks + 2, () -> {
                helper.assertTrue(state.getInstance(stop.id()).isEmpty() && !state.isTimeStopped(knife),
                        "The absolute stop did not expire");
                helper.assertTrue(knife.isAlive() && knife.getX() - last[0].x > 1 && knife.getDeltaMovement().x > 1,
                        "Unobstructed TWOH knife lost forward motion on resume: dx=" + (knife.getX() - last[0].x)
                                + ", velocity=" + knife.getDeltaMovement() + ", frozen at tick 7=" + frozenAfterFlight[0]);
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "twohAttackDarkEnergy", timeoutTicks = 145)
    public static void b20DarkEnergyAndTornadoApplyTheirEffectsForFree(GameTestHelper helper) {
        Scene s = new Scene(helper);
        Cow target = s.mob(EntityType.COW, s.origin.add(2, 0, 0));
        Vec3 startingPosition = target.position();
        boolean[] caught = {false};
        boolean[] launched = {false};
        helper.onEachTick(() -> {
            if (helper.getTick() >= READY + 45) {
                caught[0] |= target.hasEffect(ModStatusEffects.STUN);
                launched[0] |= target.getDeltaMovement().y > 0.1;
            }
        });
        helper.runAtTickTime(READY, () -> {
            s.aim(target.getBoundingBox().getCenter(), new ActionTarget(target));
            s.press("dark_energy");
        });
        helper.runAtTickTime(READY + 35, () -> {
            var slow = target.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
            helper.assertTrue(slow != null && slow.getAmplifier() == 3
                            && target.hasEffect(MobEffects.DIG_SLOWDOWN) && target.hasEffect(MobEffects.POISON),
                    "Dark Energy failed to paralyze and poison its target");
            helper.assertTrue(s.power.isAbilityOnCooldown("dark_energy"), "Dark Energy has no cooldown");
        });
        helper.runAtTickTime(READY + 45, () -> {
            target.removeAllEffects();
            target.setPos(startingPosition);
            target.setDeltaMovement(Vec3.ZERO);
            s.press("dark_tornado");
        });
        helper.runAtTickTime(READY + 97, () -> {
            helper.assertTrue(caught[0] && launched[0] && target.hasEffect(MobEffects.POISON)
                            && target.hasEffect(MobEffects.BLINDNESS),
                    "Dark Tornado did not stun, then launch, poison and blind");
            helper.assertTrue(TwohSoulEnergy.get(s.user) == 0 && s.power.isAbilityOnCooldown("dark_tornado"),
                    "Dark Tornado used souls or failed to set its cooldown");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohAttackScaledDarkTornado")
    public static void darkTornadoBurstReachesTheWholeCorpsesFogRadius(GameTestHelper helper) {
        var caster = new TwohMockPlayer(helper);
        BlockPos anchor = helper.absolutePos(BlockPos.ZERO);
        var chunk = new ChunkPos(anchor);
        caster.setPos(chunk.getMinBlockX() + 3.5, anchor.getY() + 9, chunk.getMinBlockZ() + 8.5);
        caster.setNoGravity(true);
        helper.assertTrue(helper.getLevel().addFreshEntity(caster), "Could not place the Dark Tornado caster");
        var power = PowerClass.STAND.attachGet(caster);
        var type = TheWorldOverHeavenAddon.TWOH.get();
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).applied()
                && type.summon(caster, power), "Could not summon TWOH for Dark Tornado");
        var stand = power.getSummonedStandEntity();
        power.setStamina(power.getMaxStamina());
        helper.runAtTickTime(READY, () -> {
            var caught = helper.spawnWithNoFreeWill(EntityType.COW, 1, 2, 1);
            var outside = helper.spawnWithNoFreeWill(EntityType.COW, 2, 2, 1);
            double previousScale = TwohConfig.value(TwohConfig.CORPSE_POWER_SCALE);
            try {
                TwohConfig.CORPSE_POWER_SCALE.set(1.0);
                TwohCorpsePartIdsGameTests.publishHeldParts(caster, TwohCorpsePartIdsGameTests.FULL_CORPSE);
                var bonus = TwohCorpsePower.of(caster);
                helper.assertTrue(bonus.parts() == 11 && Math.abs(bonus.darkFogRadius() - 5.0) < 0.01,
                        "The whole corpse should give a five-block fog at scale one: " + bonus.darkFogRadius());
                caught.setPos(stand.position().add(4, 0, 0));
                outside.setPos(stand.position().add(6, 0, 0));
                caster.lookAt(Anchor.EYES, caught.getBoundingBox().getCenter());
                var ability = power.getAbility("dark_tornado");
                var press = BufferingState.clickOnly();
                AbilityInput.keyPress(Scene.USE_KEY, ability, caster, null, InputMethod.CLICK, 0, press, ability.getAbilityId());
                AbilityInput.keyRelease(Scene.USE_KEY, caster);
                var action = stand.getCurStandAction();
                helper.assertTrue(press.isActionSuccess && action != null, "Dark Tornado did not start");
                action.setPhaseStart(ActionPhase.PERFORM);
                action._tickAction();
                helper.assertTrue(caught.hasEffect(ModStatusEffects.STUN) && !caught.hasEffect(MobEffects.BLINDNESS)
                                && !outside.hasEffect(ModStatusEffects.STUN),
                        "Dark Tornado should catch only the four-block target before bursting");
                for (int step = 0; step < 14 && action.getPhase() == ActionPhase.PERFORM; step++) {
                    action._tickAction();
                }
                helper.assertTrue(action.getPhase() == ActionPhase.RECOVERY && caught.getDeltaMovement().y > 0.1
                                && caught.hasEffect(MobEffects.POISON) && caught.hasEffect(MobEffects.BLINDNESS),
                        "Dark Tornado with the whole corpse failed to launch, poison and blind the four-block target");
                helper.assertTrue(!outside.hasEffect(MobEffects.POISON) && !outside.hasEffect(MobEffects.BLINDNESS)
                                && outside.getDeltaMovement().y <= 0.1,
                        "Dark Tornado burst reached beyond the five-block fog");
            }
            finally {
                TwohConfig.CORPSE_POWER_SCALE.set(previousScale);
                caught.discard();
                outside.discard();
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohZeroDarkEnergy")
    public static void a54ZeroDarkEnergyStopsHitsInRegion(GameTestHelper helper) {
        Scene s = new Scene(helper);
        helper.runAtTickTime(READY, () -> {
            var zeroer = s.zeroer();
            Vec3 at = s.stand.position();
            s.user.lookAt(Anchor.EYES, at.add(4, s.user.getEyeHeight(), 0));
            s.stand.lookAt(Anchor.EYES, at.add(4, s.stand.getEyeHeight(), 0));
            s.press("dark_energy");
            EntityActionInstance action = s.stand.getCurStandAction();
            action.setPhaseStart(ActionPhase.PERFORM);
            action._tickAction();

            Vec3 outside = at.add(40, 0, 0);
            helper.assertTrue(TwohAttacks.stopFieldsIn(s.level, new AABB(outside, outside).inflate(1), zeroer).isEmpty(),
                    "Zeroing stopped a dark field outside the region");
            AABB region = new AABB(at, at).inflate(3);
            helper.assertValueEqual(TwohAttacks.stopFieldsIn(s.level, region, zeroer), Set.of(s.user.getUUID()),
                    "Zeroing did not report the stopped Dark Energy caster");
            helper.assertTrue(TwohAttacks.stopFieldsIn(s.level, region, zeroer).isEmpty(),
                    "Zeroing reported a previous field twice");
            helper.assertTrue(s.stand.getCurStandAction() == action && action.getPhase() == ActionPhase.PERFORM,
                    "Zeroing ended Dark Energy's body action");

            Cow newcomer = s.mob(EntityType.COW, at.add(0.5, 0, 0));
            action._tickAction();
            helper.assertTrue(TwohErosion.erodedRemainingTicks(newcomer) == 0
                            && TwohErosion.fogAmplifier(newcomer) == -1 && !newcomer.hasEffect(MobEffects.POISON),
                    "Zeroed Dark Energy hit a new fog target");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohZeroDarkTornado")
    public static void a54ZeroDarkTornadoSkipsBurstKeepsRecovery(GameTestHelper helper) {
        Scene s = new Scene(helper);
        Cow caught = s.mob(EntityType.COW, s.origin.add(2, 0, 0));
        helper.runAtTickTime(READY, () -> {
            Vec3 at = s.stand.position();
            s.aim(caught.getBoundingBox().getCenter(), new ActionTarget(caught));
            s.press("dark_tornado");
            EntityActionInstance action = s.stand.getCurStandAction();
            action.setPhaseStart(ActionPhase.PERFORM);
            action._tickAction();
            helper.assertTrue(caught.hasEffect(ModStatusEffects.STUN) && TwohErosion.erodedRemainingTicks(caught) > 0,
                    "Dark Tornado fixture did not queue a burst");
            helper.assertValueEqual(TwohAttacks.stopFieldsIn(s.level, new AABB(at, at).inflate(3), s.zeroer()),
                    Set.of(s.user.getUUID()), "Zeroing did not report the stopped Dark Tornado caster");
            helper.assertTrue(action.getPhase() == ActionPhase.PERFORM,
                    "Zeroing ended Dark Tornado's body action");

            for (int step = 0; step < 14 && action.getPhase() == ActionPhase.PERFORM; step++) {
                action._tickAction();
            }
            helper.assertTrue(!caught.hasEffect(MobEffects.BLINDNESS) && !caught.hasEffect(MobEffects.POISON),
                    "Zeroed Dark Tornado still applied its delayed burst");
            helper.assertTrue(action.getPhase() == ActionPhase.RECOVERY && TwohErosion.erodedRemainingTicks(caught) > 0,
                    "Zeroing lost scheduled recovery or removed existing erosion");
            helper.succeed();
        });
    }
    @GameTest(template = "empty", batch = "twohRushDragon")
    public static void rushStrikesTheVisibleDragonPartOnce(GameTestHelper helper) {
        Scene s = new Scene(helper);
        helper.runAtTickTime(READY, () -> {
            s.aim(s.user.getEyePosition().add(5, 0, 0), ActionTarget.EMPTY);
            s.press("rush_attack");
            var dragon = new RushDragon(s.level);
            try {
                var action = s.stand.getCurStandAction();
                action.setPhaseStart(ActionPhase.PERFORM);
                dragon.setPos(s.origin.add(0, 12, 0));
                helper.assertTrue(s.level.addFreshEntity(dragon), "Could not add the dragon");
                for (var part : dragon.getSubEntities()) {
                    part.setPos(dragon.position());
                }
                var eyes = s.stand.getEyePosition();
                var look = s.stand.getLookAngle();
                dragon.head.setPos(eyes.add(look.scale(2)).add(0, -0.5, 0));
                dragon.getSubEntities()[3].setPos(eyes.add(look.scale(3.5)).add(0, -0.5, 0));
                float before = dragon.getHealth();
                action.actionTick();
                helper.assertTrue(dragon.calls == 1 && dragon.hit == dragon.head && dragon.getHealth() < before,
                        "Rush must land once on the nearer head, got " + dragon.calls + " hits on " + dragon.hit);
            } finally {
                dragon.discard();
                LivingComponentAction.getComponent(s.stand).setAction(null, SyncType.NO_SYNC);
            }
            helper.succeed();
        });
    }

    private static final class RushDragon extends EnderDragon {
        private EnderDragonPart hit;
        private int calls;

        RushDragon(ServerLevel level) {
            super(EntityType.ENDER_DRAGON, level);
        }

        @Override
        public boolean hurt(EnderDragonPart part, DamageSource source, float damage) {
            hit = part;
            calls++;
            return super.hurt(part, source, damage);
        }
    }

    @GameTest(template = "empty", batch = "twohAttackMelee", timeoutTicks = 125)
    public static void b20RushVulnerableAndTakedownKnockdown(GameTestHelper helper) {
        Scene s = new Scene(helper);
        Cow rush = s.mob(EntityType.COW, s.origin.add(5.4, 0, 0));
        // Keep the witness within reach when Stand-Bearing Creatures applies its small-mob modifier.
        Cow takedown = s.mob(EntityType.COW, s.origin.add(0, 0, 1.35));
        Vec3 rushPosition = rush.position();
        boolean[] finished = {false};
        boolean[] knockedDown = {false};
        EntityActionInstance[] takedownAction = {null};
        helper.onEachTick(() -> {
            if (helper.getTick() >= READY && helper.getTick() <= READY + 37 && !finished[0]) {
                var vulnerable = rush.getEffect(TwohAttacks.VULNERABLE);
                if (vulnerable != null) {
                    helper.assertTrue(vulnerable.getDuration() >= TwohTuning.RUSH_VULNERABLE_TICKS - 1,
                            "Rush vulnerability did not start at six seconds");
                    float startingHealth = rush.getHealth();
                    DamageUtil.hurtThroughInvulTicks(rush, s.level.damageSources().generic(), 5);
                    helper.assertTrue(Math.abs(startingHealth - rush.getHealth() - 6) < 0.001,
                            "Vulnerable did not amplify incoming damage by 20 percent");
                    finished[0] = true;
                }
                else {
                    rush.setPos(rushPosition);
                    rush.setDeltaMovement(Vec3.ZERO);
                }
            }
            if (helper.getTick() >= READY + 46 && helper.getTick() <= READY + 67 && takedown.getHealth() == 100) {
                s.aim(takedown.getBoundingBox().getCenter(), new ActionTarget(takedown));
            }
            if (helper.getTick() >= READY + 46 && takedown.hasEffect(ModStatusEffects.STUN)) {
                knockedDown[0] |= takedown.getDeltaMovement().y < 0;
            }
        });
        helper.runAtTickTime(READY, () -> {
            s.aim(rush.getBoundingBox().getCenter(), new ActionTarget(rush));
            s.press("rush_attack");
        });
        helper.runAtTickTime(READY + 45, () -> {
            helper.assertTrue(finished[0] && s.power.isAbilityOnCooldown("rush_attack"),
                    "Rush did not finish with Vulnerable and its cooldown");
            s.aim(takedown.getBoundingBox().getCenter(), new ActionTarget(takedown));
            s.stand.setFinisherMeter(1);
            s.press("takedown");
            takedownAction[0] = s.stand.getCurStandAction();
        });
        helper.runAtTickTime(READY + 81, () -> {
            EntityActionInstance action = takedownAction[0];
            ActionTarget strike = action == null ? null : action.punchedTarget;
            Entity struck = strike == null ? null : strike.getMainEntity();
            helper.assertTrue(takedown.getHealth() < 100 && knockedDown[0],
                    "Takedown failed: health=" + takedown.getHealth() + ", observed knockdown=" + knockedDown[0]
                            + ", strike=" + strike + ", struck entity=" + (struck == null ? null : struck.getId())
                            + ", expected entity=" + takedown.getId()
                            + ", stand reach=" + s.stand.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE));
            helper.succeed();
        });
    }

    private static final class Scene implements GameTestListener {
        private static final short USE_KEY = 62;
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final Vec3 origin;
        private final AABB area;
        private final Cow user;
        private final StandPower power;
        private final StandEntity stand;
        private final List<Entity> tracked = new ArrayList<>();
        private final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
        private Runnable afterTest = () -> {};

        private Scene(GameTestHelper helper) {
            this.helper = helper;
            this.level = helper.getLevel();
            helper.testInfo.addListener(this);
            BlockPos anchor = helper.absolutePos(BlockPos.ZERO);
            ChunkPos chunk = new ChunkPos(anchor);
            origin = new Vec3(chunk.getMinBlockX() + 3.5, anchor.getY() + 9, chunk.getMinBlockZ() + 8.5);
            area = new AABB(origin, origin).inflate(13, 8, 8);
            user = mob(EntityType.COW, origin);
            power = PowerClass.STAND.attachGet(user);
            var type = TheWorldOverHeavenAddon.TWOH.get();
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).status()
                    == StandPowerTransitions.Status.APPLIED && type.summon(user, power), "Could not summon TWOH fixture");
            stand = power.getSummonedStandEntity();
            helper.assertTrue(stand != null, "TWOH fixture has no summoned entity");
            tracked.add(stand);
            power.setStamina(power.getMaxStamina());
        }

        private <T extends Mob> T mob(EntityType<T> type, Vec3 position) {
            T mob = type.create(level);
            helper.assertTrue(mob != null, "Could not create " + type);
            mob.moveTo(position.x, position.y, position.z);
            mob.setNoGravity(true);
            mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
            mob.setHealth(100);
            helper.assertTrue(level.addFreshEntity(mob), "Could not add " + type);
            // Stand-Bearing Creatures installs its goals during EntityJoinLevelEvent.
            mob.removeFreeWill();
            tracked.add(mob);
            TwohTestIsolation.of(helper).guard(mob);
            return mob;
        }

        /** Somebody far away with a part of the Corpse more than the caster. */
        private Cow zeroer() {
            Cow zeroer = mob(EntityType.COW, origin.add(0, 40, 0));
            TwohMockPlayer.holdParts(zeroer, 1);
            return zeroer;
        }

        private void setBlock(BlockPos pos, Block block) {
            blocks.putIfAbsent(pos, level.getBlockState(pos));
            level.setBlockAndUpdate(pos, block.defaultBlockState());
        }

        private void aim(Vec3 point, ActionTarget target) {
            user.lookAt(Anchor.EYES, point);
            stand.lookAt(Anchor.EYES, point);
            LivingComponentAction.getComponent(user).entityAim.setTarget(target);
            LivingComponentAction.getComponent(stand).entityAim.setTarget(target);
        }

        private boolean tryPress(String name) {
            Ability ability = power.getAbility(name);
            if (!ability.isAbilityUnlocked(power) || !ability.checkConditions(power).isPositive()) {
                return false;
            }
            BufferingState buffering = BufferingState.clickOnly();
            AbilityInput.keyPress(USE_KEY, ability, user, null, InputMethod.CLICK, 0, buffering, ability.getAbilityId());
            AbilityInput.keyRelease(USE_KEY, user);
            return buffering.isActionSuccess;
        }

        private void press(String name) {
            helper.assertTrue(tryPress(name), "Fixture press was refused for " + name);
        }

        private void punchBlock(BlockPos pos) {
            aim(Vec3.atCenterOf(pos), new ActionTarget(pos, Direction.WEST));
            stand.setFinisherMeter(1);
            press("takedown");
            EntityActionInstance attack = stand.getCurStandAction();
            try {
                attack.setPhaseStart(ActionPhase.PERFORM);
                attack._tickAction();
            }
            finally {
                LivingComponentAction.getComponent(stand).setAction(null, SyncType.NO_SYNC);
            }
        }

        private void cleanUp() {
            afterTest.run();
            tracked.forEach(Entity::discard);
            blocks.forEach(level::setBlockAndUpdate);
        }

        @Override
        public void testStructureLoaded(GameTestInfo test) {}

        @Override
        public void testPassed(GameTestInfo test, GameTestRunner runner) {
            cleanUp();
        }

        @Override
        public void testFailed(GameTestInfo test, GameTestRunner runner) {
            cleanUp();
        }

        @Override
        public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) {}
    }
}
