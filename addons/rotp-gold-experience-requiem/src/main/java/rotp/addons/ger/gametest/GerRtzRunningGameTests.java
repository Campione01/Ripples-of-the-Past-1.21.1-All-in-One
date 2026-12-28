package rotp.addons.ger.gametest;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.handling.ServerPayloadContext;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.ability.GerReturnToZeroAbility;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Actor;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Client;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Sequence;
import rotp.addons.ger.network.GerRtzPayloads.RunningPayload;
import rotp.addons.ger.state.GerRtzRewindService;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.stand.ZeroingStartEvent;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.core.JojoRegistries;
import rotp.core.gametest.GameTestClientPackets;
import rotp.core.network.c2s.ClAbilityInputPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputKey;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.InputKeyId;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.entity_puppetcontrol.StandManualInput;
import rotp.core.subsystems.entity_puppetcontrol.StandManualInput.VariationKeyPacket;

import static rotp.addons.ger.gametest.GerRtzTimeStatesGameTests.pressReturnToZero;
import static rotp.addons.ger.gametest.GerRtzTimeStatesGameTests.releaseReturnToZero;

@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerRtzRunningGameTests {
    private static final int TIMEOUT = GerMeleeGameTestScene.WAIT_TEST_TICKS + 200;
    private static final int LIFETIME = GerReturnToZeroAbility.DURATION_TICKS;
    private static final int OUTSIDE = 16 * (GerReturnToZeroAbility.CHUNK_RADIUS + 1);
    private static final String RTZ = GoldExperienceRequiemAddon.GER_RETURN_TO_ZERO_NAME;

    private GerRtzRunningGameTests() {}

    private abstract static class Running extends Sequence {
        Actor owner;
        GerRtzUses uses;
        long end;
        int since;
        int starts;
        int applied;
        int zeroes;

        Running(GameTestHelper helper, String id) {
            super(helper, "rtz/" + id, LIFETIME + 100);
        }

        void prepare() {}

        @Override
        final boolean step() {
            if (owner == null) {
                owner = scene.listedActor();
                uses = new GerRtzUses(scene, owner);
                uses.beforeZeroed(() -> starts++);
                uses.whenZeroed(() -> zeroes++);
                scene.listen(RewindAppliedEvent.class, event -> {
                    if (event.getRewinder() == owner.user()) applied++;
                });
                prepare();
                return false;
            }
            if (end == 0) {
                if (!uses.begun()) return false;
                end = GoldExperienceRequiemAddon.playerState(owner.user()).returnToZeroEndsAt();
                releaseReturnToZero(owner);
            }
            return running(since++);
        }

        abstract boolean running(int elapsed);

        void expectLit(boolean lit) {
            var state = GoldExperienceRequiemAddon.playerState(owner.user());
            helper.assertTrue(GerRtzRewindService.isRunning(owner.user()) == lit
                            && state.returnToZeroEndsAt() == (lit ? end : 0)
                            && (state.returnToZeroCenter() != null) == lit && (state.returnToZeroLevel() != null) == lit
                            && WorldHistory.sessions(scene.level.getServer()).stream().anyMatch(session ->
                                    owner.user().getUUID().equals(session.owner())
                                            && session.source().equals(GerRtzRewindService.RETURN_TO_ZERO_SOURCE)) == lit,
                    scene.id + ": session or mirror disagrees at " + scene.level.getGameTime() + ", end " + end);
        }

        void noZero() {
            helper.assertTrue(starts == 0 && zeroes == 0 && applied == 0
                            && !GerRtzRewindService.hasActivePresentation(owner.user())
                            && owner.power().getAbilityCooldown(RTZ) == 0
                            && owner.power().getStamina() == owner.power().getMaxStamina(),
                    scene.id + ": a press rewound, spent stamina or took a cooldown");
        }
    }

    @GameTest(template = "empty", batch = "ger_rtz_held", timeoutTicks = TIMEOUT)
    public static void aQuickRepeatDoesNothingAndHoldingWithVariationEndsWithoutAZero(GameTestHelper helper) {
        new Running(helper, "hold") {
            private int heldAt;

            @Override
            boolean running(int elapsed) {
                if (elapsed == 0) {
                    scene.premise(!uses.mayZero() && pressReturnToZero(scene, owner), "a second quick press");
                    releaseReturnToZero(owner);
                }
                if (heldAt == 0 && uses.mayZero()) {
                    expectLit(true);
                    owner.type().forceUnsummon(owner.user(), owner.power());
                    scene.premise(pressReturnToZero(scene, owner, true), "the variation key is held");
                    heldAt = tick;
                }
                if (heldAt == 0) return false;
                int held = tick - heldAt;
                helper.assertTrue(!owner.power().isSummoned(), "Holding to cancel brought the Stand out");
                expectLit(held < 20);
                if (held == 20) releaseReturnToZero(owner);
                noZero();
                return held > 20;
            }
        }.start();
    }

    @GameTest(template = "empty", batch = "ger_rtz_interrupted", timeoutTicks = TIMEOUT)
    public static void interruptionAndEarlyVariationReleaseLeaveTheMarkForALongHold(GameTestHelper helper) {
        new Running(helper, "interrupted") {
            private int heldAt;
            private ServerPayloadContext context;

            @Override
            void prepare() {
                context = new ServerPayloadContext(owner.user().connection, VariationKeyPacket.TYPE.id());
                scene.onClose(() -> StandManualInput.clearServerVariationKey(owner.user()));
            }

            @Override
            boolean running(int elapsed) {
                if (!uses.mayZero()) return false;
                if (heldAt == 0) {
                    scene.premise(pressReturnToZero(scene, owner, true), "the user begins to hold");
                    heldAt = tick;
                }
                switch (tick - heldAt) {
                    case 1 -> scene.premise(AbilityInput.interruptHeldInputs(owner.user(), PowerClass.STAND),
                            "the core interrupted this hold");
                    case 2 -> releaseReturnToZero(owner);
                    case 21, 42 -> new VariationKeyPacket.Handler().handle(new VariationKeyPacket(true), context);
                    case 25 -> input(owner.user(), 1, true);
                    case 37 -> input(owner.user(), 1, false); // early release after 0.6 seconds with Ctrl still down
                    case 40, 93 -> new VariationKeyPacket.Handler().handle(new VariationKeyPacket(false), context);
                    case 60 -> input(owner.user(), 2, true);
                    case 92 -> input(owner.user(), 2, false); // physical release after 1.6 seconds
                }
                noZero();
                expectLit(tick - heldAt < 80);
                return tick - heldAt > 93;
            }
        }.start();
    }

    // X has a CLICK binding only. InputHandler sends it at key-down with no click/hold resolution delay.
    private static void input(ServerPlayer player, long generation, boolean down) {
        short key = InputKeyId.keyboardMouse(0, InputKey.X.keyCode);
        var packet = down ? ClAbilityInputPacket.keyPress(key, generation, player,
                StandPower.get(player).getAbility(RTZ), AbilityInput.InputEventType.PRESS_CLICK, 0)
                : ClAbilityInputPacket.releaseHold(key, generation);
        GameTestClientPackets.send(player, packet, ClAbilityInputPacket.Handler::new);
    }

    @GameTest(template = "empty", batch = "ger_rtz_minutes", timeoutTicks = TIMEOUT + LIFETIME)
    public static void theSkillGoesOutAfterFiveMinutes(GameTestHelper helper) {
        new Running(helper, "minutes") {
            @Override
            boolean running(int elapsed) {
                long now = scene.level.getGameTime();
                if (elapsed == 0) {
                    helper.assertTrue(end == now - 1 + LIFETIME && LIFETIME == 6_000, "Wrong end tick " + end);
                }
                if (now < end) {
                    expectLit(true);
                    return false;
                }
                if (now == end) return false;
                expectLit(false);
                noZero();
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", batch = "ger_rtz_border", timeoutTicks = TIMEOUT)
    public static void theLastChunkIsInsideAndTheNextEndsIt(GameTestHelper helper) {
        new Running(helper, "border") {
            private final Vec3 outside = scene.origin.add(OUTSIDE, 0, 0);
            private final Vec3 inside = outside.add(-16, 0, 0);
            private Client witness;
            {
                scene.force(inside);
                scene.force(outside);
            }

            @Override
            void prepare() {
                witness = scene.listedClient(scene.origin.add(2, 0, 0));
            }

            @Override
            boolean running(int elapsed) {
                if (elapsed == 0) {
                    owner.user().setPos(inside);
                }
                else if (elapsed == 1) {
                    expectLit(true);
                    owner.user().setPos(outside);
                }
                else {
                    expectLit(false);
                    noZero();
                    helper.assertTrue(witness.received().stream().noneMatch(RunningPayload.class::isInstance)
                                    && owner.received().stream().filter(RunningPayload.class::isInstance)
                                            .map(RunningPayload.class::cast).map(RunningPayload::endsAt).toList()
                                            .equals(List.of(end, 0L)), "The running state did not go to its owner alone");
                    return true;
                }
                return false;
            }
        }.start();
    }

    @GameTest(template = "empty", batch = "ger_rtz_visitors", timeoutTicks = TIMEOUT)
    public static void aLateArrivalReturnsAndALoggedOutPlayerComesBackOnLogin(GameTestHelper helper) {
        new Running(helper, "visitors") {
            private final Vec3 outside = scene.origin.add(OUTSIDE, 0, 0);
            private final Vec3 home = scene.origin.add(2, 0, 0);
            private Client visitor;
            private Client away;
            private Set<UUID> reached;
            private boolean loggedIn;
            {
                scene.force(outside);
            }

            @Override
            void prepare() {
                visitor = scene.listedClient(outside);
                away = scene.listedClient(home);
                away.player().getInventory().setItem(0, new ItemStack(Items.DIAMOND));
                scene.listen(ZeroingStartEvent.class, event -> reached = event.getPlayers());
            }

            @Override
            boolean running(int elapsed) {
                if (elapsed == 0) {
                    visitor.player().teleportTo(scene.level, home.x, home.y, home.z, 0, 0);
                    visitor.player().getInventory().setItem(0, new ItemStack(Items.DIRT));
                    away.player().setPos(home.add(1, 0, 1));
                    away.player().setHealth(8);
                    away.player().getInventory().setItem(0, new ItemStack(Items.DIRT));
                    scene.logOut(away);
                }
                if (!uses.zeroed()) return false;
                if (!loggedIn) {
                    helper.assertTrue(Set.of(visitor.player().getUUID(), away.player().getUUID()).equals(reached),
                            "The press did not name both players: " + reached);
                    ServerPlayer back = scene.bodyOf(visitor);
                    helper.assertTrue(back != visitor.player() && back.position().distanceTo(outside) < GerMeleeGameTestScene.EPS
                                    && back.getInventory().isEmpty(), "The visitor did not go back to the first use");
                    scene.returnToServer(away);
                    loggedIn = true;
                    return false;
                }
                ServerPlayer back = scene.bodyOf(away);
                helper.assertTrue(back != away.player() && back.position().distanceTo(home) < GerMeleeGameTestScene.EPS
                                && back.getHealth() == 8
                                && back.getInventory().countItem(Items.DIAMOND) == 1 && back.getInventory().countItem(Items.DIRT) == 0,
                        "The absent player came home at " + back.position() + " with " + back.getInventory().getItem(0));
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", batch = "ger_rtz_death_screen", timeoutTicks = TIMEOUT)
    public static void aPlayerOnTheDeathScreenStaysDead(GameTestHelper helper) {
        new Running(helper, "death-screen") {
            private Client fallen;
            private RewindAppliedEvent rewind;

            @Override
            void prepare() {
                fallen = scene.listedClient(scene.origin.add(3, 0, 0));
                scene.listen(RewindAppliedEvent.class, event -> rewind = event);
            }

            @Override
            boolean running(int elapsed) {
                ServerPlayer player = fallen.player();
                if (elapsed == 0) {
                    player.hurt(player.damageSources().genericKill(), Float.MAX_VALUE);
                    scene.premise(player.isDeadOrDying(), "the other player died");
                }
                if (!uses.zeroed()) return false;
                helper.assertTrue(rewind != null && rewind.isExcluded(player) && scene.bodyOf(fallen) == player
                                && player.isDeadOrDying(), "The zero brought back a player on the death screen");
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", batch = "ger_rtz_outside_chest", timeoutTicks = TIMEOUT)
    public static void aChestOutsideStaysEmptyAndWhatWasTakenLiesThereOnce(GameTestHelper helper) {
        new Running(helper, "outside-chest") {
            private final Vec3 far = scene.origin.add(OUTSIDE, 0, 0);
            private final BlockPos at = BlockPos.containing(far).east();
            private Client taker;
            private ChestBlockEntity chest;
            {
                scene.force(far);
            }

            @Override
            void prepare() {
                taker = scene.listedClient(scene.origin.add(3, 0, 0));
                var old = scene.level.getBlockState(at);
                scene.level.setBlockAndUpdate(at, Blocks.CHEST.defaultBlockState());
                chest = (ChestBlockEntity) scene.level.getBlockEntity(at);
                chest.setItem(0, new ItemStack(Items.EMERALD, 3));
                scene.onClose(() -> {
                    drops().forEach(Entity::discard);
                    chest.clearContent();
                    scene.level.setBlockAndUpdate(at, old);
                });
            }

            private List<ItemEntity> drops() {
                return scene.level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(4),
                        item -> item.getItem().is(Items.EMERALD));
            }

            @Override
            boolean running(int elapsed) {
                if (elapsed == 0) {
                    ServerPlayer player = taker.player();
                    player.teleportTo(scene.level, far.x, far.y, far.z, 0, 0);
                    player.gameMode.useItemOn(player, scene.level, ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                            new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
                    player.containerMenu.clicked(0, 0, ClickType.QUICK_MOVE, player);
                    player.closeContainer();
                    scene.premise(chest.isEmpty() && player.getInventory().countItem(Items.EMERALD) == 3, "the chest was emptied");
                }
                if (!uses.zeroed()) return false;
                helper.assertTrue(scene.level.getBlockEntity(at) == chest && chest.isEmpty()
                                && scene.bodyOf(taker).getInventory().countItem(Items.EMERALD) == 0
                                && drops().stream().mapToInt(item -> item.getItem().getCount()).sum() == 3,
                        "What came from the outside chest was lost or doubled: " + drops());
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", batch = "ger_rtz_bites_the_dust", timeoutTicks = TIMEOUT)
    public static void anotherUsersEarlierBitesTheDustStaysOpen(GameTestHelper helper) {
        new Running(helper, "bites-the-dust") {
            private Actor queen;
            private HistorySession earlier;

            @Override
            void prepare() {
                var type = JojoRegistries.DEFAULT_STANDS_REG.get(ResourceLocation.parse("rotp_zkq:killer_queen"));
                scene.onClose(() -> marker("removeTimeMarker"));
                queen = scene.listedStandUser(scene.origin.add(3, 0, 0), type);
                scene.premise(marker("markTime"), "Bites the Dust marked time");
                earlier = WorldHistory.sessions(scene.level.getServer()).stream()
                        .filter(session -> queen.user().getUUID().equals(session.owner())).findFirst().orElseThrow();
            }

            private boolean marker(String method) {
                try {
                    return (boolean) Class.forName("rotp.addons.killerqueen.btd.BitesTheDustService")
                            .getMethod(method, ServerPlayer.class).invoke(null, scene.bodyOf(queen.user()));
                }
                catch (ReflectiveOperationException failure) {
                    throw new IllegalStateException("Could not call Bites the Dust", failure);
                }
            }

            @Override
            boolean running(int elapsed) {
                if (!uses.zeroed()) return false;
                helper.assertTrue(earlier.state() == HistorySession.State.OPEN
                                && WorldHistory.find(scene.level.getServer(), earlier.id()).orElseThrow() == earlier,
                        "The square closed somebody else's earlier Bites the Dust");
                return true;
            }
        }.start();
    }
}
