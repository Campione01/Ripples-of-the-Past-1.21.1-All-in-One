package rotp.addons.tusk.gametest;

import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.monster.Zombie;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.ability.TuskAdvanceAbility;
import rotp.addons.tusk.effect.InfiniteSpinEffect;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.core.api.history.HistoryParticipant;
import rotp.core.api.history.HistoryParticipants;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.init.ModEntityAttributes;

@GameTestHolder(TuskAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TuskRewindGameTests {
    private static final int ADVANCE_APPROACH = 4;

    private TuskRewindGameTests() {}

    @GameTest(template = "empty", batch = "tusk_b7_r1", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void rewindRestoresTheActAndCooldowns(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = new TuskFixture(helper, "TuskRewindAct");
            fixture.giveTusk(1);
            var state = TuskAddon.state(fixture.owner);
            helper.assertTrue(state.selectAct(TuskAddon.ACT_2), "Could not mark ACT2");
            assertAct2Strength(helper, fixture.owner);
            state.setNailCooldown(0, 120);
            state.setNailCooldown(4, 240);
            var scene = new RewindScene(helper, fixture, "gametest_rewind_act");
            int[] cooldownsAtMark = new int[2];
            // The tick's mark is taken before the safe point drains its queue.
            helper.assertTrue(WorldHistory.runAtSafePoint(scene.server, () -> {
                cooldownsAtMark[0] = state.getNailCooldown(0);
                cooldownsAtMark[1] = state.getNailCooldown(4);
            }), "Could not queue the cooldown read at the mark");

            helper.runAfterDelay(1, () -> {
                helper.assertTrue(cooldownsAtMark[0] > 0 && cooldownsAtMark[1] > 0,
                        "The mark must have two running nail cooldowns");
                helper.assertTrue(!state.evolution().hasUnlock(TuskAddon.ACT_4), "ACT4 must unlock after the mark");
                fixture.power().setResolveLevel(3);
                fixture.restoreUnlocksThrough(TuskAddon.ACT_4);
                helper.assertTrue(state.selectAct(TuskAddon.ACT_4) && state.getAct() == TuskAddon.ACT_4,
                        "Could not change to ACT4 after the mark");
                helper.assertTrue(fixture.owner.getAttributeValue(ModEntityAttributes.STAND_STRENGTH) == 18.0,
                        "Changing to ACT4 must also change stand strength");
                state.clearNailCooldowns();
                state.setNailCooldown(4, 80);
                state.setNailCooldown(7, 99);

                scene.rewind(() -> {
                    var restored = TuskAddon.state(fixture.owner);
                    helper.assertTrue(restored.getAct() == TuskAddon.ACT_2, "The restored player must have ACT2");
                    helper.assertTrue(restored.evolution().hasUnlock(TuskAddon.ACT_4),
                            "Rewinding to a mark before ACT4 was earned revoked its evolution unlock");
                    helper.assertTrue(restored.getNailCooldown(0) == cooldownsAtMark[0]
                                    && restored.getNailCooldownLength(0) == 120
                                    && restored.getNailCooldown(4) == cooldownsAtMark[1]
                                    && restored.getNailCooldownLength(4) == 240
                                    && restored.getNailCooldown(7) == 0,
                            "The restored nail cooldowns and lengths must match the mark");
                    assertAct2Strength(helper, fixture.owner);
                });
            });
        });
    }

    @GameTest(template = "empty", batch = "tusk_b7_r2", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void rewindCancelsARunningAssault(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskRewindRush");
            var stand = fixture.stand();
            var scene = new RewindScene(helper, fixture, "gametest_rewind_advance");
            ResourceLocation observerId = TuskAddon.id("gametest_advance_restore_observer");
            boolean[] cancelledBeforeTeardown = {false};
            // Participants run in registration order, before the core calls back the player's stand.
            HistoryParticipants.register(new HistoryParticipant() {
                @Override
                public ResourceLocation id() {
                    return observerId;
                }

                @Override
                @Nullable
                public Runnable restore(MinecraftServer server, HistorySession session, @Nullable CompoundTag marked,
                                        RewindRequest request) {
                    if (session == scene.session) {
                        cancelledBeforeTeardown[0] = fixture.level.getEntity(stand.getUUID()) == stand
                                && !stand.isRemoved() && !stand.isNailAssaultBusy();
                    }
                    return null;
                }
            });
            TuskAct4NailGameTests.onFinish(helper, () -> HistoryParticipants.unregister(observerId));

            helper.runAfterDelay(1, () -> {
                fixture.click(TuskAdvanceAbility.NAME);
                helper.startSequence().thenWaitUntil(() -> {
                    helper.assertTrue(stand.getNailPhase() == ADVANCE_APPROACH,
                            "The real Advance input must start the approach");
                }).thenExecute(() -> scene.rewind(() -> {
                    helper.assertTrue(cancelledBeforeTeardown[0],
                            "Tusk must cancel the running Advance before the core calls back the original stand");
                    var found = fixture.power().getSummonedStandEntity();
                    helper.assertTrue(!(found instanceof TuskEntity restored) || !restored.isNailAssaultBusy(),
                            "The restored player must have no running Tusk assault");
                }));
            });
        });
    }

    @GameTest(template = "empty", batch = "tusk_b7_r3", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void rewindKeepsOrRemovesInfiniteSpinAsMarked(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = new TuskFixture(helper, "TuskRewindSpin");
            Zombie spinningAtMark = fixture.spawnStillZombie(fixture.feet.add(2, 0, 1));
            Zombie clearAtMark = fixture.spawnStillZombie(fixture.feet.add(1, 0, 2));
            UUID spinningId = spinningAtMark.getUUID();
            UUID clearId = clearAtMark.getUUID();
            UUID ownerId = fixture.owner.getUUID();
            MinecraftServer server = fixture.level.getServer();
            TuskAct4NailGameTests.onFinish(helper, () -> {
                clearSpinVictim(fixture, spinningAtMark);
                clearSpinVictim(fixture, clearAtMark);
            });

            InfiniteSpinEffect.apply(spinningAtMark, fixture.owner, true);
            assertSpin(helper, server, spinningAtMark, true);
            assertSpin(helper, server, clearAtMark, false);
            var scene = new RewindScene(helper, fixture, "gametest_rewind_infinite_spin");

            helper.runAfterDelay(1, () -> {
                helper.assertTrue(InfiniteSpinEffect.clear(spinningAtMark), "Could not clear the marked Infinite Spin");
                InfiniteSpinEffect.apply(clearAtMark, fixture.owner, true);
                assertSpin(helper, server, spinningAtMark, false);
                assertSpin(helper, server, clearAtMark, true);

                scene.rewind(() -> {
                    Zombie spinning = findVictim(helper, fixture, spinningId);
                    Zombie clear = findVictim(helper, fixture, clearId);
                    assertSpin(helper, server, spinning, true);
                    helper.assertTrue(InfiniteSpinEffect.appliedBy(spinning, ownerId),
                            "The restored Infinite Spin must keep its caster");
                    assertSpin(helper, server, clear, false);
                });
            });
        });
    }

    private static void assertAct2Strength(GameTestHelper helper, ServerPlayer player) {
        var attribute = player.getAttribute(ModEntityAttributes.STAND_STRENGTH);
        var modifier = attribute.getModifier(TuskAddon.id("act_stats"));
        helper.assertTrue(modifier != null && modifier.amount() == -13.0 && attribute.getValue() == 5.0,
                "ACT2 must have its -13 stand strength modifier and an effective value of 5");
    }

    private static void assertSpin(GameTestHelper helper, MinecraftServer server, Zombie victim, boolean expected) {
        // Reading active state can repopulate the saved entry from the entity's persistent data.
        helper.assertTrue(InfiniteSpinEffect.hasSavedState(server, victim.getUUID()) == expected,
                "Saved Infinite Spin must be " + expected + " for " + victim.getUUID());
        helper.assertTrue(InfiniteSpinEffect.active(victim) == expected
                        && victim.hasEffect(TuskAddon.INFINITE_SPIN) == expected,
                "Active Infinite Spin and its effect must both be " + expected + " for " + victim.getUUID());
    }

    private static Zombie findVictim(GameTestHelper helper, TuskFixture fixture, UUID uuid) {
        var entity = fixture.level.getEntity(uuid);
        helper.assertTrue(entity instanceof Zombie && entity.isAlive(), "The rewound victim must be alive: " + uuid);
        return (Zombie) entity;
    }

    private static void clearSpinVictim(TuskFixture fixture, Zombie original) {
        if (fixture.level.getEntity(original.getUUID()) instanceof Zombie current) {
            InfiniteSpinEffect.clear(current);
            current.discard();
        } else {
            InfiniteSpinEffect.clear(original);
        }
    }

    private static final class RewindScene {
        private final GameTestHelper helper;
        private final TuskFixture fixture;
        private final MinecraftServer server;
        private final WholeWorldSession session;

        private RewindScene(GameTestHelper helper, TuskFixture fixture, String source) {
            this.helper = helper;
            this.fixture = fixture;
            server = fixture.level.getServer();
            var opened = WorldHistory.openWholeWorld(server, WholeWorldRequest.of(TuskAddon.id(source), null));
            helper.assertTrue(opened.opened(), "Could not open the whole-world history: " + opened.refusal());
            session = opened.session();
            TuskAct4NailGameTests.onFinish(helper, session::close);
        }

        private void rewind(Runnable verifyRestoredState) {
            ServerPlayer before = fixture.owner;
            UUID ownerId = before.getUUID();
            RuntimeException[] failure = new RuntimeException[1];
            boolean[] verified = {false};
            boolean queued = WorldHistory.runAtSafePoint(server, () -> {
                try {
                    var rewind = session.prepareRewind(RewindRequest.EVERYTHING);
                    helper.assertTrue(rewind.ready(), "The rewind was refused: " + rewind.refusal());
                    helper.assertTrue(rewind.run(), "The rewind failed and was taken back");
                    ServerPlayer restored = server.getPlayerList().getPlayer(ownerId);
                    helper.assertTrue(restored != null && restored != before && restored.connection.player == restored,
                            "The player list and connection must hold the new player for the original UUID");
                    fixture.owner = restored;
                    // Read the restored state before the next player tick can change it.
                    verifyRestoredState.run();
                    verified[0] = true;
                } catch (RuntimeException exception) {
                    failure[0] = exception;
                } finally {
                    // Even a failed transaction may have replaced the player during its rollback.
                    ServerPlayer online = server.getPlayerList().getPlayer(ownerId);
                    if (online != null) {
                        fixture.owner = online;
                    }
                }
            });
            helper.assertTrue(queued, "Could not queue the rewind at the safe point");
            helper.runAfterDelay(1, () -> {
                if (failure[0] != null) {
                    throw failure[0];
                }
                helper.assertTrue(verified[0], "The queued rewind did not finish at the previous safe point");
                helper.succeed();
            });
        }
    }
}
