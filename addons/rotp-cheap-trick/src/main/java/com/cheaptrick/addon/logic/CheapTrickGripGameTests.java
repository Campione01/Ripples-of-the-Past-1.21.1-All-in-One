package com.cheaptrick.addon.logic;

import static com.cheaptrick.addon.logic.CheapTrickAnswersGameTests.stand;
import static com.cheaptrick.addon.logic.CheapTrickGameTests.guarded;
import static com.cheaptrick.addon.logic.CheapTrickGameTests.profile;
import static com.cheaptrick.addon.logic.CheapTrickRescueGameTests.KEY;

import com.cheaptrick.addon.CheapTrickAddon;
import com.cheaptrick.addon.entity.BackSeat;
import com.cheaptrick.addon.entity.CheapTrickEntity;
import com.cheaptrick.addon.logic.CheapTrickGameTests.Scene;
import io.netty.buffer.Unpooled;
import java.util.List;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.core.gametest.GameTestTimeStops;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.power.ModStands;
import rotp.core.network.c2s.ClAbilityInputPacket;
import rotp.core.powersystem.ability.input.AbilityInput.InputEventType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.entity_grab.LivingComponentGrab;

/** Stands that take hold of it, by the key of the grab. */
@GameTestHolder(CheapTrickAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CheapTrickGripGameTests {
    /** The grab takes hold after nine ticks. */
    private static final int GRABBED = 15;

    private CheapTrickGripGameTests() {}

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_torn_off", timeoutTicks = 600)
    public static void tenSecondsInOnesOwnStandsGripTearItOffAndItStaysInHand(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer host = scene.player(profile("CTPuller"), 0);
        stand(host, ModStands.STAR_PLATINUM.get());
        StandEntity stand = StandPower.get(host).getSummonedStandEntity();
        guarded(scene::close, () -> {
            carries(scene, host);
            press(host, "grab");
        });
        for (int tick = 1; tick < GRABBED; tick++) {
            int now = tick;
            helper.runAfterDelay(tick, () -> guarded(scene::close, () -> helper.assertTrue(stand.getZ() < host.getZ() - 0.5,
                    "In tick " + now + " the Stand is not behind its user: " + stand.position().subtract(host.position()))));
        }
        helper.runAfterDelay(GRABBED, () -> guarded(scene::close, () -> {
            CheapTrickEntity body = scene.body();
            helper.assertTrue(LivingComponentGrab.getEntityGrabbedBy(stand) == body, "The Stand did not reach for the back");
            helper.assertTrue(body.position().distanceTo(BackSeat.on(host)) < 0.01 && scene.data.isCarrier(host.getUUID()),
                    "It was pulled off at once");
            helper.assertTrue(stand.getZ() < host.getZ() - 0.8 && Math.abs(stand.getX() - host.getX()) < 0.2,
                    "The Stand does not stand behind its user: " + stand.position().subtract(host.position()));
        }));
        helper.runAfterDelay(GRABBED + 100, () -> guarded(scene::close, () -> {
            int pulled = scene.body().pulledTicks;
            helper.assertTrue(pulled > 90 && pulled < 120 && Math.abs(host.getHealth() - (20 - pulled / 10)) < 0.01,
                    "After " + pulled + " ticks of pulling the host has " + host.getHealth() + " of 20");
            host.setHealth(20);
        }));
        Vec3[] before = new Vec3[2];
        int[] sinceOff = {0};
        for (int tick = GRABBED + 101; tick < GRABBED + 230; tick++) {
            helper.runAfterDelay(tick, () -> guarded(scene::close, () -> {
                Vec3 standNow = stand.position().subtract(host.position());
                Vec3 bodyNow = scene.body().position().subtract(host.position());
                if (!CheapTrickManager.isCarrier(host)) {
                    sinceOff[0]++;
                    String where = "tick " + sinceOff[0] + " after it came off, the Stand at " + standNow + ", it at " + bodyNow;
                    helper.assertTrue(standNow.distanceTo(before[0]) < 1.3 && bodyNow.distanceTo(before[1]) < 1.5, "A jump, " + where);
                    helper.assertTrue(standNow.horizontalDistance() > 1 && (sinceOff[0] == 1 || bodyNow.horizontalDistance() > 0.5),
                            "It goes through the user, " + where);
                    helper.assertTrue(bodyNow.distanceTo(standNow) < 2, "It is not in the Stand's hand, " + where);
                    helper.assertTrue(sinceOff[0] < 6 || standNow.z > 1.4, "The Stand is not before its user, " + where);
                    for (float partialTick = 0; partialTick <= 1; partialTick += 0.25F) {
                        // What its host sees in first person: its model reaches 0.3 beyond its box, and 0.4 is to be free.
                        boolean seen = !scene.body().isAtTheEyesOf(host, partialTick);
                        double blocks = scene.body().blocksFromTheEyesOf(host, partialTick);
                        helper.assertTrue(!seen || blocks > 0.69, "It fills its host's view, " + blocks + " blocks from their eyes, "
                                + partialTick + " into " + where);
                        helper.assertTrue(seen || sinceOff[0] < 4, "Its host does not see it in the Stand's hand, " + where);
                    }
                }
                before[0] = standNow;
                before[1] = bodyNow;
            }));
        }
        helper.runAfterDelay(GRABBED + 230, () -> guarded(scene::close, () -> {
            CheapTrickEntity body = scene.body();
            helper.assertTrue(!CheapTrickManager.isCarrier(host) && host.isAlive() && scene.data.loose() != null
                    && scene.data.loose().prey().equals(host.getUUID()) && body.getHealth() == CheapTrickEntity.MAX_HEALTH,
                    "Ten seconds did not tear it off: " + scene.data.loose() + ", " + host.getHealth());
            helper.assertTrue(LivingComponentGrab.getEntityGrabbedBy(stand) == body && scene.data.loose().hangs()
                    && body.position().distanceTo(BackSeat.on(host)) > 1 && body.position().distanceTo(stand.position()) < 2.5,
                    "It is not in the Stand's hand: " + body.position().subtract(stand.position()));
            press(host, "grab");
            helper.assertTrue(LivingComponentGrab.getEntityGrabbedBy(stand) == body, "The key of the grab let go what the Stand holds");
            press(host, "grab_release");
            helper.assertTrue(LivingComponentGrab.getEntityGrabbedBy(stand) == null, "The key that lets go did not");
        }));
        helper.runAfterDelay(GRABBED + 230 + 95, () -> guarded(scene::close, () -> helper.assertTrue(scene.data.loose() != null
                && scene.data.loose().hangs(), "The five seconds do not count from the letting go: " + scene.data.loose())));
        helper.runAfterDelay(GRABBED + 230 + 160, () -> guarded(scene::close, () -> {
            helper.assertTrue(scene.data.isCarrier(host.getUUID()), "It did not come back to its host: " + scene.data.loose());
            scene.close();
            helper.succeed();
        }));
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_steps_in", timeoutTicks = 60)
    public static void whoeverStepsBeforeOneWhileTheStandGoesRoundIsGrabbedAsEver(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer host = scene.player(profile("CTStepsIn"), 0);
        stand(host, ModStands.STAR_PLATINUM.get());
        StandEntity stand = StandPower.get(host).getSummonedStandEntity();
        Mob cow = scene.mob(EntityType.COW, 30);
        cow.setNoAi(true);
        guarded(scene::close, () -> {
            carries(scene, host);
            press(host, "grab");
        });
        helper.runAfterDelay(4, () -> guarded(scene::close, () -> {
            helper.assertTrue(stand.getZ() < host.getZ() - 0.5, "setup: the Stand did not go behind its user");
            // At the height of the eyes, two blocks out of the reach of the user's own arm.
            cow.setPos(scene.origin.add(0, 1, 4));
        }));
        helper.runAfterDelay(7, () -> guarded(scene::close, () -> helper.assertTrue(stand.getZ() > host.getZ() + 1,
                "The Stand stays behind although somebody is ahead: " + stand.position().subtract(host.position()))));
        helper.runAfterDelay(GRABBED, () -> guarded(scene::close, () -> {
            helper.assertTrue(LivingComponentGrab.getEntityGrabbedBy(stand) == cow && scene.data.isCarrier(host.getUUID()),
                    "It is not the cow that was grabbed: " + LivingComponentGrab.getEntityGrabbedBy(stand));
            scene.close();
            helper.succeed();
        }));
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_let_go", timeoutTicks = 500)
    public static void letGoItBeginsAnewAndWhoeverDiesOfItTakesItAlong(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer host = scene.player(profile("CTWeakPuller"), 0);
        stand(host, ModStands.THE_WORLD.get());
        float[] left = new float[1];
        int[] pulled = new int[1];
        GameTestTimeStops.Held[] stop = new GameTestTimeStops.Held[1];
        guarded(scene::close, () -> {
            carries(scene, host);
            press(host, "grab");
        });
        helper.runAfterDelay(GRABBED + 50, () -> guarded(scene::close, () -> {
            helper.assertTrue(scene.body().pulledTicks > 40, "setup: nothing pulls at it");
            press(host, "grab_release");
        }));
        helper.runAfterDelay(GRABBED + 55, () -> guarded(scene::close, () -> {
            left[0] = host.getHealth();
            helper.assertTrue(left[0] < 20 && scene.body().pulledTicks == 0 && scene.data.isCarrier(host.getUUID()),
                    "Let go before the ten seconds it does not begin anew: " + scene.body().pulledTicks);
            press(host, "grab");
        }));
        helper.runAfterDelay(GRABBED + 95, () -> guarded(scene::close, () -> {
            stop[0] = GameTestTimeStops.hold(helper, new ChunkPos(BlockPos.containing(scene.origin)), 3, 200);
            pulled[0] = scene.body().pulledTicks;
            left[0] = host.getHealth();
            helper.assertTrue(pulled[0] > 0, "setup: the second grab did not take");
        }));
        helper.runAfterDelay(GRABBED + 125, () -> guarded(scene::close, () -> {
            helper.assertTrue(scene.body().pulledTicks <= pulled[0] + 1 && host.getHealth() >= left[0] - 1,
                    "The pull went on in stopped time: " + scene.body().pulledTicks + " after " + pulled[0]);
            stop[0].release();
        }));
        helper.runAfterDelay(GRABBED + 350, () -> guarded(scene::close, () -> {
            helper.assertTrue(!host.isAlive() && !scene.data.exists(), "Without healing the host lives, or it outlived them: "
                    + host.getHealth() + ", " + scene.data.loose());
            scene.close();
            helper.succeed();
        }));
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_others_grip", timeoutTicks = 200)
    public static void anothersStandTakesHoldOfItOnlyWhenItIsLoose(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer host = scene.player(profile("CTGripHost"), 0);
        ServerPlayer other = scene.player(profile("CTGripOther"), -3.5);
        stand(other, ModStands.STAR_PLATINUM.get());
        StandEntity stand = StandPower.get(other).getSummonedStandEntity();
        guarded(scene::close, () -> {
            carries(scene, host);
            other.lookAt(EntityAnchorArgument.Anchor.EYES, scene.body().getBoundingBox().getCenter());
            press(other, "grab");
        });
        helper.runAfterDelay(GRABBED, () -> guarded(scene::close, () -> {
            helper.assertTrue(LivingComponentGrab.getEntityGrabbedBy(stand) == null && scene.data.isCarrier(host.getUUID())
                    && host.getHealth() == host.getMaxHealth(), "Another's Stand took hold of it on a back");
            CheapTrickManager.assign(scene.server, null);
            host.setPos(scene.origin.add(0, 0, 40));
            scene.loose(scene.origin.add(0, 0.6, -0.5), 20, host);
            // It would be on its way before the hand is there.
            scene.data.setLoose(scene.data.loose().hanging(CheapTrickManager.now(scene.server) + 30));
        }));
        helper.runAfterDelay(GRABBED + 5, () -> guarded(scene::close, () -> {
            other.lookAt(EntityAnchorArgument.Anchor.EYES, scene.body().getBoundingBox().getCenter());
            press(other, "grab");
        }));
        helper.runAfterDelay(GRABBED + 5 + GRABBED + 60, () -> guarded(scene::close, () -> {
            helper.assertTrue(LivingComponentGrab.getEntityGrabbedBy(stand) == scene.body() && scene.data.loose().hangs(),
                    "Loose, it is not held, or it got away: " + scene.data.loose());
            scene.close();
            helper.succeed();
        }));
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_steered_grip", timeoutTicks = 200)
    public static void aStandSteeredBehindItsUserTakesHoldByAimingAndLosesItByWalkingAway(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer host = scene.player(profile("CTSteers"), 0);
        stand(host, ModStands.STAR_PLATINUM.get());
        StandEntity stand = StandPower.get(host).getSummonedStandEntity();
        guarded(scene::close, () -> {
            carries(scene, host);
            stand.setManuallyControlled(true);
            stand.setPos(scene.origin.add(0, 0, -2.5));
            stand.lookAt(EntityAnchorArgument.Anchor.EYES, scene.body().getBoundingBox().getCenter());
            press(host, "grab");
        });
        helper.runAfterDelay(GRABBED, () -> guarded(scene::close, () -> {
            helper.assertTrue(LivingComponentGrab.getEntityGrabbedBy(stand) == scene.body() && scene.body().pulledTicks > 0
                    && scene.data.isCarrier(host.getUUID()), "The steered Stand did not take hold of what it aims at");
            stand.setPos(scene.origin.add(0, 0, -9));
        }));
        helper.runAfterDelay(GRABBED + 3, () -> guarded(scene::close, () -> {
            helper.assertTrue(LivingComponentGrab.getEntityGrabbedBy(stand) == null && scene.body().pulledTicks == 0,
                    "The Stand walked away and pulls on");
            scene.close();
            helper.succeed();
        }));
    }

    private static void carries(Scene scene, ServerPlayer host) {
        CheapTrickManager.assign(scene.server, host);
        CheapTrickManager.protect(scene.server, host, Long.MAX_VALUE);
        scene.tick();
    }

    /** A click as the user's client sends it, through the packet's codec and the registered handler. */
    private static void press(ServerPlayer user, String name) {
        long number = user.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get()).latestInputGeneration(KEY) + 1;
        var wire = new RegistryFriendlyByteBuf(Unpooled.buffer(), user.registryAccess());
        try {
            for (ClAbilityInputPacket sent : List.of(ClAbilityInputPacket.keyPress(KEY, number, user,
                    StandPower.get(user).getAbility(name), InputEventType.PRESS_CLICK, 0), ClAbilityInputPacket.releaseHold(KEY, number))) {
                ServerboundCustomPayloadPacket.STREAM_CODEC.encode(wire, new ServerboundCustomPayloadPacket(sent));
                NetworkRegistry.handleModdedPayload(user.connection, ServerboundCustomPayloadPacket.STREAM_CODEC.decode(wire));
                wire.clear();
            }
        }
        finally {
            wire.release();
        }
    }
}
