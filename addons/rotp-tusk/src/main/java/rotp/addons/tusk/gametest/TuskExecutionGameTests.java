package rotp.addons.tusk.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.TuskConfig;
import rotp.addons.tusk.compat.TuskGoldenSpin;
import rotp.addons.tusk.compat.TuskSpinApi;
import rotp.addons.tusk.effect.InfiniteSpinEffect;
import rotp.addons.tusk.entity.NailEntity;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.addons.tusk.network.TuskExecutionVoicePayload;
import rotp.addons.tusk.util.ExecutionDeathLock;
import rotp.core.JojoModConfig;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandStatFormulas;

@GameTestHolder(TuskAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TuskExecutionGameTests {
    private static final String EXECUTION = "tusk_execution";
    private static final int TIMEOUT_TICKS = TuskFixture.TIMEOUT_TICKS + 70;
    private static final int BARRAGE = 1;
    private static final int HEAVY = 3;
    private static final int DRILL = 5;
    private static final int FINISHER = 6;
    private static final int SHOT_TICK = 54;
    private static final int SHOOTER_OFFSET = -7;
    private static final int TARGET_OFFSET = SHOOTER_OFFSET + 10;

    private TuskExecutionGameTests() {}

    @GameTest(template = "empty", batch = "tusk_b6_e1", timeoutTicks = TIMEOUT_TICKS)
    public static void executionNeedsAMountAndTheGoldenSpin(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskExecReqs");
            var stand = fixture.stand();
            assertRefusal(helper, fixture, "rotp_t.execution.needs_mount", 0);
            TuskSpinApi.reportGoldenSpin(fixture.owner, true, 1.0F);
            assertRefusal(helper, fixture, "rotp_t.execution.needs_mount", 800);

            mount(helper, fixture, fixture.feet);
            TuskSpinApi.reportGoldenSpin(fixture.owner, false, 0.5F);
            assertRefusal(helper, fixture, "rotp_t.execution.needs_full_spin", 400);
            TuskSpinApi.reportGoldenSpin(fixture.owner, true, 1.0F);
            helper.assertTrue(canClick(fixture), "A mounted ACT4 user with perfect Golden Spin could not start Execution");
            ModConfigSpec.IntValue cooldown = TuskConfig.SPEC.getValues().get(List.of("act4", "executionCooldownTicks"));
            int previousCooldown = cooldown.get();
            TuskAct4NailGameTests.onFinish(helper, () -> cooldown.set(previousCooldown));
            cooldown.set(40);
            TuskNailGameTests.click(fixture, EXECUTION);
            helper.assertTrue(stand.isExecuting() && stand.executionSpinEligible(),
                    "Normal CLICK did not start the mounted Execution and snapshot Golden Spin");
            helper.assertTrue(TuskAddon.state(fixture.owner).getCavalrySpin() == 0 && !TuskGoldenSpin.active(fixture.owner),
                    "Execution must spend the entire gauge on CLICK before the horse rears");
            helper.assertTrue(fixture.power().getAbilityCooldown(EXECUTION) == 40,
                    "Execution did not begin its configured 40-tick cooldown at CLICK");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_execution_busy", timeoutTicks = TIMEOUT_TICKS)
    public static void ridingANailExplainsExecutionRefusal(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskBusy");
            mount(helper, fixture, fixture.feet);
            var nail = new NailEntity(fixture.owner, fixture.level);
            nail.setInfiniteNail(true, true);
            nail.setExecutionNail(true, true);
            fixture.stand().attachNailCarrier(nail);
            TuskAct4NailGameTests.onFinish(helper, nail::discard);
            TuskSpinApi.reportGoldenSpin(fixture.owner, true, 1.0F);
            assertRefusal(helper, fixture, "rotp_t.execution.assault_busy", 800);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_execution_timeout", timeoutTicks = TIMEOUT_TICKS)
    public static void serverRecallsExecutionWithoutNailOrStandTicks(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskTimeout");
            var stand = fixture.stand();
            mount(helper, fixture, fixture.feet);
            TuskSpinApi.reportGoldenSpin(fixture.owner, true, 1.0F);
            helper.assertTrue(stand.beginExecution(), "Could not start Execution");
            var nail = new NailEntity(fixture.owner, fixture.level);
            nail.setInfiniteNail(true, true);
            nail.setExecutionNail(true, true);
            nail.setPos(fixture.feet.add(0, 2, 8));
            nail.tickCount = nail.ticksLifespan() - 2;
            helper.assertTrue(fixture.level.addFreshEntity(nail), "Could not spawn the late-flight nail");
            TuskAct4NailGameTests.onFinish(helper, nail::discard);
            stand.attachNailCarrier(nail);
            stand.setPos(nail.position());
            Consumer<EntityTickEvent.Pre> pause = event -> {
                if (event.getEntity() == stand || event.getEntity() == nail) {
                    event.setCanceled(true);
                }
            };
            NeoForge.EVENT_BUS.addListener(pause);
            TuskAct4NailGameTests.onFinish(helper, () -> NeoForge.EVENT_BUS.unregister(pause));
            helper.runAfterDelay(1, () -> helper.assertTrue(stand.carriesNail(nail), "The flight ended early"));
            helper.runAfterDelay(3, () -> {
                helper.assertTrue(nail.isRemoved() && !stand.isNailAssaultBusy() && stand.isCloseToUser()
                                && !stand.isBeingRetracted() && !TuskAddon.state(fixture.owner).isStandInNail(),
                        "Server time did not release the stalled projectile and return ACT4");
                TuskSpinApi.reportGoldenSpin(fixture.owner, true, 1.0F);
                helper.assertTrue(canClick(fixture), "Execution stayed blocked after the server recalled ACT4");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "tusk_b6_e2", timeoutTicks = TIMEOUT_TICKS)
    public static void executionNailCarriesTheStandToTheVictim(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskExecNail");
            var stand = fixture.stand();
            var target = executionZombie(fixture, 100);
            target.getAttribute(Attributes.ARMOR).setBaseValue(12);
            target.getAttribute(Attributes.ARMOR_TOUGHNESS).setBaseValue(2);
            var trace = new CombatTrace(helper, stand, target);
            float health = target.getHealth();
            startExecution(helper, fixture, target).thenWaitUntil(() -> {
                var nails = fixture.level.getEntities(TuskAddon.NAIL_ENTITY.get(), nail -> nail.getOwner() == fixture.owner);
                helper.assertTrue(nails.size() == 1, "Waiting for the live mounted projectile");
                var nail = nails.getFirst();
                TuskAct4NailGameTests.onFinish(helper, nail::discard);
                require(helper, nail.isExecutionNail() && nail.executionSpinEligible() && nail.isInfiniteNail()
                                && nail.isPointShot() && stand.carriesNail(nail) && !TuskGoldenSpin.active(fixture.owner),
                        "The live shot did not carry ACT4 and the original Golden Spin snapshot");
            }).thenWaitUntil(() -> {
                helper.assertTrue(ExecutionDeathLock.held(target), "The Execution nail has not reached the zombie");
            }).thenExecute(() -> {
                helper.assertTrue(trace.nailHits.size() == 1 && stand.distanceTo(target) < 2.5
                                && target.distanceTo(fixture.owner) > 8.0,
                        "The real nail hit did not deliver the stand to the target ten blocks ahead");
                var hit = trace.nailHits.getFirst();
                assertArmoredDamage(helper, target, hit, 1.0F);
                helper.assertTrue(near(health - target.getHealth(), hit.damage()) && !hasSpin(target),
                        "The initial nail's health delta differed from its damage or applied Infinite Spin early");
            }).thenWaitUntil(() -> {
                helper.assertTrue(trace.barrageHits().size() >= 2, "Waiting for two actual Execution Barrage hits");
            }).thenExecute(() -> {
                var barrage = trace.barrageHits();
                helper.assertTrue(stand.getExecutionCombatStage() == BARRAGE
                                && barrage.get(1).tick() - barrage.getFirst().tick() > 0
                                && barrage.get(1).tick() - barrage.getFirst().tick() < 10
                                && !StandEntity.isStandAttackInvulnerable(target),
                        "The Execution Barrage did not hit twice inside the usual hurt immunity window");
                for (var hit : barrage) {
                    var source = assertMappedHit(helper, trace, hit);
                    int count = source.jojo_ripples$barrageHitsCount();
                    helper.assertTrue(count > 0, "The native barrage hit has no swing count");
                    assertArmoredDamage(helper, target, hit, count * barrageDamage(stand) * damageMultiplier());
                }
                double total = trace.nailHits.getFirst().damage() + barrage.stream().mapToDouble(Hit::damage).sum();
                helper.assertTrue(near(health - target.getHealth(), total),
                        "The recorded projectile and repeated barrage damage did not match the actual health loss");
            }).thenSucceed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_b6_e3", timeoutTicks = TIMEOUT_TICKS)
    public static void victimCannotDieBeforeTheFinisher(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskExecSurvive");
            var stand = fixture.stand();
            float heavyDamage = StandStatFormulas.getHeavyAttackDamage(stand.getAttackDamage());
            // Budget for 117 barrage ticks, the nail, the heavy and one maximum-spin pulse.
            int swings = 6 * StandStatFormulas.getBarrageHitsPerSecond(stand.getAttackSpeed()) + 2;
            var target = executionZombie(fixture, 250 + (1 + swings * barrageDamage(stand) + heavyDamage) * damageMultiplier());
            target.getAttribute(Attributes.ARMOR).setBaseValue(12);
            target.getAttribute(Attributes.ARMOR_TOUGHNESS).setBaseValue(2);
            var trace = new CombatTrace(helper, stand, target);
            var spinAdded = spinApplications(helper, target);
            TuskAct4NailGameTests.onFinish(helper, () -> InfiniteSpinEffect.clear(target));

            startExecution(helper, fixture, target).thenWaitUntil(() -> {
                require(helper, target.isAlive() && !ExecutionDeathLock.pendingDeath(target),
                        "Execution queued or killed the survivor before its finisher");
                require(helper, spinAdded.isEmpty() || stand.getExecutionCombatStage() == FINISHER,
                        "Infinite Spin was applied before the finisher");
                helper.assertTrue(!spinAdded.isEmpty(), "Waiting for the survivor's finisher");
            }).thenExecute(() -> {
                helper.assertTrue(stand.getExecutionCombatStage() == FINISHER
                                && InfiniteSpinEffect.step(target) == 256 && target.hasEffect(TuskAddon.INFINITE_SPIN)
                                && InfiniteSpinEffect.isGolden(target)
                                && InfiniteSpinEffect.appliedBy(target, fixture.owner.getUUID()),
                        "The finisher did not apply an owned Golden Infinite Spin at step 256");
                var heavy = trace.hits.stream().filter(hit -> hit.stage() == HEAVY).toList();
                helper.assertTrue(heavy.size() == 1, "Expected exactly one pre-finisher heavy hit, saw " + heavy.size());
                assertArmoredDamage(helper, target, heavy.getFirst(), heavyDamage * damageMultiplier());
                assertMappedHit(helper, trace, heavy.getFirst());
            }).thenWaitUntil(() -> {
                helper.assertTrue(!ExecutionDeathLock.held(target), "Waiting for the finisher to release its victim");
            }).thenExecute(() -> {
                helper.assertTrue(spinAdded.size() == 1 && InfiniteSpinEffect.active(target),
                        "The finisher must install the spin exactly once");
            }).thenSucceed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_b6_e4", timeoutTicks = TIMEOUT_TICKS)
    public static void executionSendsItsVoiceTimeline(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskExecVoice");
            var stand = fixture.stand();
            var target = executionZombie(fixture, 100);
            var voices = new ArrayList<TuskExecutionVoicePayload>();
            startExecution(helper, fixture, target, () -> {
                collectVoices(fixture, voices);
                helper.assertTrue(voices.size() == 1, "The mounted intro did not send exactly one lesson to its user");
                assertVoice(helper, voices.getFirst(), fixture.owner, "johnny_lesson5", 83);
            }).thenWaitUntil(() -> {
                collectVoices(fixture, voices);
                require(helper, voices.size() == 1 || stand.getExecutionCombatStage() >= BARRAGE,
                        "The barrage voice reached the user's channel before the barrage");
                helper.assertTrue(voices.size() >= 2, "Waiting for the next Execution voice payload");
            }).thenExecute(() -> {
                helper.assertTrue(stand.getExecutionCombatStage() == BARRAGE && voices.size() == 2,
                        "The second voice must be sent at the start of the barrage");
                assertVoice(helper, voices.get(1), fixture.owner, "johnny_lesson5_ora", 241);
                helper.assertTrue(!voices.getFirst().playback().equals(voices.get(1).playback()),
                        "The two cues reused a playback identifier");
            }).thenIdle(6).thenExecute(() -> {
                collectVoices(fixture, voices);
                helper.assertTrue(voices.size() == 2, "The channel received duplicate Execution cues");
            }).thenSucceed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_execution_late_voice", timeoutTicks = TIMEOUT_TICKS)
    public static void executionBarrageReachesALateListenerAtTheCurrentTick(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var rider = TuskAct4NailGameTests.act4(helper, "TuskCueRider");
            var listener = new TuskFixture(helper, "TuskCueLate");
            var stand = rider.stand();
            listener.owner.setPos(rider.feet.add(0, 96, 0));
            var local = traceVoices(rider);
            var remote = traceVoices(listener);
            startExecution(helper, rider, executionZombie(rider, 100)).thenWaitUntil(() -> {
                helper.assertTrue(stand.getExecutionCombatStage() == BARRAGE, "Waiting for the mounted shot's barrage");
            }).thenExecute(() -> {
                helper.assertTrue(local.size() == 2, "The rider did not receive the intro and barrage");
                assertVoice(helper, local.get(1).voice(), rider.owner, "johnny_lesson5_ora", 241);
            }).thenIdle(25).thenExecute(() -> {
                // The intro has expired. Only the barrage should still be audible on approach.
                helper.assertTrue(remote.isEmpty(), "The listener received a cue outside hearing range");
                listener.owner.setPos(stand.position().add(0, 16, 0));
            }).thenIdle(11).thenExecute(() -> {
                helper.assertTrue(remote.size() == 1 && local.size() == 2,
                        "Expected exactly one late delivery across repeated range checks, got " + remote);
                var start = local.get(1);
                var delivery = remote.getFirst();
                var voice = delivery.voice();
                long elapsed = delivery.tick() - start.tick();
                helper.assertTrue(voice.playback().equals(start.voice().playback())
                                && voice.sound().equals(start.voice().sound()) && voice.duration() == start.voice().duration()
                                && voice.entityId() == stand.getId() && voice.speaker().equals(stand.getUUID())
                                && elapsed > 0 && elapsed < voice.duration() && voice.elapsed() == elapsed,
                        "Expected the active ACT4 barrage at tick " + elapsed + ", got " + voice);
            }).thenSucceed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_b6_e5", timeoutTicks = TIMEOUT_TICKS)
    public static void disablerEndsAnExecutionAndReleasesTheVictim(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskExecOther");
            var stand = fixture.stand();
            var victim = new TuskFixture(helper, "TuskExecShield");
            var target = victim.owner;
            var caster = new TuskFixture(helper, "TuskExecDisable");
            var server = fixture.level.getServer();
            boolean previousPvp = server.isPvpAllowed();
            server.setPvpAllowed(true);
            TuskAct4NailGameTests.onFinish(helper, () -> server.setPvpAllowed(previousPvp));
            target.setPos(fixture.feet.add(0, 0, TARGET_OFFSET));
            caster.owner.setPos(fixture.feet.add(-4, 0, 0));
            target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(400);
            target.setHealth(target.getMaxHealth());
            var raisedShieldHits = new ArrayList<Integer>();
            Consumer<LivingDamageEvent.Post> damage = event -> {
                if (event.getEntity() == target && event.getSource().getDirectEntity() == stand
                        && event.getNewDamage() > 0 && target.isUsingItem() && target.getUseItem().is(Items.SHIELD)) {
                    raisedShieldHits.add(stand.getExecutionCombatStage());
                }
            };
            NeoForge.EVENT_BUS.addListener(LivingDamageEvent.Post.class, damage);
            TuskAct4NailGameTests.onFinish(helper, () -> NeoForge.EVENT_BUS.unregister(damage));

            // The mock player joins with 60 ticks of ordinary spawn protection.
            helper.runAfterDelay(10, () -> startExecution(helper, fixture, target).thenWaitUntil(() -> {
                helper.assertTrue(ExecutionDeathLock.held(target), "Waiting for a live death lock");
            }).thenExecute(() -> {
                target.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD));
                target.startUsingItem(InteractionHand.OFF_HAND);
            }).thenWaitUntil(() -> {
                require(helper, target.isUsingItem() && !target.getCooldowns().isOnCooldown(Items.SHIELD),
                        "An Execution hit lowered the shield or put it on cooldown");
                if (stand.getExecutionCombatStage() != DRILL) {
                    // A freshly raised shield lets the hit land, which is when the core can disable it.
                    target.stopUsingItem();
                    target.startUsingItem(InteractionHand.OFF_HAND);
                    helper.assertTrue(false, "Waiting for the heavy hit before the finisher");
                }
            }).thenExecute(() -> {
                helper.assertTrue(raisedShieldHits.contains(BARRAGE) && raisedShieldHits.contains(HEAVY),
                        "Both mapped attacks must hurt a player using a shield, observed stages " + raisedShieldHits);
                helper.assertTrue(ExecutionDeathLock.held(target) && stand.isNailAssaultBusy(),
                        "Setup: the execution had already released its victim");
                target.stopUsingItem();
                target.getAttribute(Attributes.MAX_ABSORPTION).setBaseValue(8);
                target.setAbsorptionAmount(8);
                target.invulnerableTime = 0;
                target.hurt(target.damageSources().genericKill(), target.getHealth() + 1.0F);
                helper.assertTrue(target.isAlive() && !ExecutionDeathLock.pendingDeath(target),
                        "A hit that golden hearts made survivable was held as a death");
                target.invulnerableTime = 0;
                target.hurt(target.damageSources().genericKill(), target.getHealth() + 1.0F);
                helper.assertTrue(target.isAlive() && ExecutionDeathLock.pendingDeath(target),
                        "Setup: lethal damage did not defer while the execution held the victim");
                caster.owner.setPos(stand.position().add(3, 0, 0));
                NeoForge.EVENT_BUS.post(new StandNullificationEvent.Others(caster.owner, fixture.level,
                        caster.owner.position(), 8, TuskAddon.id("gametest_disabler")));
                helper.assertTrue(!stand.isNailAssaultBusy() && !stand.isExecuting() && !ExecutionDeathLock.held(target)
                                && !ExecutionDeathLock.pendingDeath(target) && !target.isAlive() && !hasSpin(target),
                        "Another player's Disabler did not end Execution and resolve the victim's queued death");
            }).thenSucceed());
        });
    }

    @GameTest(template = "empty", batch = "tusk_b6_e6", timeoutTicks = TIMEOUT_TICKS)
    public static void lethalHeavyHitLeavesNoSpin(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskExecLethal");
            var stand = fixture.stand();
            var target = executionZombie(fixture, 4.0F);
            var spinAdded = spinApplications(helper, target);
            var lethalHeavy = new ArrayList<DamageSource>();
            var deaths = new ArrayList<DamageSource>();
            Consumer<LivingDamageEvent.Pre> heavy = event -> {
                if (event.getEntity() == target && event.getSource().getDirectEntity() == stand
                        && stand.getExecutionCombatStage() == HEAVY && event.getNewDamage() >= target.getHealth()) {
                    lethalHeavy.add(event.getSource());
                }
            };
            Consumer<LivingDeathEvent> death = event -> {
                if (event.getEntity() == target) {
                    deaths.add(event.getSource());
                }
            };
            NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, LivingDamageEvent.Pre.class, heavy);
            NeoForge.EVENT_BUS.addListener(LivingDeathEvent.class, death);
            TuskAct4NailGameTests.onFinish(helper, () -> {
                NeoForge.EVENT_BUS.unregister(heavy);
                NeoForge.EVENT_BUS.unregister(death);
            });
            long[] finisherTick = {-1};

            startExecution(helper, fixture, target).thenWaitUntil(() -> {
                require(helper, target.isAlive(), "The four-health target died before the finisher");
                require(helper, !hasSpin(target) && spinAdded.isEmpty(), "The four-health target received spin before the finisher");
                helper.assertTrue(stand.getExecutionCombatStage() == FINISHER, "Waiting for the lethal Execution's finisher");
            }).thenExecute(() -> {
                helper.assertTrue(lethalHeavy.size() == 1 && ExecutionDeathLock.held(target)
                                && ExecutionDeathLock.pendingDeath(target) && deaths.isEmpty(),
                        "The heavy hit did not queue lethal damage or the lock released it before the finisher");
                finisherTick[0] = helper.getTick();
            }).thenWaitUntil(() -> {
                require(helper, !hasSpin(target) && spinAdded.isEmpty(), "A victim with queued death received Infinite Spin");
                require(helper, target.isAlive() == ExecutionDeathLock.held(target),
                        "The victim did not survive while held or stayed alive after release");
                helper.assertTrue(!target.isAlive(), "Waiting for the finisher to resolve the queued death");
            }).thenExecute(() -> {
                helper.assertTrue(deaths.size() == 1 && deaths.getFirst() == lethalHeavy.getFirst()
                                && helper.getTick() <= finisherTick[0] + 20,
                        "The finisher did not resolve the heavy hit's queued death within 20 ticks");
                helper.assertTrue(!ExecutionDeathLock.pendingDeath(target) && !hasSpin(target) && spinAdded.isEmpty()
                                && !InfiniteSpinEffect.hasSavedState(fixture.level.getServer(), target.getUUID()),
                        "The lethal Execution retained its lock or installed an effect or saved spin state");
            }).thenSucceed();
        });
    }

    // The shot still homes with the Golden Spin spent at the start of the windup.
    @GameTest(template = "empty", batch = "tusk_b6_e7", timeoutTicks = TIMEOUT_TICKS)
    public static void executionNailHomesWithTheGoldenSpinItStartedWith(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskExecHoming");
            var target = fixture.spawnStillZombie(fixture.feet.add(4, 0, TARGET_OFFSET + 4));
            target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
            target.setHealth(target.getMaxHealth());
            startExecution(helper, fixture, target).thenWaitUntil(() -> {
                var nails = fixture.level.getEntities(TuskAddon.NAIL_ENTITY.get(), nail -> nail.getOwner() == fixture.owner);
                helper.assertTrue(nails.size() == 1, "Waiting for the live mounted projectile");
                var nail = nails.getFirst();
                TuskAct4NailGameTests.onFinish(helper, nail::discard);
                require(helper, !TuskGoldenSpin.active(fixture.owner) && nail.getHomingTargetId() == target.getId(),
                        "The Execution shot did not home on the target off its line after the live Golden Spin ended: "
                                + "homing id " + nail.getHomingTargetId() + ", target " + target.getId());
            }).thenWaitUntil(() -> {
                helper.assertTrue(ExecutionDeathLock.held(target), "The homing Execution nail has not reached the zombie");
            }).thenSucceed();
        });
    }

    // TUSK-5-V-1: the victim hangs in the air for about 170 ticks, and a logout, a shutdown or a crash in that time
    // saves whatever the hold changed on it.
    @GameTest(template = "empty", batch = "tusk_b6_e8", timeoutTicks = TIMEOUT_TICKS)
    public static void hangingVictimIsSavedWithItsGravityAndGetsItBackAtTheEnd(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskExecHover");
            var stand = fixture.stand();
            var target = executionZombie(fixture, 1000.0F);
            target.setNoGravity(false);
            TuskNailGameTests.stoneFloor(fixture, 0, 0, TARGET_OFFSET, TARGET_OFFSET);
            double standing = target.getGravity();
            helper.assertTrue(standing > 0.0 && !target.isNoGravity(), "Setup: the victim already floats");

            startExecution(helper, fixture, target).thenWaitUntil(() -> {
                helper.assertTrue(ExecutionDeathLock.held(target) && stand.getExecutionCombatStage() >= BARRAGE,
                        "Waiting for the Execution to hold the victim in the air");
            }).thenExecute(() -> {
                require(helper, target.getGravity() == 0.0,
                        "The held victim still has gravity " + target.getGravity());
                CompoundTag saved = new CompoundTag();
                helper.assertTrue(target.save(saved), "The hanging victim could not be saved");
                helper.assertTrue(!saved.getBoolean("NoGravity"),
                        "The hanging victim was saved with NoGravity, so it would float after a reload");
                Entity back = EntityType.loadEntityRecursive(saved, fixture.level, entity -> entity);
                helper.assertTrue(back != null && !back.isNoGravity() && back.getGravity() == standing,
                        "A victim saved while hanging came back without its gravity: " + back);
            }).thenWaitUntil(() -> {
                helper.assertTrue(!ExecutionDeathLock.held(target), "Waiting for the finisher to release its victim");
            }).thenExecute(() -> {
                helper.assertTrue(!target.isNoGravity() && target.getGravity() == standing,
                        "The Execution did not give its victim the gravity back, now " + target.getGravity());
            }).thenSucceed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_b6_e9", timeoutTicks = TIMEOUT_TICKS)
    public static void victimWhoLogsOutWhileHeldComesBackWithItsGravity(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskExecLogout");
            var stand = fixture.stand();
            var victim = new TuskFixture(helper, "TuskExecLeaver");
            var target = victim.owner;
            var server = fixture.level.getServer();
            boolean previousPvp = server.isPvpAllowed();
            server.setPvpAllowed(true);
            TuskAct4NailGameTests.onFinish(helper, () -> server.setPvpAllowed(previousPvp));
            target.setPos(fixture.feet.add(0, 0, TARGET_OFFSET));
            target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(400);
            target.setHealth(target.getMaxHealth());
            target.setNoGravity(false);
            GameProfile profile = target.getGameProfile();
            var back = new ServerPlayer[1];

            // The mock player joins with 60 ticks of ordinary spawn protection.
            helper.runAfterDelay(10, () -> startExecution(helper, fixture, target).thenWaitUntil(() -> {
                helper.assertTrue(ExecutionDeathLock.held(target) && stand.getExecutionCombatStage() >= BARRAGE,
                        "Waiting for the Execution to hold the victim in the air");
            }).thenExecute(() -> {
                require(helper, target.getGravity() == 0.0, "The held victim still has gravity " + target.getGravity());
                victim.close();
                helper.assertTrue(target.isRemoved(), "Setup: the held victim did not leave the server");
                back[0] = logIn(fixture, profile);
                TuskAct4NailGameTests.onFinish(helper,
                        () -> back[0].connection.disconnect(Component.literal("Tusk GameTest complete")));
                helper.assertTrue(back[0] != target && !back[0].isNoGravity() && back[0].getGravity() > 0.0,
                        "A victim who logged out while the Execution held it came back floating, NoGravity="
                                + back[0].isNoGravity());
            }).thenIdle(3).thenExecute(() -> {
                helper.assertTrue(!stand.isNailAssaultBusy() && !stand.isExecuting() && !ExecutionDeathLock.held(target)
                                && !ExecutionDeathLock.held(back[0]),
                        "The Execution did not end when its victim left the server");
            }).thenSucceed());
        });
    }

    private static ServerPlayer logIn(TuskFixture fixture, GameProfile profile) {
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        var server = fixture.level.getServer();
        var player = new ServerPlayer(server, fixture.level, profile, cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        return player;
    }

    private static boolean canClick(TuskFixture fixture) {
        var resolved = TuskNailGameTests.resolved(fixture, EXECUTION);
        return resolved != null && AbilityInput.withConditionCheck(resolved, fixture.owner, InputMethod.CLICK);
    }

    private static void assertRefusal(GameTestHelper helper, TuskFixture fixture, String key, int amount) {
        helper.assertTrue(!canClick(fixture) && !fixture.stand().beginExecution(),
                "Execution ignored a missing requirement: " + key);
        helper.assertTrue(TuskAddon.state(fixture.owner).getCavalrySpin() == amount
                        && fixture.power().getAbilityCooldown(EXECUTION) == 0,
                "Refused Execution changed the gauge or took a cooldown");
        List<String> warnings = new ArrayList<>();
        fixture.channel.flushOutbound();
        for (Object message = fixture.channel.readOutbound(); message != null; message = fixture.channel.readOutbound()) {
            if (message instanceof ClientboundSystemChatPacket packet && packet.overlay()
                    && packet.content().getContents() instanceof TranslatableContents text
                    && text.getKey().startsWith("rotp_t.execution.")) {
                warnings.add(text.getKey());
            }
        }
        helper.assertTrue(warnings.equals(List.of(key)), "Expected one action bar warning " + key + ", got " + warnings);
    }

    static Zombie executionZombie(TuskFixture fixture, float health) {
        var zombie = fixture.spawnStillZombie(fixture.feet.add(0, 0, TARGET_OFFSET));
        zombie.getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
        zombie.setHealth(zombie.getMaxHealth());
        return zombie;
    }

    private static void mount(GameTestHelper helper, TuskFixture fixture, Vec3 at) {
        var horse = EntityType.HORSE.create(fixture.level);
        helper.assertTrue(horse != null, "Could not create the Execution test horse");
        horse.setNoAi(true);
        horse.setNoGravity(true);
        horse.setTamed(true);
        horse.moveTo(at.x, at.y, at.z, 0, 0);
        TuskAct4NailGameTests.onFinish(helper, horse::discard);
        helper.assertTrue(fixture.level.addFreshEntity(horse) && fixture.owner.startRiding(horse, true),
                "Could not mount the mock player");
    }

    static GameTestSequence startExecution(GameTestHelper helper, TuskFixture fixture, LivingEntity target) {
        return startExecution(helper, fixture, target, () -> {});
    }

    private static GameTestSequence startExecution(GameTestHelper helper, TuskFixture fixture, LivingEntity target,
                                                   Runnable onClick) {
        Vec3 offset = new Vec3(0, 0, SHOOTER_OFFSET);
        fixture.owner.setPos(fixture.feet.add(offset));
        fixture.stand().setPos(fixture.stand().position().add(offset));
        mount(helper, fixture, fixture.owner.position());
        aimForMountedShot(fixture, target);
        TuskSpinApi.reportGoldenSpin(fixture.owner, true, 1.0F);
        TuskNailGameTests.click(fixture, EXECUTION);
        onClick.run();
        long fireTick = helper.getTick() + SHOT_TICK;
        return helper.startSequence().thenWaitUntil(() -> {
            // Re-aim while the rider settles onto the horse, before the real shot leaves the hand.
            aimForMountedShot(fixture, target);
            helper.assertTrue(helper.getTick() >= fireTick - 2, "Waiting for the mounted windup");
        });
    }

    private static void aimForMountedShot(TuskFixture fixture, LivingEntity target) {
        // The donor's virtual viewpoint at the release cue is 1.46 blocks above the rider's eye
        // and 0.65 blocks ahead. Aim down from there at the target standing ten blocks ahead.
        Vec3 aim = target.getBoundingBox().getCenter().subtract(fixture.owner.getEyePosition().add(0, 1.46, 0.65));
        fixture.owner.setXRot((float) Math.toDegrees(-Math.atan2(aim.y, aim.horizontalDistance())));
    }

    private record VoiceDelivery(long tick, TuskExecutionVoicePayload voice) {}

    private static List<VoiceDelivery> traceVoices(TuskFixture fixture) {
        var deliveries = new ArrayList<VoiceDelivery>();
        // Timestamp the actual writes. The next GameTest tick may see a different game time.
        fixture.channel.pipeline().addFirst(new ChannelOutboundHandlerAdapter() {
            @Override
            public void write(ChannelHandlerContext context, Object message, ChannelPromise promise) throws Exception {
                if (message instanceof ClientboundCustomPayloadPacket packet
                        && packet.payload() instanceof TuskExecutionVoicePayload voice) {
                    deliveries.add(new VoiceDelivery(fixture.level.getGameTime(), voice));
                }
                super.write(context, message, promise);
            }
        });
        return deliveries;
    }

    private static void collectVoices(TuskFixture fixture, List<TuskExecutionVoicePayload> voices) {
        fixture.channel.flushOutbound();
        for (Object message = fixture.channel.readOutbound(); message != null; message = fixture.channel.readOutbound()) {
            if (message instanceof ClientboundCustomPayloadPacket packet
                    && packet.payload() instanceof TuskExecutionVoicePayload voice) {
                voices.add(voice);
            }
        }
    }

    private static void assertVoice(GameTestHelper helper, TuskExecutionVoicePayload voice, LivingEntity speaker,
                                    String sound, int duration) {
        helper.assertTrue(voice.sound().equals(TuskAddon.id(sound)) && voice.duration() == duration && voice.elapsed() == 0
                        && voice.entityId() == speaker.getId() && voice.speaker().equals(speaker.getUUID())
                        && voice.source() == SoundSource.VOICE && voice.position().distanceTo(speaker.position()) < 0.5
                        && near(voice.volume(), 1) && near(voice.pitch(), 1),
                "Unexpected payload for " + sound + ": " + voice);
    }

    private static List<Long> spinApplications(GameTestHelper helper, LivingEntity target) {
        var added = new ArrayList<Long>();
        Consumer<MobEffectEvent.Applicable> listener = event -> {
            if (event.getEntity() == target && event.getEffectInstance().getEffect().is(TuskAddon.INFINITE_SPIN.getKey())) {
                added.add(helper.getLevel().getGameTime());
            }
        };
        NeoForge.EVENT_BUS.addListener(MobEffectEvent.Applicable.class, listener);
        TuskAct4NailGameTests.onFinish(helper, () -> NeoForge.EVENT_BUS.unregister(listener));
        return added;
    }

    private static boolean hasSpin(LivingEntity target) {
        return InfiniteSpinEffect.active(target) || target.hasEffect(TuskAddon.INFINITE_SPIN);
    }

    static float damageMultiplier() {
        return JojoModConfig.getCommonConfigInstance(false).standDamageMultiplier.get().floatValue();
    }

    static float barrageDamage(TuskEntity stand) {
        return StandStatFormulas.getBarrageHitDamage(stand.getAttackDamage(), stand.getPrecision());
    }

    private static void assertArmoredDamage(GameTestHelper helper, LivingEntity target, Hit hit, float damage) {
        float armored = CombatRules.getDamageAfterAbsorb(target, damage, hit.source(), hit.armor(), hit.toughness());
        helper.assertTrue(armored < damage - 0.01F && near(hit.damage(), armored),
                "Stage " + hit.stage() + " damage through armor was " + hit.damage() + ", expected " + armored);
    }

    private static DamageSourceModified assertMappedHit(GameTestHelper helper, CombatTrace trace, Hit hit) {
        helper.assertTrue(hit.source() instanceof DamageSourceModified, "The Execution hit lacks native source settings");
        var source = (DamageSourceModified) hit.source();
        var pushes = trace.pushes.stream().filter(push -> push.source() == hit.source()).toList();
        helper.assertTrue(source.jojo_ripples$standInvulTicks() == 0 && near(source.jojo_ripples$knockbackMultiplier(), 0)
                        && near(source.jojo_ripples$addKnockback(), 0) && !pushes.isEmpty()
                        && pushes.stream().allMatch(push -> near(push.strength(), 0)),
                "Stage " + hit.stage() + " did not suppress native knockback and Stand immunity: " + pushes);
        return source;
    }

    private static boolean near(double actual, double expected) {
        return Math.abs(actual - expected) <= 0.01;
    }

    private static void require(GameTestHelper helper, boolean condition, String message) {
        if (!condition) {
            var failure = new GameTestAssertException(message);
            helper.testInfo.fail(failure);
            throw failure;
        }
    }

    record Hit(DamageSource source, long tick, int stage, float damage, int armor, float toughness) {}

    private record Push(DamageSource source, float strength) {}

    static final class CombatTrace {
        private final List<Hit> hits = new ArrayList<>();
        final List<Hit> nailHits = new ArrayList<>();
        private final List<Push> pushes = new ArrayList<>();

        CombatTrace(GameTestHelper helper, TuskEntity stand, LivingEntity target) {
            Consumer<LivingDamageEvent.Post> damage = event -> {
                if (event.getEntity() == target && event.getNewDamage() > 0
                        && (event.getSource().getDirectEntity() == stand
                            || event.getSource().getDirectEntity() instanceof NailEntity nail && nail.isExecutionNail()
                                && nail.getOwner() == stand.getUser())) {
                    var hit = new Hit(event.getSource(), helper.getLevel().getGameTime(), stand.getExecutionCombatStage(),
                            event.getNewDamage(), target.getArmorValue(), (float) target.getAttributeValue(Attributes.ARMOR_TOUGHNESS));
                    (event.getSource().getDirectEntity() == stand ? hits : nailHits).add(hit);
                }
            };
            Consumer<LivingKnockBackEvent> knockback = event -> {
                if (event.getEntity() == target) {
                    var source = DamageSourceModified.currentKnockbackSource(target);
                    if (source != null && source.getDirectEntity() == stand) {
                        pushes.add(new Push(source, event.getStrength()));
                    }
                }
            };
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, LivingDamageEvent.Post.class, damage);
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, LivingKnockBackEvent.class, knockback);
            TuskAct4NailGameTests.onFinish(helper, () -> {
                NeoForge.EVENT_BUS.unregister(damage);
                NeoForge.EVENT_BUS.unregister(knockback);
            });
        }

        List<Hit> barrageHits() {
            return hits.stream().filter(hit -> hit.stage() == BARRAGE).toList();
        }
    }
}
