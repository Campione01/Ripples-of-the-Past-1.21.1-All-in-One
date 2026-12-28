package rotp.addons.d4c;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;

import rotp.addons.d4c.client.D4CMummificationClient;
import rotp.addons.d4c.mummy.D4CMummyEquipment;
import rotp.addons.d4c.mummy.D4CMummyLook;
import rotp.addons.d4c.mummy.D4CMummyRouting;
import rotp.addons.d4c.mummy.D4CMummyRouting.Route;
import rotp.addons.d4c.mummy.D4CMummyTextureCache;
import rotp.addons.d4c.mummy.D4CMummyTextureCache.Image;
import rotp.addons.d4c.mummy.D4CMummyTextureCache.State;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Husk;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The mummified look of a Love Train vessel by stage, everything of it that runs without a client: the dried texels
 * (bit-equal to tools/scratch/mummy/mummy_ref.py on synthetic fixtures), which draws are dried, tinted or kept, the
 * synced stage choosing the look, the stiffness and flake tables, and the cache of dried copies.
 */
@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CMummyLookGameTests {
    private static final int TIMEOUT = 40;
    // width, height, seed of the synthetic fixtures, and the reference's SHA-256 of their input and stages 1-4
    private static final int[][] FIXTURES = {{64, 64, 1}, {64, 32, 2}, {128, 128, 3}, {13, 7, 4}};
    private static final String[][] REFERENCE = {
        {"5c5201c0e47ad0e79ae14b5f0dc21d40d3df516ba47bf99e34abbaf55c6e63cc",
            "5a909ca2f542824ee8de951eeedbdd0688332e47035620d55a80f28255cb3b59",
            "9c2ae86cd50049ec98eeaeb93a17828808f976a7b57911fdcc4087d253adfd75",
            "6524537e89ab5069be9ce28fa87f8699d884c05ca617805672ec1ee670977ee6",
            "f7e517a35e58ae691b9d8adcbe62ba979ff65526df42606d409f2142e80d192a"},
        {"52b7a0e28f05e6e735fe97a371bbca38c146698329b317074eb0c241ede06388",
            "a09bc0f21bc9ab13de565d2ef2e457bbf489713eb6ec4e728535b192a1a349d6",
            "aaf308f9b728a2d3fda78828327f8dec34a3950f0e03085022ca6ad8a82f1826",
            "70f620e588ee22bfca54e8da83d56cde01ca3b25c53bfafa1bb6e18e80bfe762",
            "2dde2a35c85a8ef581c2270d4e07d52cd24701a77c1f811113c93fa45aeb11c2"},
        {"1727b227423999e5ae679f3bf6fa6f5f18fc1d906a8aa3e07e8e627f705829ce",
            "cd389a574dcb0e8e11a95dc55867329d7069414b231fe411e6232fbc5ee829c1",
            "8e1e993cf532950b6287760b9095285e99da759f3dc1afd3404fa9599d93cc22",
            "14d3ee90f82f532d725a45d2dfde793aeef06ee6a2325046a0caae0fcaa1c902",
            "592536d3c9eec8516062b026b649418129ceaf5425301a6b8c4ad16084c4ee3c"},
        {"cdeab383260e24f3e5f60ace10810b15b29a89496b5b5ea07b6057abcb684c28",
            "8591f49b5e82c1c7830076ae4cd508912eea7fa2766e9fc11890bece3b33cb3b",
            "d8a47d78f744589b1ca8dd21411dfa6805d04e5bcf7104c3427e0d58de10a929",
            "655eb8497168924f531460235bd2390e7f020c403137d211b3ff4552c5e2a941",
            "07d1cafeec59f12894a2cf8865393f933662cb6ff2aece11638f569fc5244fd3"}};

    private D4CMummyLookGameTests() {}

    // ------------------------------------------------------------------ the dried texels

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_mummy_look")
    public static void stageZeroIsTheBodyAsItIsAndAlphaNeverChanges(GameTestHelper helper) {
        for (int[] f : FIXTURES) {
            int[] tex = fixture(f[0], f[1], f[2]);
            int[] clear = D4CMummyLook.dry(tex, f[0], f[1], 0);
            helper.assertTrue(clear != tex && java.util.Arrays.equals(clear, tex), "stage 0 is not a copy of the body");
            for (int stage = 1; stage <= D4CMummyLook.MAX_STAGE; stage++) {
                int[] dried = D4CMummyLook.dry(tex, f[0], f[1], stage);
                for (int i = 0; i < tex.length; i++) {
                    helper.assertTrue(dried[i] >>> 24 == tex[i] >>> 24,
                            "stage " + stage + " changed the alpha of texel " + i + " of fixture " + f[2]);
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_mummy_look")
    public static void everyStageDarkensTheBodyAndDrainsItsColoursToLeather(GameTestHelper helper) {
        for (int[] f : FIXTURES) {
            int[] tex = fixture(f[0], f[1], f[2]);
            double lastLuma = Double.MAX_VALUE;
            double lastAngle = Double.MAX_VALUE;
            for (int stage = 0; stage <= D4CMummyLook.MAX_STAGE; stage++) {
                int[] dried = D4CMummyLook.dry(tex, f[0], f[1], stage);
                double luma = meanLuma(dried);
                double angle = angleToLeather(dried);
                helper.assertTrue(luma < lastLuma, "fixture " + f[2] + " stage " + stage + " is not darker: " + luma
                        + " after " + lastLuma);
                helper.assertTrue(angle < lastAngle, "fixture " + f[2] + " stage " + stage
                        + " is not nearer the leather hue: " + angle + " after " + lastAngle);
                lastLuma = luma;
                lastAngle = angle;
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_mummy_look")
    public static void theFissuresOfAStageStayInTheNext(GameTestHelper helper) {
        for (int[] f : FIXTURES) {
            int w = f[0];
            int h = f[1];
            helper.assertTrue(count(D4CMummyLook.fissureTexels(w, h, 0)) == 0
                    && count(D4CMummyLook.fissureTexels(w, h, 1)) == 0, "stages 0 and 1 have fissures");
            int last = 0;
            for (int stage = 2; stage <= D4CMummyLook.MAX_STAGE; stage++) {
                boolean[] before = D4CMummyLook.fissureTexels(w, h, stage - 1);
                boolean[] now = D4CMummyLook.fissureTexels(w, h, stage);
                helper.assertTrue(java.util.Arrays.equals(now, D4CMummyLook.fissureTexels(w, h, stage)),
                        "the fissures of stage " + stage + " moved between two calls");
                for (int i = 0; i < now.length; i++) {
                    helper.assertTrue(!before[i] || now[i], "a fissure of stage " + (stage - 1) + " closed at stage "
                            + stage + " (texel " + i + ", " + w + "x" + h + ")");
                }
                helper.assertTrue(count(now) >= last, "stage " + stage + " has fewer fissures");
                last = count(now);
            }
            if (w >= 64) {
                helper.assertTrue(count(D4CMummyLook.fissureTexels(w, h, 2)) > 0, "a " + w + "x" + h
                        + " body has no fissure at stage 2");
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_mummy_look")
    public static void theDriedTexelsMatchTheReference(GameTestHelper helper) {
        for (int n = 0; n < FIXTURES.length; n++) {
            int[] f = FIXTURES[n];
            int[] tex = fixture(f[0], f[1], f[2]);
            helper.assertTrue(digest(tex).equals(REFERENCE[n][0]), "fixture " + f[2] + " differs from the reference's");
            for (int stage = 1; stage <= D4CMummyLook.MAX_STAGE; stage++) {
                String got = digest(D4CMummyLook.dry(tex, f[0], f[1], stage));
                helper.assertTrue(got.equals(REFERENCE[n][stage]), "fixture " + f[2] + " stage " + stage + ": " + got
                        + " is not the reference's " + REFERENCE[n][stage]);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_mummy_look")
    public static void stiffnessFlakesAndTintFollowTheStage(GameTestHelper helper) {
        helper.assertTrue(D4CMummyLook.clockRate(0) == 1.0F, "a clear body's clock is not the vanilla one");
        for (int stage = 1; stage <= D4CMummyLook.MAX_STAGE; stage++) {
            helper.assertTrue(D4CMummyLook.clockRate(stage) > 0.0F
                    && D4CMummyLook.clockRate(stage) < D4CMummyLook.clockRate(stage - 1),
                    "the idle clock does not slow at stage " + stage + ": " + D4CMummyLook.clockRate(stage));
        }
        helper.assertTrue(D4CMummyLook.clockRate(4) <= 0.05F, "the corpse's idle motion does not stop");
        helper.assertTrue(D4CMummyLook.flakeInterval(0) == 0 && D4CMummyLook.flakeInterval(1) == 0
                && D4CMummyLook.flakeInterval(4) == 0, "skin flakes outside stages 2 and 3");
        helper.assertTrue(D4CMummyLook.flakeInterval(2) > 0 && D4CMummyLook.flakeInterval(3) > 0
                && D4CMummyLook.flakeInterval(3) < D4CMummyLook.flakeInterval(2),
                "stage 3 does not shed more skin than stage 2");
        helper.assertTrue(D4CMummyLook.tint(0) == 0xFFFFFFFF, "a clear body is tinted");
        for (int stage = 1; stage <= D4CMummyLook.MAX_STAGE; stage++) {
            int now = D4CMummyLook.tint(stage);
            int before = D4CMummyLook.tint(stage - 1);
            for (int shift = 0; shift <= 16; shift += 8) {
                helper.assertTrue((now >> shift & 255) < (before >> shift & 255),
                        "the tint of stage " + stage + " is not darker in every channel");
            }
            helper.assertTrue((now >> 16 & 255) > (now >> 8 & 255) && (now >> 8 & 255) > (now & 255),
                    "the tint of stage " + stage + " is not a warm leather colour");
        }
        helper.succeed();
    }

    // ------------------------------------------------------------------ what is dried

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_mummy_look")
    public static void theBodyIsDriedAndItsEquipmentKept(GameTestHelper helper) {
        String ns = "minecraft";
        String zombie = "textures/entity/zombie/zombie.png";
        for (String body : D4CMummyRouting.SWAPPED) {
            helper.assertTrue(D4CMummyRouting.route(body, true, ns, zombie, false, false) == Route.SWAP,
                    body + " is not swapped for the dried copy");
        }
        expect(helper, Route.SWAP, "jojo_clothes", true, "jojo_rotp_clothes", "textures/clothes/jotaro_p3_manga.png", false);
        expect(helper, Route.SWAP, "jojo_skin_overlay", true, "jojo_ripples", "textures/entity/biped/sated_zombie.png", false);
        expect(helper, Route.PASS, "armor_cutout_no_cull", true, ns, "textures/models/armor/iron_layer_1.png", false);
        expect(helper, Route.PASS, "eyes", true, ns, "textures/entity/spider_eyes.png", false);
        expect(helper, Route.PASS, "energy_swirl", true, ns, "textures/entity/creeper/creeper_armor.png", false);
        expect(helper, Route.PASS, "entity_cutout", true, ns, "textures/atlas/blocks.png", true);
        expect(helper, Route.PASS, "text", false, ns, "textures/font/ascii.png", false);
        expect(helper, Route.PASS, "lines", false, null, null, false);
        expect(helper, Route.PASS, "entity_cutout_no_cull", true, D4CMummyRouting.DRIED_NAMESPACE,
                D4CMummyRouting.driedPath(2, ns, zombie), false);
        expect(helper, Route.TINT, "a_custom_model_type", true, null, null, false);
        expect(helper, Route.TINT, "entity_cutout_no_cull", true, null, null, false);
        expect(helper, Route.TINT, "a_custom_model_type", true, ns, zombie, false);
        helper.assertTrue(!D4CMummyRouting.wraps(0, false, false), "a clear body is wrapped");
        for (int stage = 1; stage <= D4CMummyLook.MAX_STAGE; stage++) {
            helper.assertTrue(D4CMummyRouting.wraps(stage, false, false), "stage " + stage + " is not wrapped");
            helper.assertTrue(!D4CMummyRouting.wraps(stage, true, false), "a phantom of a moment is wrapped");
            helper.assertTrue(!D4CMummyRouting.wraps(stage, false, true), "the core's mask pass is wrapped");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT + 20, batch = "d4c_mummy_stage")
    public static void theSyncedStageChoosesTheLook(GameTestHelper helper) {
        Husk vessel = helper.spawnWithNoFreeWill(EntityType.HUSK, 1, 2, 1);
        try {
            Set<String> paths = new HashSet<>();
            for (int stage = 0; stage <= D4CMummyLook.MAX_STAGE; stage++) {
                D4CMummificationClient.apply(vessel, stage);
                int seen = D4CMummificationClient.stage(vessel);
                helper.assertTrue(seen == stage, "the vessel reads stage " + seen + " after stage " + stage);
                helper.assertTrue(D4CMummyRouting.wraps(seen, false, false) == stage > 0,
                        "stage " + stage + " is drawn " + (stage > 0 ? "clear" : "mummified"));
                helper.assertTrue(D4CMummyLook.clockRate(seen) == D4CMummyLook.clockRate(stage),
                        "stage " + stage + " has another clock");
                if (stage > 0) {
                    paths.add(D4CMummyRouting.driedPath(seen, "minecraft", "textures/entity/zombie/husk.png"));
                }
            }
            helper.assertTrue(paths.size() == D4CMummyLook.MAX_STAGE, "two stages share a dried copy: " + paths);
            D4CMummificationClient.apply(vessel, 0);
            helper.assertTrue(!D4CMummyRouting.wraps(D4CMummificationClient.stage(vessel), false, false),
                    "the look stays after the stage is cleared");
        }
        finally {
            vessel.discard();
        }
        helper.succeed();
    }

    // Gate 2026-11-25: stage 4 is the dried corpse, a clear step past stage 3 and still leather, not a grey statue.
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_mummy_look")
    public static void theCorpseIsClearlyDarkerAndMoreCrackedThanStageThreeAndStaysLeather(GameTestHelper helper) {
        for (int[] f : FIXTURES) {
            int[] tex = fixture(f[0], f[1], f[2]);
            int[] three = D4CMummyLook.dry(tex, f[0], f[1], 3);
            int[] four = D4CMummyLook.dry(tex, f[0], f[1], 4);
            double ratio = meanLuma(four) / meanLuma(three);
            helper.assertTrue(ratio <= 0.70, "fixture " + f[2] + ": the corpse is only " + ratio
                    + " as bright as stage 3; it must be clearly darker (at most 0.70)");
            int cracksThree = count(D4CMummyLook.fissureTexels(f[0], f[1], 3));
            int cracksFour = count(D4CMummyLook.fissureTexels(f[0], f[1], 4));
            helper.assertTrue(cracksFour >= 2 * Math.max(1, cracksThree), "fixture " + f[2] + ": the corpse has "
                    + cracksFour + " cracked texels against " + cracksThree + " at stage 3; it needs twice as many");
            double[] colour = meanColour(four);
            helper.assertTrue(colour[0] > colour[1] && colour[1] > colour[2] && colour[0] - colour[2] >= 0.08,
                    "fixture " + f[2] + ": the corpse is not leather but " + java.util.Arrays.toString(colour));
        }
        helper.succeed();
    }

    // Gate 2026-11-25: crack cells are the same size in texels on every texture (so a texture twice as wide has twice
    // as many per side) and crack width grows with the texture's size relative to 64 x 64. Flat colour, like a maid's
    // dress, where only the cracks show.
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_mummy_look")
    public static void crackDensityAndWidthFollowTheTextureSize(GameTestHelper helper) {
        helper.assertTrue(D4CMummyLook.texelScale(13) == 1 && D4CMummyLook.texelScale(64) == 1
                && D4CMummyLook.texelScale(128) == 2 && D4CMummyLook.cellSize(13) == D4CMummyLook.CELL
                && D4CMummyLook.cellSize(128) == D4CMummyLook.CELL,
                "up to 128 wide, the texel scale is not the texture width over 64 or the cell not 9 texels");
        for (int stage = 2; stage <= D4CMummyLook.MAX_STAGE; stage++) {
            boolean[] small = D4CMummyLook.fissureTexels(64, 64, stage);
            boolean[] large = D4CMummyLook.fissureTexels(128, 128, stage);
            double shareSmall = count(small) / (64.0 * 64.0);
            double shareLarge = count(large) / (128.0 * 128.0);
            double ratio = shareLarge / shareSmall;
            helper.assertTrue(ratio >= 1.5 && ratio <= 2.6, "stage " + stage + ": a 128 texture cracks " + shareLarge
                    + " of its texels against " + shareSmall + " at 64; with cracks twice as wide it must be 1.5-2.6x");
            double windowsSmall = crackedWindows(small, 64, 64);
            double windowsLarge = crackedWindows(large, 128, 128);
            helper.assertTrue(windowsLarge >= windowsSmall - 0.05, "stage " + stage + ": " + windowsLarge
                    + " of the 8x8 patches of a 128 texture are cracked against " + windowsSmall + " at 64");
            int[] flat = new int[128 * 128];
            java.util.Arrays.fill(flat, 0xFFB03030);
            int[] dried = D4CMummyLook.dry(flat, 128, 128, stage);
            int plain = -1;
            for (int i = 0; i < dried.length && plain == -1; i++) {
                plain = large[i] ? -1 : i;
            }
            for (int i = 0; i < dried.length; i++) {
                helper.assertTrue(large[i] == (dried[i] != dried[plain]), "stage " + stage + ": texel " + i
                        + " of a flat 128 texture is " + (large[i] ? "cracked but not darker" : "darker but not cracked"));
            }
        }
        helper.assertTrue(crackedWindows(D4CMummyLook.fissureTexels(128, 128, 4), 128, 128) >= 0.95,
                "a face-sized patch of a 128 corpse texture is left without a crack");
        helper.succeed();
    }

    // Gate 2026-11-25 (HD cap): a texture wider than 128 is an HD pack. Its cells grow by width/128 and its crack width
    // multiplier stops at 2, so a 256 or 512 sheet cracks each face-sized patch (8 model units, 8 x width/128 texels)
    // as often as a 128 sheet does, within 25 %, and never cracks more of its texels. Up to 128 wide, v2 is unchanged:
    // the reference hashes (64x64, 64x32, 128x128, 13x7) pin that byte for byte.
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_mummy_look")
    public static void anHdTextureCracksLikeTheSheetItUpscales(GameTestHelper helper) {
        helper.assertTrue(D4CMummyLook.texelScale(256) == 2 && D4CMummyLook.texelScale(512) == 2
                && D4CMummyLook.cellSize(256) == 2 * D4CMummyLook.CELL
                && D4CMummyLook.cellSize(512) == 4 * D4CMummyLook.CELL,
                "an HD pack's cells are not 9 x width/128 texels or its crack width is not capped at 2");
        for (int stage = 2; stage <= D4CMummyLook.MAX_STAGE; stage++) {
            boolean[] base = D4CMummyLook.fissureTexels(128, 128, stage);
            double patches = crackedWindows(base, 128, 128, 8);
            double share = count(base) / (128.0 * 128.0);
            for (int size : new int[] {256, 512}) {
                boolean[] hd = D4CMummyLook.fissureTexels(size, size, stage);
                double hdPatches = crackedWindows(hd, size, size, 8 * size / 128);
                double hdShare = count(hd) / ((double) size * size);
                helper.assertTrue(Math.abs(hdPatches - patches) <= 0.25 * patches, "stage " + stage + ": " + hdPatches
                        + " of the face patches of a " + size + " texture crack against " + patches + " at 128");
                helper.assertTrue(hdShare <= 1.25 * share, "stage " + stage + ": a " + size + " texture cracks "
                        + hdShare + " of its texels against " + share + " at 128");
            }
        }
        helper.succeed();
    }

    // Gate 2026-11-25: a held or worn item with its own entity texture (trident, shield, banner, item renderers) and a
    // worn head keep their textures; the body around them still dries.
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_mummy_look")
    public static void heldAndWornItemsKeepTheirOwnTextures(GameTestHelper helper) {
        String[][] equipment = {
            {"entity_solid", "textures/entity/trident.png"},
            {"entity_cutout_no_cull_z_offset", "textures/entity/skeleton/skeleton.png"},
            {"entity_translucent", "textures/entity/player/wide/alex.png"},
            {"entity_cutout", "textures/entity/conduit/base.png"}};
        String body = "textures/entity/zombie/zombie.png";
        helper.assertTrue(!D4CMummyEquipment.active(), "fixture: an equipment scope is open");
        for (String[] item : equipment) {
            helper.assertTrue(D4CMummyRouting.route(item[0], true, "minecraft", item[1], false, false) == Route.SWAP,
                    "fixture: " + item[1] + " would not dry outside an item at all");
        }
        Route[] inside = new Route[equipment.length];
        Route[] nested = new Route[1];
        D4CMummyEquipment.around(() -> {
            for (int i = 0; i < equipment.length; i++) {
                inside[i] = D4CMummyRouting.route(equipment[i][0], true, "minecraft", equipment[i][1], false,
                        D4CMummyEquipment.active());
            }
            D4CMummyEquipment.around(() -> {});
            nested[0] = D4CMummyRouting.route("entity_solid", true, "minecraft", equipment[0][1], false,
                    D4CMummyEquipment.active());
        });
        for (int i = 0; i < equipment.length; i++) {
            helper.assertTrue(inside[i] == Route.PASS, equipment[i][1] + " dried while its item rendered: " + inside[i]);
        }
        helper.assertTrue(nested[0] == Route.PASS, "an item drawn inside another item closed the outer item's scope");
        helper.assertTrue(!D4CMummyEquipment.active() && D4CMummyRouting.route("entity_cutout_no_cull", true,
                "minecraft", body, false, D4CMummyEquipment.active()) == Route.SWAP,
                "the body did not dry again after its held item");
        try {
            D4CMummyEquipment.around(() -> {
                throw new IllegalStateException("an item renderer failed");
            });
        }
        catch (IllegalStateException expected) {
            // the scope must still close
        }
        helper.assertTrue(!D4CMummyEquipment.active(), "a failing item renderer left the vessel's equipment scope open");
        helper.succeed();
    }

    // ------------------------------------------------------------------ the cache of dried copies

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_mummy_look")
    public static void aTextureIsDriedOnceAndReused(GameTestHelper helper) {
        Recorder backend = new Recorder();
        backend.add("minecraft:zombie", 64, 64);
        D4CMummyTextureCache<String> cache = new D4CMummyTextureCache<>(backend, Runnable::run);
        String first = cache.get("minecraft", "zombie", 2, 0);
        helper.assertTrue(first != null && first.equals("rotp_d4c:" + D4CMummyRouting.driedPath(2, "minecraft", "zombie")),
                "the dried copy is not ready on first use: " + first);
        for (long tick = 1; tick < 100; tick++) {
            helper.assertTrue(first.equals(cache.get("minecraft", "zombie", 2, tick)), "another copy at tick " + tick);
        }
        helper.assertTrue(backend.reads == 1 && backend.uploads.size() == 1,
                "read " + backend.reads + " and uploaded " + backend.uploads.size() + " times for one copy");
        String deeper = cache.get("minecraft", "zombie", 3, 100);
        helper.assertTrue(deeper != null && !deeper.equals(first) && backend.uploads.size() == 2,
                "stage 3 did not get its own copy");
        helper.assertTrue(java.util.Arrays.equals(backend.uploaded.get(deeper),
                D4CMummyLook.dry(backend.texels("minecraft:zombie"), 64, 64, 3)), "the copy is not the dried texels");
        helper.assertTrue(cache.get("minecraft", "zombie", 0, 101) == null, "a clear body asked for a copy");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_mummy_look")
    public static void aTextureNotLoadedYetIsAskedAgainLater(GameTestHelper helper) {
        Recorder backend = new Recorder();
        D4CMummyTextureCache<String> cache = new D4CMummyTextureCache<>(backend, Runnable::run);
        int retry = D4CMummyTextureCache.RETRY_TICKS;
        helper.assertTrue(cache.get("tlm", "skin", 1, 0) == null && backend.reads == 0,
                "a texture that is not registered was read");
        backend.identities.put("tlm:skin", new Object());
        backend.notUploaded.add("tlm:skin");
        helper.assertTrue(cache.get("tlm", "skin", 1, retry - 1) == null && backend.reads == 0,
                "the texture was asked again within " + retry + " ticks");
        helper.assertTrue(cache.get("tlm", "skin", 1, retry) == null && backend.reads == 1,
                "the registered texture was not read after " + retry + " ticks");
        backend.notUploaded.clear();
        backend.add("tlm:skin", 32, 32);
        helper.assertTrue(cache.get("tlm", "skin", 1, 2 * retry - 1) == null && backend.reads == 1,
                "the texture was read again within " + retry + " ticks");
        String later = cache.get("tlm", "skin", 1, 2 * retry);
        helper.assertTrue(later != null && backend.reads == 2, "the texture was not dried once it was uploaded");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_mummy_look")
    public static void anUnreadableOrHugeTextureKeepsTheTint(GameTestHelper helper) {
        Recorder backend = new Recorder();
        backend.identities.put("x:broken", new Object());
        backend.unreadable.add("x:broken");
        backend.add("x:huge", D4CMummyTextureCache.MAX_SIZE * 2, 16);
        D4CMummyTextureCache<String> cache = new D4CMummyTextureCache<>(backend, Runnable::run);
        for (long tick = 0; tick < 3 * D4CMummyTextureCache.RETRY_TICKS; tick++) {
            helper.assertTrue(cache.get("x", "broken", 2, tick) == null && cache.get("x", "huge", 2, tick) == null,
                    "a copy of an unreadable or huge texture");
        }
        helper.assertTrue(backend.reads == 2 && backend.uploads.isEmpty(),
                "the failed textures were read " + backend.reads + " times");
        helper.assertTrue(cache.state("x", "broken", 2) == State.FAILED && cache.state("x", "huge", 2) == State.FAILED,
                "a failed texture is not marked");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_mummy_look")
    public static void copiesAreReleasedOnceNoVesselIsDrawnAndOnReload(GameTestHelper helper) {
        Recorder backend = new Recorder();
        backend.add("minecraft:villager", 64, 64);
        backend.add("minecraft:zombie", 64, 64);
        D4CMummyTextureCache<String> cache = new D4CMummyTextureCache<>(backend, Runnable::run);
        String villager = cache.get("minecraft", "villager", 1, 0);
        String zombie = cache.get("minecraft", "zombie", 4, 0);
        cache.get("minecraft", "zombie", 4, 300);
        cache.tick(D4CMummyTextureCache.IDLE_TICKS - 1);
        helper.assertTrue(backend.released.isEmpty() && cache.size() == 2, "a copy in use was released");
        cache.tick(D4CMummyTextureCache.IDLE_TICKS);
        helper.assertTrue(backend.released.equals(List.of(backend.texture(villager))) && cache.size() == 1,
                "the copy no vessel used for " + D4CMummyTextureCache.IDLE_TICKS + " ticks was not released: "
                        + backend.released);
        cache.tick(300 + D4CMummyTextureCache.IDLE_TICKS);
        helper.assertTrue(cache.size() == 0 && backend.released.contains(backend.texture(zombie)),
                "a copy stays after the last vessel recovered");
        cache.get("minecraft", "villager", 2, 2000);
        cache.get("minecraft", "zombie", 3, 2000);
        cache.clear();
        helper.assertTrue(cache.size() == 0 && backend.released.size() == 4, "the reload kept a copy: " + backend.released);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_mummy_look")
    public static void aReplacedTextureIsDriedAgainWhileTheOldCopyIsDrawn(GameTestHelper helper) {
        Recorder backend = new Recorder();
        backend.add("player:skin", 64, 64);
        ArrayDeque<Runnable> queued = new ArrayDeque<>();
        D4CMummyTextureCache<String> cache = new D4CMummyTextureCache<>(backend, queued::add);
        helper.assertTrue(cache.get("player", "skin", 2, 0) == null && cache.state("player", "skin", 2) == State.DRYING,
                "the copy is not dried on the worker");
        queued.poll().run();
        String id = cache.get("player", "skin", 2, 1);
        String first = backend.texture(id);
        helper.assertTrue(id != null && first != null, "the dried copy was not uploaded");
        backend.identities.put("player:skin", new Object());
        helper.assertTrue(id.equals(cache.get("player", "skin", 2, 2)) && cache.state("player", "skin", 2) == State.DRYING
                && backend.reads == 2, "the replaced texture is not dried again, or its old copy is not drawn meanwhile");
        queued.poll().run();
        cache.tick(3);
        helper.assertTrue(id.equals(cache.get("player", "skin", 2, 4)) && backend.uploads.size() == 2
                && backend.released.isEmpty() && !first.equals(backend.texture(id)),
                "the new copy did not take the old one's place: " + backend.uploads + " released " + backend.released);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_mummy_look")
    public static void theLeastRecentCopyGoesBeyondCapacityAndLateWorkIsDropped(GameTestHelper helper) {
        Recorder backend = new Recorder();
        int over = D4CMummyTextureCache.CAPACITY + 1;
        for (int i = 0; i <= over; i++) {
            backend.add("m:t" + i, 8, 8);
        }
        D4CMummyTextureCache<String> cache = new D4CMummyTextureCache<>(backend, Runnable::run);
        String oldest = cache.get("m", "t0", 1, 0);
        for (int i = 1; i <= over; i++) {
            cache.get("m", "t" + i, 1, i);
        }
        helper.assertTrue(backend.released.isEmpty(), "a copy was released within a frame");
        cache.tick(over + 1);
        helper.assertTrue(cache.size() == D4CMummyTextureCache.CAPACITY && backend.released.size() == 2
                && backend.released.get(0).equals(backend.texture(oldest)),
                "beyond capacity the least recent copy did not go first: " + cache.size() + " " + backend.released);
        ArrayDeque<Runnable> queued = new ArrayDeque<>();
        D4CMummyTextureCache<String> async = new D4CMummyTextureCache<>(backend, queued::add);
        helper.assertTrue(async.get("m", "t0", 2, 0) == null && async.state("m", "t0", 2) == State.DRYING,
                "the copy is not dried on the worker");
        async.clear();
        int uploads = backend.uploads.size();
        queued.forEach(Runnable::run);
        async.tick(1);
        helper.assertTrue(backend.uploads.size() == uploads && async.size() == 0,
                "a copy dried before the reload was uploaded after it");
        helper.succeed();
    }

    // ------------------------------------------------------------------ fixtures

    private static void expect(GameTestHelper helper, Route route, String name, boolean entityFormat, String namespace,
            String path, boolean atlas) {
        Route got = D4CMummyRouting.route(name, entityFormat, namespace, path, atlas, false);
        helper.assertTrue(got == route, name + " (" + namespace + ":" + path + ") routes " + got + ", not " + route);
    }

    private static final class Recorder implements D4CMummyTextureCache.Backend<String> {
        final Map<String, Object> identities = new HashMap<>();
        final Map<String, int[]> texels = new HashMap<>();
        final Map<String, int[]> sizes = new HashMap<>();
        final Set<String> unreadable = new HashSet<>();
        final Set<String> notUploaded = new HashSet<>();
        final List<String> uploads = new ArrayList<>();
        final Map<String, int[]> uploaded = new HashMap<>();
        final List<String> released = new ArrayList<>();
        final Map<String, String> byDried = new HashMap<>();
        int reads;

        void add(String id, int width, int height) {
            identities.putIfAbsent(id, new Object());
            sizes.put(id, new int[] {width, height});
            texels.put(id, fixture(width, height, id.hashCode()));
        }

        int[] texels(String id) {
            return texels.get(id);
        }

        String texture(String driedId) {
            return byDried.get(driedId);
        }

        @Override
        public Object identity(String id) {
            return identities.get(id);
        }

        @Override
        public Image read(String id) throws IOException {
            reads++;
            if (unreadable.contains(id)) {
                throw new IOException("unreadable " + id);
            }
            if (notUploaded.contains(id) || !sizes.containsKey(id)) {
                return null;
            }
            int[] size = sizes.get(id);
            return new Image(size[0], size[1], texels.get(id));
        }

        @Override
        public String upload(String driedId, Image image) {
            String texture = driedId + "#" + uploads.size();
            uploads.add(texture);
            uploaded.put(driedId, image.argb());
            byDried.put(driedId, texture);
            return texture;
        }

        @Override
        public void release(String driedId, String texture) {
            released.add(texture);
        }
    }

    // the reference's synthetic skin-like texture: 16 palette regions with noise, one clear, one half-clear
    static int[] fixture(int width, int height, long seed) {
        int[] palette = {0xC69680, 0x00A8A8, 0x3A3A8C, 0x4A2E1C, 0x6A8C3C, 0xB0B0B0, 0x2A2A2A, 0xE0D0A0,
            0x8C1C1C, 0xF0F0F0, 0x1C5A8C, 0xA06030, 0x7A4A8A, 0x5AA05A, 0x303060, 0x000000};
        long s = seed & 0x7FFFFFFFL;
        int[] out = new int[width * height];
        int i = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int region = (x * 4) / width + 4 * ((y * 4) / height);
                int base = palette[region];
                int p = 0;
                for (int shift = 16; shift >= 0; shift -= 8) {
                    s = (s * 1103515245L + 12345L) & 0x7FFFFFFFL;
                    int v = (base >> shift & 255) + (int) (s % 33) - 16;
                    p |= Math.max(0, Math.min(255, v)) << shift;
                }
                int alpha = region == 15 ? 0 : region == 14 ? 128 : 255;
                out[i++] = alpha << 24 | p;
            }
        }
        return out;
    }

    private static String digest(int[] argb) {
        ByteBuffer bytes = ByteBuffer.allocate(argb.length * 4);
        for (int p : argb) {
            bytes.putInt(p);
        }
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes.array()));
        }
        catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static double meanLuma(int[] argb) {
        double total = 0.0;
        int count = 0;
        for (int p : argb) {
            if (p >>> 24 > 0) {
                total += ((p >> 16 & 255) * 0.2126 + (p >> 8 & 255) * 0.7152) + (p & 255) * 0.0722;
                count++;
            }
        }
        return total / count / 255.0;
    }

    // mean angle between the texels' colours and the leather ramp's middle: the body's own colours drain to it
    private static double angleToLeather(int[] argb) {
        double[] mid = {0.495, 0.41, 0.30};
        double midLength = Math.sqrt(mid[0] * mid[0] + mid[1] * mid[1] + mid[2] * mid[2]);
        double total = 0.0;
        int count = 0;
        for (int p : argb) {
            double r = (p >> 16 & 255) / 255.0;
            double g = (p >> 8 & 255) / 255.0;
            double b = (p & 255) / 255.0;
            double length = Math.sqrt(r * r + g * g + b * b);
            if (p >>> 24 > 0 && length > 0.0) {
                double cos = (r * mid[0] + g * mid[1] + b * mid[2]) / (length * midLength);
                total += Math.acos(Math.max(-1.0, Math.min(1.0, cos)));
                count++;
            }
        }
        return total / count;
    }

    private static double[] meanColour(int[] argb) {
        double[] sum = new double[3];
        int count = 0;
        for (int p : argb) {
            if (p >>> 24 > 0) {
                sum[0] += (p >> 16 & 255) / 255.0;
                sum[1] += (p >> 8 & 255) / 255.0;
                sum[2] += (p & 255) / 255.0;
                count++;
            }
        }
        return new double[] {sum[0] / count, sum[1] / count, sum[2] / count};
    }

    // share of the 8x8 patches (a face on a model of one texel per unit) with at least one crack
    private static double crackedWindows(boolean[] cracked, int width, int height) {
        return crackedWindows(cracked, width, height, 8);
    }

    private static double crackedWindows(boolean[] cracked, int width, int height, int side) {
        int windows = 0;
        int hit = 0;
        for (int y = 0; y + side <= height; y += side) {
            for (int x = 0; x + side <= width; x += side) {
                windows++;
                boolean any = false;
                for (int j = 0; j < side && !any; j++) {
                    for (int i = 0; i < side && !any; i++) {
                        any = cracked[(y + j) * width + x + i];
                    }
                }
                hit += any ? 1 : 0;
            }
        }
        return (double) hit / windows;
    }

    private static int count(boolean[] values) {
        int n = 0;
        for (boolean v : values) {
            n += v ? 1 : 0;
        }
        return n;
    }
}
