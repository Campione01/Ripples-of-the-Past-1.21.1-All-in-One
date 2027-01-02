package rotp.addons.d4c;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.addons.d4c.network.LoveTrainChargeSnapshotPayload;
import rotp.addons.d4c.network.LoveTrainPresentationPayload;
import rotp.core.gametest.GameTestChunkSending;
import rotp.core.network.c2s.ClAbilityInputPacket;
import rotp.core.network.s2c.StandEntitySoundPacket;
import rotp.core.network.s2c.StandSkinSoundPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.AbilityInput.InputEventType;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.TrEntityActionPhaseTimePacket;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTarget;

/**
 * R772 EV-B SB3 n9: Love Train held as a player holds it in game (creative, the Complete Saint Corpse in the inventory
 * and offhand, the player's own tick running, so the corpse effects refresh every tick) fires after its
 * 540-tick charge (1.16 holdToFire(540, false)) and consumes one corpse; a charge let go early fires nothing and ends
 * on the user's client too.
 */
@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CLoveTrainHoldGameTests {
    private D4CLoveTrainHoldGameTests() {}

    @GameTest(template = "empty", batch = "d4cLoveTrainInGameHold",
            timeoutTicks = 600 + GameTestChunkTickets.WAIT_TICKS)
    public static void loveTrainFiresAfterItsFullChargeAsHeldInGame(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper)
                .whenTicking(() -> {}, h -> holdBody(h, 0, false));
    }

    @GameTest(template = "empty", batch = "d4cLoveTrainEarlyRelease",
            timeoutTicks = 120 + GameTestChunkTickets.WAIT_TICKS)
    public static void loveTrainLetGoEarlyEndsOnTheClientToo(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper)
                .whenTicking(() -> {}, h -> holdBody(h, 40, false));
    }

    @GameTest(template = "empty", batch = "d4cLoveTrainLateCharge", timeoutTicks = 500 + GameTestChunkTickets.WAIT_TICKS)
    public static void lateObserversReceiveTheActiveChargePhase(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper)
                .whenTicking(() -> {}, h -> holdBody(h, 420, true));
    }

    // R778, the client's ninth start: with Ticket to Ride loaded and manga mode on, the seventh skill held for all of its
    // 540 ticks with the eleven parts in the bag brought no Love Train. There it wants a vessel and says so; without manga
    // mode the same press runs it.
    @GameTest(template = "empty", batch = "d4cLoveTrainHeldFromTheBar",
            timeoutTicks = 640 + GameTestChunkTickets.WAIT_TICKS)
    public static void theSeventhSkillHeldRunsItUnlessMangaModeFindsNoVessel(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper)
                .whenTicking(() -> {}, h -> heldFromTheBarBody(h));
    }

    private static void heldFromTheBarBody(GameTestHelper helper) {
        var recording = new D4CRecordingServerPlayer(helper, "d4c-lt-bar", helper.absoluteVec(new Vec3(4.5D, 4.0D, 1.5D)));
        ServerPlayer player = recording.player;
        try {
            StandPower power = StandPower.get(player);
            power.setStand(D4CAddon.D4C.get());
            power.skipProgression();
            helper.assertTrue(D4CAddon.D4C.get().summon(player, power), "fixture: D4C could not be summoned");
            power.getSummonedStandEntity().summonLockTicks = 0;
            power.setStamina(power.getMaxStamina());
            D4CCorpseTestPlayers.giveWhole(player, 0);
            power.tick();
            String seventh = D4CAddon.D4C.get().makeDefaultControlSchemeTemplate().defaultGroup.hotbars.getFirst()
                    .slots.get(6).get(null).get(InputMethod.HOLD);
            helper.assertTrue("love_train".equals(seventh), "the seventh place of D4C's bar holds " + seventh);
            Ability ability = power.getAbility(seventh);
            short key = 78;

            boolean ticketToRide = D4CLoveTrainManga.testTicketToRideLoaded;
            D4CLoveTrainManga.testTicketToRideLoaded = true;
            try {
                recording.clear();
                send(player, ClAbilityInputPacket.keyPress(key, 1L, player, ability, InputEventType.PRESS_HOLD, 0.0F));
                helper.assertTrue(AbilityInput.getHeldAction(player, PowerClass.STAND) == null
                                && keys(recording).equals(List.of(D4CLoveTrainManga.MSG_NEEDS_VESSEL)),
                        "in manga mode with no vessel near the hold began, or its refusal says " + keys(recording));
                send(player, ClAbilityInputPacket.releaseHold(key, 1L));
            }
            finally {
                D4CLoveTrainManga.testTicketToRideLoaded = ticketToRide;
            }

            // a power asks its abilities' conditions once a tick, and here the mode changes within one
            power.recomputeAvailableMoves();
            recording.clear();
            send(player, ClAbilityInputPacket.keyPress(key, 2L, player, ability, InputEventType.PRESS_HOLD, 0.0F));
            helper.assertTrue(AbilityInput.getHeldAction(player, PowerClass.STAND) != null,
                    "without manga mode the hold did not begin: " + keys(recording));
            int[] tick = {0};
            helper.onEachTick(() -> {
                tick[0]++;
                player.doTick();
            });
            helper.succeedWhen(() -> {
                helper.assertTrue(player.hasEffect(D4CAddon.LOVE_TRAIN),
                        "no Love Train at tick " + tick[0] + ", messages " + keys(recording));
                helper.assertTrue(tick[0] >= 540, "Love Train fired before its 540-tick charge: tick " + tick[0]);
                helper.assertTrue(D4CCorpseTestPlayers.carriedParts(player) == 0
                        && D4CPhase2BService.ownsLoveTrainCorpse(player), "Love Train did not take the parts from the bag");
                recording.close();
            });
        }
        catch (RuntimeException failure) {
            recording.close();
            throw failure;
        }
    }

    /**
     * R778 #992: with Love Train on D4C comes with a sound of its own, and like any Stand's it is heard as the arms' mode is
     * entered and as the whole Stand comes, not with each blow of the mode's arms.
     */
    @GameTest(template = "empty", batch = "d4cLoveTrainArms", timeoutTicks = 200 + GameTestChunkTickets.WAIT_TICKS)
    public static void withLoveTrainOnTheArmsOfTheModeComeUnheard(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper)
                .whenTicking(() -> {}, h -> armsUnderLoveTrainBody(h));
    }

    private static void armsUnderLoveTrainBody(GameTestHelper helper) {
        var recording = new D4CRecordingServerPlayer(helper, "d4c-lt-arms", helper.absoluteVec(new Vec3(4.5D, 4.0D, 1.5D)));
        ServerPlayer player = recording.player;
        try {
            helper.getLevel().getChunkSource().move(player);
            markSentAround(player);
            StandPower power = StandPower.get(player);
            power.setStand(D4CAddon.D4C.get());
            power.skipProgression();
            power.setStamina(power.getMaxStamina());
            player.addEffect(new MobEffectInstance(D4CAddon.LOVE_TRAIN, 2400));
            power.tick();
            Ability punch = power.getAbility("d4c_punch");
            short key = 79;
            recording.clear();

            D4CAddon.D4C.get().onArmsModeEntered(player, power);
            List<Long> heard = new ArrayList<>();
            heard.add(loveTrainSummons(recording));
            recording.clear();
            send(player, ClAbilityInputPacket.keyPress(key, 1L, player, punch, punch, InputEventType.PRESS_CLICK, 0.0F,
                    ActionTarget.EMPTY, ActionTarget.EMPTY, true));
            send(player, ClAbilityInputPacket.releaseHold(key, 1L));
            StandEntity stand = power.getSummonedStandEntity();
            helper.assertTrue(stand != null && stand.isArmsOfMode(), "fixture: no arms struck, but " + stand);
            GameTestChunkSending.assertTracks(helper, player, stand, "the arm");
            heard.add(loveTrainSummons(recording));
            recording.clear();
            D4CAddon.D4C.get().onUserSummonCommand(player, power);
            helper.assertTrue(power.getSummonedStandEntity() == stand && !stand.isArmsOnlyMode(), "fixture: the whole Stand did not come");
            heard.add(loveTrainSummons(recording));

            D4CAddon.D4C.get().forceUnsummon(player, power);
            recording.clear();
            helper.assertTrue(D4CAddon.D4C.get().summon(player, power), "fixture: D4C could not be summoned");
            heard.add(loveTrainSummons(recording));
            D4CAddon.D4C.get().forceUnsummon(player, power);
            helper.assertTrue(heard.equals(List.of(1L, 0L, 1L, 1L)), "The summon sound came " + heard
                    + " times as the mode was entered, with a blow of its arms, as the whole Stand came to them, with a plain summon");
            helper.succeed();
        }
        finally {
            recording.close();
        }
    }

    /** By whichever packet it is sent. */
    private static long loveTrainSummons(D4CRecordingServerPlayer recording) {
        SoundEvent sound = D4CAddon.D4C_LOVE_TRAIN_SUMMON.get();
        return recording.packets(ClientboundSoundPacket.class).stream().filter(heard -> heard.getSound().value() == sound).count()
                + recording.payloads(StandEntitySoundPacket.class).stream().filter(heard -> heard.sound().value() == sound).count()
                + recording.payloads(StandSkinSoundPacket.class).stream().filter(heard -> heard.sound().value() == sound).count();
    }

    /** What the server makes of a packet of the player's own client. */
    private static void send(ServerPlayer player, ClAbilityInputPacket packet) {
        IPayloadContext context = (IPayloadContext) Proxy.newProxyInstance(
                IPayloadContext.class.getClassLoader(), new Class<?>[] {IPayloadContext.class}, (proxy, method, args) -> {
                    if (method.getName().equals("player")) {
                        return player;
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), player.registryAccess());
        try {
            // the handler's constructor assigns the packet's static type; the registered one is put back
            Field typeField = ClAbilityInputPacket.class.getDeclaredField("type");
            typeField.setAccessible(true);
            Object registered = typeField.get(null);
            try {
                var handler = new ClAbilityInputPacket.Handler(packet.type().id());
                handler.encode(packet, buffer);
                handler.handle(handler.decode(buffer), context);
            }
            finally {
                typeField.set(null, registered);
            }
        }
        catch (ReflectiveOperationException e) {
            throw new IllegalStateException("The ability packet's type cannot be kept", e);
        }
        finally {
            buffer.release();
        }
    }

    // a copy of the core's GameTestChunkSending.markSentAround, which is package-private
    private static void markSentAround(ServerPlayer viewer) {
        ChunkPos center = viewer.chunkPosition();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                viewer.connection.chunkSender.dropChunk(viewer, new ChunkPos(center.x + dx, center.z + dz));
            }
        }
    }

    private static void holdBody(GameTestHelper helper, int releaseTick, boolean lateTracking) {
        boolean releaseEarly = releaseTick > 0;
        D4CRecordingServerPlayer recording = new D4CRecordingServerPlayer(helper,
                releaseEarly ? "d4c-lt-release" : "d4c-lt-hold",
                helper.absoluteVec(new Vec3(4.5D, 4.0D, 1.5D)));
        ServerPlayer player = recording.player;
        List<String> trace = new ArrayList<>();
        try {
            player.setGameMode(GameType.CREATIVE);
            // the player's view follows it to the test area and the 3x3 chunks around it count as sent (the Stand is
            // summoned beside it, in the next chunk at a border), so it tracks its Stand and hears the Stand's action
            // packets as a client does
            helper.getLevel().getChunkSource().move(player);
            markSentAround(player);
            StandPower power = StandPower.get(player);
            helper.assertTrue(power != null, "fixture: no Stand power");
            power.setStand(D4CAddon.D4C.get());
            power.skipProgression();
            helper.assertTrue(D4CAddon.D4C.get().summon(player, power), "fixture: D4C could not be summoned");
            StandEntity stand = power.getSummonedStandEntity();
            helper.assertTrue(stand != null, "fixture: no summoned D4C");
            ChunkMap.TrackedEntity tracked = helper.getLevel().getChunkSource().chunkMap.entityMap.get(stand.getId());
            helper.assertTrue(tracked != null && tracked.seenBy.contains(player.connection),
                    "fixture: the player does not track its Stand at " + stand.position() + " (the player at "
                            + player.position() + "), so none of its packets can reach it");
            stand.summonLockTicks = 0;
            D4CCorpseTestPlayers.giveWhole(player, 0);
            // a second one of a part: only one of each kind goes
            player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(D4CAddon.SAINT_CORPSE_HEART.get()));
            power.tick();
            Ability ability = power.getAbility("love_train");
            helper.assertTrue(AbilityInput.withConditionCheck(ability, player),
                    "the Love Train press was refused");
            short key = 77;
            AbilityInput.keyPress(key, ability, player, new FriendlyByteBuf(Unpooled.buffer()), InputMethod.HOLD,
                    0.0F, BufferingState.clickCanBuffer(), ability.abilityId);
            EntityActionInstance action = LivingComponentAction.getCurEntityAction(stand);
            helper.assertTrue(action != null && action.ability == ability
                            && action.getPhase() == ActionPhase.BUTTON_CHARGE,
                    "the press did not start Love Train's charge");
            boolean[] heardPress = {recording.payloads(CustomPacketPayload.class).stream()
                    .anyMatch(payload -> payload.getClass().getSimpleName().equals("TrEntityActionInstancePacket"))};
            recording.clear();
            int[] tick = {0};
            int[] endedAt = {-1};
            helper.onEachTick(() -> {
                tick[0]++;
                // the connection's tick runs the player's own tick (PlayerTickEvent) in game
                player.doTick();
                if (endedAt[0] < 0 && (action.isOver() || LivingComponentAction.getCurEntityAction(stand) != action)) {
                    endedAt[0] = tick[0];
                    trace.add("action ended at tick " + tick[0]);
                }
                if (lateTracking && (tick[0] == 300 || tick[0] == 400)) {
                    verifyLateTracking(helper, player, (int) action.getPhaseTick());
                }
                if (releaseEarly && tick[0] == releaseTick) {
                    AbilityInput.keyRelease(key, player);
                }
            });
            if (releaseEarly) {
                helper.runAfterDelay(releaseTick + 20, () -> {
                    try {
                        helper.assertTrue(!player.hasEffect(D4CAddon.LOVE_TRAIN)
                                        && D4CCorpseTestPlayers.carriedParts(player) == D4CSaintCorpse.parts().size() + 1
                                        && player.getOffhandItem().is(D4CAddon.SAINT_CORPSE_HEART.get()),
                                "A released charge fired Love Train");
                        if (lateTracking) {
                            verifyLateTracking(helper, player, -1);
                        }
                        helper.assertTrue(endedAt[0] > 0 && endedAt[0] <= releaseTick + 1,
                                "the released charge did not end on the server at once: " + trace);
                        helper.assertTrue(heardPress[0], "fixture: the player's client did not hear its Stand's "
                                + "Love Train start, so it cannot hear its end either");
                        boolean told = recording.payloads(TrEntityActionPhaseTimePacket.class).stream()
                                .anyMatch(packet -> packet.performerId() == stand.getId() && packet.phase() == null);
                        helper.assertTrue(told, "the server dropped the released charge without telling its "
                                + "user's client, whose copy charges and poses on to its end");
                        helper.assertTrue(signals(recording).contains(LoveTrainPresentationPayload.Signal.CANCEL),
                                "the released charge did not cancel the presentation: " + signals(recording));
                        helper.succeed();
                    }
                    finally {
                        recording.close();
                    }
                });
                return;
            }
            helper.succeedWhen(() -> {
                if (!player.hasEffect(D4CAddon.LOVE_TRAIN)) {
                    helper.assertTrue(tick[0] < 560, "Love Train did not fire after its 540-tick hold: phase "
                            + action.getPhase() + " tick " + action.getPhaseTick() + ", " + trace + ", messages "
                            + keys(recording) + ", presentation " + signals(recording));
                    helper.fail("still charging (tick " + tick[0] + ")");
                }
                helper.assertTrue(tick[0] >= 540, "Love Train fired before its 540-tick charge: tick " + tick[0]);
                helper.assertTrue(D4CCorpseTestPlayers.carriedParts(player) == 1
                                && player.getOffhandItem().is(D4CAddon.SAINT_CORPSE_HEART.get())
                                && D4CPhase2BService.ownsLoveTrainCorpse(player),
                        "Love Train did not consume the inventory corpse first");
                recording.close();
            });
        }
        catch (RuntimeException failure) {
            recording.close();
            throw failure;
        }
    }

    private static void verifyLateTracking(GameTestHelper helper, ServerPlayer owner, int expected) {
        try (var late = new D4CRecordingServerPlayer(helper, "d4c-late-charge", owner.position().add(512, 0, 0))) {
            ServerPlayer viewer = late.player;
            viewer.setPos(owner.position().add(0, 0, 2));
            viewer.setChunkTrackingView(ChunkTrackingView.of(owner.chunkPosition(), 2));
            viewer.connection.chunkSender.dropChunk(viewer, owner.chunkPosition());
            var tracker = helper.getLevel().getChunkSource().chunkMap.entityMap.get(owner.getId());
            helper.assertTrue(tracker != null && !tracker.seenBy.contains(viewer.connection),
                    "Fixture: player was already a tracker");
            late.clear();
            tracker.updatePlayer(viewer);
            helper.assertTrue(tracker.seenBy.contains(viewer.connection), "Fixture: late observer did not pair");
            var snapshots = late.payloads(LoveTrainChargeSnapshotPayload.class);
            if (expected >= 0) {
                helper.assertTrue(snapshots.equals(List.of(new LoveTrainChargeSnapshotPayload(owner.getUUID(), expected)))
                                && expected > 0,
                        "The late observer did not get the current charge at " + expected + ": " + snapshots);
            }
            else {
                helper.assertTrue(snapshots.isEmpty(), "A canceled charge was reconstructed");
            }
            helper.assertTrue(!signals(late).contains(LoveTrainPresentationPayload.Signal.START),
                    "The late observer was told to replay START");
        }
    }

    private static List<LoveTrainPresentationPayload.Signal> signals(D4CRecordingServerPlayer recording) {
        List<LoveTrainPresentationPayload.Signal> signals = new ArrayList<>();
        for (LoveTrainPresentationPayload payload : recording.payloads(LoveTrainPresentationPayload.class)) {
            signals.add(payload.signal());
        }
        return signals;
    }

    private static List<String> keys(D4CRecordingServerPlayer recording) {
        List<String> keys = new ArrayList<>();
        for (Component message : recording.actionBarMessages()) {
            keys.add(message.getContents() instanceof TranslatableContents translatable
                    ? translatable.getKey() : message.getString());
        }
        return keys;
    }
}
