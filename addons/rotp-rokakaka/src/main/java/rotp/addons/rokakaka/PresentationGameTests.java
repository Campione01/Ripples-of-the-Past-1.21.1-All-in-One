package rotp.addons.rokakaka;

import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;
import rotp.addons.rokakaka.Presentation.HeartFill;
import rotp.addons.rokakaka.Presentation.HeartMark;

/** The display decisions behind the client presentation; the drawing itself needs a client and is checked there. */
@GameTestHolder(RokakakaAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PresentationGameTests {
    private static void sync(LivingEntity source, LivingEntity copy) {
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), source.registryAccess(), ConnectionType.NEOFORGE);
        try {
            RokakakaStateSyncPayload.CODEC.encode(buf, RokakakaStateSyncPayload.of(source));
            RokakakaStateSyncPayload.CODEC.decode(buf).applyTo(copy);
        } finally {
            buf.release();
        }
    }

    /** The split iris shows on the receiving side only for a fused player, and only while the setting is on. */
    @GameTest(template = "empty")
    public static void splitIrisFollowsSyncedFusionAndSetting(GameTestHelper test) {
        Player source = test.makeMockPlayer(GameType.SURVIVAL);
        Player copy = test.makeMockPlayer(GameType.SURVIVAL);
        test.assertFalse(Presentation.splitIris(copy, true), "A player never synced shows the split iris");
        sync(source, copy);
        test.assertFalse(Presentation.splitIris(copy, true), "An unfused player shows the split iris");
        WallEyesFusionState.get(source).fused = true;
        sync(source, copy);
        test.assertTrue(Presentation.splitIris(copy, true), "A fused player lost the split iris after sync");
        test.assertFalse(Presentation.splitIris(copy, false), "The split iris ignores splitIrisCosmetic=false");
        WallEyesFusionState.get(source).fused = false;
        sync(source, copy);
        test.assertFalse(Presentation.splitIris(copy, true), "The split iris stayed after the fusion was cleared");
        var zombie = test.spawnWithNoFreeWill(EntityType.ZOMBIE, 1, 2, 1);
        test.assertFalse(Presentation.splitIris(zombie, true), "A mob without fusion data shows the split iris");
        test.succeed();
    }

    /** The JoJo menu's status tab shows for each thing the overview tells, and goes with the last of them. */
    @GameTest(template = "empty")
    public static void theStatusTabFollowsTheSyncedBody(GameTestHelper test) {
        Player source = test.makeMockPlayer(GameType.SURVIVAL);
        Player copy = test.makeMockPlayer(GameType.SURVIVAL);
        test.assertFalse(Presentation.anyStatus(copy), "A player never synced has the status tab");
        var state = RokakakaState.get(source);
        sync(source, copy);
        test.assertFalse(Presentation.anyStatus(copy), "A healthy body has the status tab");
        state.zoneSeverities[3] = 1;
        sync(source, copy);
        test.assertTrue(Presentation.anyStatus(copy), "A cracked leg has no status tab");
        state.clearStone();
        state.disease(1);
        sync(source, copy);
        test.assertTrue(Presentation.anyStatus(copy), "Rock disease has no status tab");
        state.disease(0);
        WallEyesFusionState.get(source).fused = true;
        sync(source, copy);
        test.assertTrue(Presentation.anyStatus(copy), "A fused body has no status tab");
        WallEyesFusionState.get(source).fused = false;
        sync(source, copy);
        test.assertFalse(Presentation.anyStatus(copy), "The status tab stayed on a healed body");
        test.succeed();
    }

    /**
     * Two players eat beside each other (ids 1 and 2, the local player is 1). The partner's cues neither replace nor
     * clear the local eater's own contact, and the own contact stays for a cracked offhand's 90-tick use.
     */
    @GameTest(template = "empty")
    public static void contactCuesKeepTheLocalEatersOwnSession(GameTestHelper test) {
        test.assertTrue(Presentation.acceptsContact(1, -1, 1, false), "The own session did not show");
        test.assertFalse(Presentation.acceptsContact(1, 1, 2, false), "A partner's cue replaced the own session");
        test.assertFalse(Presentation.acceptsContact(1, 1, 2, true), "A partner's clear ended the own session");
        test.assertTrue(Presentation.acceptsContact(1, 1, 1, true), "The own clear did not end the own session");
        test.assertTrue(Presentation.acceptsContact(1, -1, 2, false), "A partner's session did not show");
        test.assertTrue(Presentation.acceptsContact(1, 2, 2, true), "The partner's clear did not end his session");
        test.assertFalse(Presentation.acceptsContact(1, 2, 3, true), "A third eater's clear ended the shown session");
        test.assertFalse(Presentation.acceptsContact(1, -1, 2, true), "A clear with nothing shown wiped the action bar");
        test.assertTrue(Presentation.contactFresh(true, 89), "The own contact vanished before a slowed use ended");
        test.assertTrue(Presentation.contactFresh(false, 79) && !Presentation.contactFresh(false, 80),
                "A partner's cue lost its 80-tick lifetime");
        test.succeed();
    }

    /** Stone follows vanilla's full and half hearts: health 7 is three full hearts, one half, then empty. */
    @GameTest(template = "empty")
    public static void stoneHeartsFollowVanillaHalves(GameTestHelper test) {
        HeartFill[] expected = {HeartFill.FULL, HeartFill.FULL, HeartFill.FULL, HeartFill.HALF, HeartFill.EMPTY};
        for (int heart = 0; heart < expected.length; heart++) {
            test.assertTrue(Presentation.fill(heart, 7) == expected[heart], "Heart " + heart + " of 7 health");
        }
        test.assertTrue(Presentation.fill(0, 0) == HeartFill.EMPTY, "Heart 0 of 0 health");
        test.assertTrue(Presentation.fill(9, 20) == HeartFill.FULL, "Heart 9 of 20 health");
        test.assertTrue(Presentation.fill(9, 19) == HeartFill.HALF, "Heart 9 of 19 health");
        test.succeed();
    }

    /** Stage 1 is a rim that cracks every other 5 ticks while moving costs health; stage 2 turns the fill to stone. */
    @GameTest(template = "empty")
    public static void heartMarksFollowTheHeartZone(GameTestHelper test) {
        for (var fill : HeartFill.values()) {
            test.assertTrue(Presentation.heartMark(0, true, 0, fill) == HeartMark.NONE, "Stage 0 marks " + fill);
        }
        for (long tick = 0; tick < 20; tick++) {
            test.assertTrue(Presentation.heartMark(1, false, tick, HeartFill.FULL) == HeartMark.RIM,
                    "A resting stone heart flickers at tick " + tick);
            var moving = Presentation.heartMark(1, true, tick, HeartFill.FULL);
            test.assertTrue(moving == (tick / 5 % 2 == 0 ? HeartMark.RIM_MOVING : HeartMark.RIM),
                    "A moving stone heart at tick " + tick + " shows " + moving);
        }
        test.assertTrue(Presentation.heartMark(2, false, 0, HeartFill.FULL) == HeartMark.STONE_FULL, "Stage 2 full");
        test.assertTrue(Presentation.heartMark(2, true, 0, HeartFill.HALF) == HeartMark.STONE_HALF, "Stage 2 half");
        test.assertTrue(Presentation.heartMark(2, false, 0, HeartFill.EMPTY) == HeartMark.RIM, "Stage 2 empty");
        test.succeed();
    }

    /** The two hearts a fusion adds flash three times within 2 s, and only hearts 11 and 12 do. */
    @GameTest(template = "empty")
    public static void fusionHeartsFlashThreeTimes(GameTestHelper test) {
        int flashes = 0;
        boolean lit = false;
        for (long tick = -5; tick < 60; tick++) {
            boolean now = Presentation.fusionHeartLit(tick);
            if (now && !lit) flashes++;
            lit = now;
            test.assertFalse(now && (tick < 0 || tick >= 40), "Fusion hearts lit outside the first 2 s at " + tick);
        }
        test.assertTrue(flashes == 3, "Fusion hearts flashed " + flashes + " times");
        test.assertTrue(Presentation.fusionHeart(10, 12) && Presentation.fusionHeart(11, 12), "Hearts 11-12");
        test.assertFalse(Presentation.fusionHeart(9, 12) || Presentation.fusionHeart(12, 13), "Other hearts flash");
        test.assertFalse(Presentation.fusionHeart(10, 10), "A heart beyond max health flashes");
        test.succeed();
    }

    /**
     * The crosshair strips: green only while a partner is held, and the countdown never reads 0.0 early. The action bar
     * says only what the eater's strip does not, and to the one touched that they are.
     */
    @GameTest(template = "empty")
    public static void contactAndPairingStripsReadRight(GameTestHelper test) {
        for (var lock : ExchangeFeedback.Lock.values()) {
            boolean held = lock == ExchangeFeedback.Lock.TRANSFER || lock == ExchangeFeedback.Lock.FUSION;
            test.assertTrue(Presentation.contactLocked(lock) == held, "Contact dot for " + lock);
            boolean eatersLine = lock == ExchangeFeedback.Lock.LOVE_TRAIN || lock == ExchangeFeedback.Lock.PVP
                    || lock == ExchangeFeedback.Lock.FUSION;
            test.assertTrue((ExchangeFeedback.contactText(lock, "Josuke", true) != null) == eatersLine,
                    "The eater's line for " + lock);
            test.assertTrue((ExchangeFeedback.contactText(lock, "Josuke", false) != null) == held,
                    "The touched one's line for " + lock);
        }
        test.assertTrue(Presentation.pairingSeconds(40).equals("2.0"), "40 ticks");
        test.assertTrue(Presentation.pairingSeconds(36).equals("1.8"), "36 ticks");
        test.assertTrue(Presentation.pairingSeconds(1).equals("0.1"), "1 tick left reads 0.0");
        test.assertTrue(Presentation.pairingSeconds(0).equals("0.0"), "0 ticks");
        test.succeed();
    }

    /**
     * RA-54: in first person a player's own flakes start between his feet and his waist, at the x and z wanted, and
     * never within 0.75 blocks of the camera; everyone else sees them where they were wanted.
     */
    @GameTest(template = "empty")
    public static void ownFlakesStayOutOfFirstPersonView(GameTestHelper test) {
        Vec3 feet = new Vec3(10.5, 64.0, 10.5);
        double height = 1.8;
        Vec3 camera = feet.add(0, 1.62, 0);
        Vec3 byTheHead = feet.add(0.6, 1.2, 0.6);
        test.assertTrue(Presentation.flakeStart(byTheHead, false, feet.y, height, 0.7, camera) == byTheHead,
                "A flake seen from outside moved");
        int kept = 0;
        for (int step = 0; step <= 40; step++) {
            double lift = step / 40.0;
            for (Vec3 wanted : new Vec3[] {byTheHead, feet.add(0.05, 1.5, -0.1), feet.add(-0.3, 0.9, 0.2),
                    feet.add(0.36, 1.1, 0.0)}) {
                Vec3 start = Presentation.flakeStart(wanted, true, feet.y, height, lift, camera);
                if (start == null) continue;
                kept++;
                test.assertTrue(start.y >= feet.y && start.y <= feet.y + 0.9 + 1.0E-9,
                        "An own flake started at " + (start.y - feet.y) + " above the feet, over the waist at 0.9");
                test.assertTrue(start.distanceTo(camera) >= 0.75,
                        "An own flake started " + start.distanceTo(camera) + " from the camera");
                test.assertTrue(start.x == wanted.x && start.z == wanted.z, "An own flake left its x and z");
            }
        }
        test.assertTrue(kept > 100, "Standing in first person kept only " + kept + " of 164 flakes");
        // crouching: eyes at 1.27, waist at 0.75, so a flake at the waist is 0.52 below the camera
        Vec3 crouched = feet.add(0, 1.27, 0);
        test.assertTrue(Presentation.flakeStart(feet.add(0, 1.2, 0), true, feet.y, 1.5, 1.0, crouched) == null,
                "A flake 0.52 below a crouching camera was kept");
        test.assertTrue(Presentation.flakeStart(feet.add(0, 1.2, 0), true, feet.y, 1.5, 0.0, crouched) != null,
                "A flake at the feet of a crouching player was dropped");
        test.succeed();
    }

    /** Every texture the HUD, the heart row and the status page ask for is in the jar under that name. */
    @GameTest(template = "empty")
    public static void presentationTexturesExist(GameTestHelper test) {
        String root = "/assets/rotp_rokakaka/textures/";
        var names = new java.util.ArrayList<String>();
        for (var zone : Presentation.ZONES) {
            names.add("gui/icons/" + zone);
            for (int stage = 1; stage <= 2; stage++) names.add("entity/stone/" + zone + "_" + stage);
        }
        for (var side : new String[] {"left_arm", "right_arm"}) {
            for (int stage = 1; stage <= 2; stage++) names.add("entity/stone/" + side + "_" + stage + "_slim");
        }
        for (int stage = 1; stage <= 4; stage++) names.add("entity/stone/rock_disease_" + stage);
        for (var name : new String[] {"gui/icons/neuro_petrification", "gui/icons/rock_disease",
                "gui/icons/temporary_limb", "gui/icons/wall_eyes_fusion", "gui/crack_frame", "gui/stone_mask_1",
                "gui/stone_mask_2", "gui/zone_body", "gui/disease_badge", "gui/stone_heart_1",
                "gui/stone_heart_1_moving", "gui/stone_heart_2", "gui/stone_heart_2_half", "gui/heart_flake",
                "gui/heart_flash", "entity/stone/mob_1", "entity/stone/mob_2", "entity/split_iris"}) {
            names.add(name);
        }
        for (var name : names) {
            test.assertTrue(PresentationGameTests.class.getResource(root + name + ".png") != null, "Missing " + name);
        }
        test.succeed();
    }
}
