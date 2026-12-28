package rotp.addons.twoh.client.overwrite.fx;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import org.joml.Vector3f;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.canonfx.refvideo.EraseTwirl;
import rotp.addons.twoh.client.canonfx.refvideo.RefTwirls;
import rotp.addons.twoh.client.overwrite.fx.FrozenMesh.Vertex;
import rotp.addons.twoh.net.AnnihilationPayload;

/**
 * Drives the three annihilations' client timeline, their merged twirls and the copy's geometry without loading a client
 * renderer on the game-test server. Times are ticks of the FX clock.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AnnihilationGameTests {
    private static final Vec3 FEET = new Vec3(4.25, 72, -3.75);

    private AnnihilationGameTests() {}

    /** The test's copier: records each copy and its pose; bounds as set. */
    private static final class Copies implements AnnihilationScene.Copier<String> {
        final List<String> made = new ArrayList<>();
        @Nullable AABB bounds;
        boolean fail;

        @Override
        public String copy(LivingEntity body, boolean keepPose, boolean last) {
            if (fail) return null;
            String copy = (keepPose ? "lying#" : "living#") + body.getId();
            made.add(copy);
            return copy;
        }

        @Override
        public AABB bounds(String copy) {
            return bounds;
        }
    }

    @GameTest(template = "empty")
    public static void annihilationKillHoldsCorpseThenTwirls(GameTestHelper helper) {
        RefTwirls.clear();
        try {
            var level = helper.getLevel();
            var copies = new Copies();
            var scene = new AnnihilationScene<>(copies);
            var body = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(1, 2, 1));
            var fx = payload(body, AnnihilationPayload.KILL, 50, -1, FEET);
            var picture = scene.start(level, body, fx, 1000);
            helper.assertTrue(picture != null && copies.made.isEmpty() && picture.start == AnnihilationScene.UNSET,
                    "A kill was copied or twirled before its hold");
            body.setHealth(0F);
            for (long t : new long[] {1000, 1020, 1049}) {
                helper.assertTrue(scene.tick(level, t).isEmpty() && RefTwirls.twirls().isEmpty(),
                        "A region or soul appeared during the kill's hold at " + t);
                helper.assertTrue(!scene.hides(body) && scene.suppresses(body, EntityEvent.POOF),
                        "Vanilla's death fall must show and its puff must not, at " + t);
            }
            scene.tick(level, 1050);
            helper.assertTrue(picture.start == 1050 && picture.twirl != null && RefTwirls.twirls().size() == 1,
                    "The twirl did not begin when the hold ended");
            helper.assertValueEqual(copies.made, List.of("lying#" + body.getId()), "corpse copied where it lies");
            helper.assertTrue(scene.hides(body), "The corpse copied at the hold's end stayed drawn by vanilla");
            Vec3 camera = picture.feet.add(0, 1, 5);
            for (double t = 1051; t <= 1054; t++) {
                var regions = RefTwirls.regions(camera, t, RefTwirls.Twirl::feet, -1);
                helper.assertTrue(regions.size() == 1 && regions.getFirst().strength() == 1.0,
                        "No full twist at age " + (t - 1050));
                helper.assertTrue(AnnihilationTimeline.scale(picture.age(t)) == 1F
                        && AnnihilationTimeline.drawn(picture.age(t)), "The corpse shrank early at age " + (t - 1050));
            }
            float shrinking = AnnihilationTimeline.scale(picture.age(1055.5));
            helper.assertTrue(shrinking > 0F && shrinking < 1F, "No collapse at age 5.5: " + shrinking);
            helper.assertTrue(!AnnihilationTimeline.drawn(picture.age(1057)), "The corpse outlived the vanish");
            helper.assertTrue(RefTwirls.regions(camera, 1057, RefTwirls.Twirl::feet, -1).getFirst().strength() == 1.0,
                    "The ground stopped twisting when the body went");
            double unwinding = RefTwirls.regions(camera, 1058, RefTwirls.Twirl::feet, -1).getFirst().strength();
            helper.assertTrue(unwinding > 0 && unwinding < 1, "No unwind at age 8: " + unwinding);
            helper.assertTrue(RefTwirls.regions(camera, 1059, RefTwirls.Twirl::feet, -1).isEmpty(),
                    "The twist outlived age 9");
            long seed = RefTwirls.seed(picture.twirl);
            helper.assertTrue(EraseTwirl.afterglow(seed, 8.9).strength() == 0 && EraseTwirl.afterglow(seed, 10).strength() > 0
                    && EraseTwirl.afterglow(seed, 26).strength() > 0 && EraseTwirl.afterglow(seed, 27).strength() == 0,
                    "The motes must linger from the end of the unwind (age 9) to age 27");
            scene.tick(level, 1056);
            helper.assertTrue(scene.pictures.size() == 1, "The picture ended before the vanish");
            scene.tick(level, 1057);
            helper.assertTrue(scene.pictures.isEmpty() && picture.geometry == null, "The picture outlived the vanish");
            scene.clear();
            helper.succeed();
        } finally {
            RefTwirls.clear();
        }
    }

    @GameTest(template = "empty")
    public static void annihilationKillCapturesOnLeaveOrHoldEnd(GameTestHelper helper) {
        RefTwirls.clear();
        try {
            var level = helper.getLevel();
            var copies = new Copies();
            var scene = new AnnihilationScene<>(copies);
            var flung = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(1, 2, 1));
            var lingering = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(5, 2, 5));
            var spared = helper.spawnWithNoFreeWill(EntityType.SHEEP, new BlockPos(9, 2, 9));
            var a = scene.start(level, flung, payload(flung, AnnihilationPayload.KILL, 50, -1, flung.position()), 0);
            var b = scene.start(level, lingering, payload(lingering, AnnihilationPayload.KILL, 50, -1,
                    lingering.position()), 0);
            var c = scene.start(level, spared, payload(spared, AnnihilationPayload.KILL, 50, -1, spared.position()), 0);
            flung.setHealth(0F);
            lingering.setHealth(0F);
            scene.tick(level, 1);
            helper.assertTrue(!scene.hides(flung) && !scene.hides(lingering) && copies.made.isEmpty(),
                    "A killed body was hidden or copied before it left");
            Vec3 landed = flung.position().add(1.5, 0, 0);
            flung.setPos(landed);
            flung.discard();
            scene.left(flung);
            scene.left(flung);
            helper.assertValueEqual(copies.made, List.of("lying#" + flung.getId()), "copies after the leave");
            helper.assertTrue(!a.pending && a.feet.equals(landed), "The leave copy did not move to where the body lay");
            scene.tick(level, 20);
            helper.assertTrue(!scene.hides(flung) && a.start == AnnihilationScene.UNSET,
                    "The removed body's twirl began before its hold ended");
            scene.tick(level, 50);
            helper.assertTrue(a.start == 50 && b.start == 50, "The holds did not end at 50");
            helper.assertValueEqual(copies.made, List.of("lying#" + flung.getId(), "lying#" + lingering.getId()),
                    "copies after the hold's end");
            helper.assertTrue(b.feet.equals(lingering.position()) && scene.hides(lingering),
                    "The corpse still in the level was not copied and masked at the hold's end");
            helper.assertTrue(c.start == AnnihilationScene.UNSET && !scene.hides(spared),
                    "A body whose death never came was twirled away");
            scene.tick(level, 70);
            helper.assertTrue(!scene.pictures.contains(c) && !scene.suppresses(spared, EntityEvent.POOF),
                    "A body that never died kept its picture or mask");
            scene.clear();
            helper.succeed();
        } finally {
            RefTwirls.clear();
        }
    }

    @GameTest(template = "empty")
    public static void annihilationEraseTwirlsLivingBodyAtOnce(GameTestHelper helper) {
        RefTwirls.clear();
        try {
            var level = helper.getLevel();
            var copies = new Copies();
            var scene = new AnnihilationScene<>(copies);
            var body = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(1, 2, 1));
            var picture = scene.start(level, body, payload(body, AnnihilationPayload.ERASE, 50, 3, FEET), 200);
            helper.assertTrue(picture != null && scene.hides(body) && picture.start == 200 && picture.twirl != null,
                    "An erase must hide the living body and begin its twirl on arrival, whatever hold it carries");
            helper.assertValueEqual(copies.made, List.of("living#" + body.getId()), "erase copy");
            helper.assertTrue(RefTwirls.region(picture.twirl, 200.5) != null, "No twirl at the living body");
            helper.assertTrue(AnnihilationTimeline.drawn(picture.age(206.9)) && !AnnihilationTimeline.drawn(picture.age(207)),
                    "The erased body must be gone at 7");
            for (long t = 200; t < 207; t++) {
                helper.assertTrue(scene.tick(level, t).isEmpty(), "An erase sent a soul");
            }
            helper.assertTrue(scene.pictures.size() == 1 && scene.hides(body), "The erase ended early");
            helper.assertTrue(scene.tick(level, 207).isEmpty() && scene.pictures.isEmpty(), "The erase outlived 7");
            scene.clear();
            helper.succeed();
        } finally {
            RefTwirls.clear();
        }
    }

    @GameTest(template = "empty")
    public static void annihilationExecutionAbsorbsSoulAtVanish(GameTestHelper helper) {
        RefTwirls.clear();
        try {
            var level = helper.getLevel();
            var copies = new Copies();
            var scene = new AnnihilationScene<>(copies);
            var body = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(1, 2, 1));
            var unowned = EntityType.ZOMBIE.create(level);
            var picture = scene.start(level, body, payload(body, AnnihilationPayload.EXECUTION, 0, 5, FEET), 300);
            scene.start(level, unowned, payload(unowned, AnnihilationPayload.EXECUTION, 0, -1, FEET.add(20, 0, 0)), 300);
            helper.assertTrue(picture != null && scene.hides(body) && picture.start == 300,
                    "An execution must twirl the living body at once");
            helper.assertValueEqual(copies.made, List.of("living#" + body.getId(), "living#" + unowned.getId()),
                    "execution copies");
            body.setHealth(0F);
            for (long t = 300; t < 307; t++) {
                helper.assertTrue(scene.tick(level, t).isEmpty(), "The soul left before the vanish at " + t);
            }
            var souls = scene.tick(level, 307);
            helper.assertTrue(souls.size() == 1 && souls.getFirst() == picture && picture.killerId == 5,
                    "Exactly the executed body's soul must leave toward its user at the vanish");
            for (long t = 308; t < 330; t++) {
                helper.assertTrue(scene.tick(level, t).isEmpty(), "A second soul left at " + t);
                helper.assertTrue(scene.hides(body) && scene.suppresses(body, EntityEvent.POOF),
                        "The natively dying original showed again at " + t);
            }
            var respawned = EntityType.ZOMBIE.create(level);
            respawned.setId(body.getId());
            respawned.setUUID(body.getUUID());
            helper.assertTrue(!scene.hides(respawned) && !scene.suppresses(respawned, EntityEvent.POOF),
                    "A respawn sharing the ID and UUID was masked");
            body.discard();
            scene.tick(level, 331);
            helper.assertTrue(!scene.hides(body) && !scene.suppresses(body, EntityEvent.POOF),
                    "The mask outlived the removal");
            scene.clear();
            helper.succeed();
        } finally {
            RefTwirls.clear();
        }
    }

    @GameTest(template = "empty")
    public static void annihilationClusterSharesOneTwirl(GameTestHelper helper) {
        RefTwirls.clear();
        try {
            var level = helper.getLevel();
            var copies = new Copies();
            var scene = new AnnihilationScene<>(copies);
            List<AnnihilationScene.Picture<String>> group = new ArrayList<>();
            double[] dx = {0, 1, 2};
            long[] at = {100, 101, 103};
            for (int i = 0; i < 3; i++) {
                var body = EntityType.PIG.create(level);
                group.add(scene.start(level, body, payload(body, AnnihilationPayload.EXECUTION, 0, 5,
                        FEET.add(dx[i], 0, 0)), at[i]));
            }
            var twirl = group.getFirst().twirl;
            for (var picture : group) {
                helper.assertTrue(picture.twirl == twirl && picture.start == 100 && picture.end() == 107,
                        "Bodies within 3 ticks and 3 blocks must share one twirl and vanish together");
            }
            helper.assertValueEqual(twirl.members().size(), 3, "group members");
            var late = EntityType.PIG.create(level);
            var afterwards = scene.start(level, late, payload(late, AnnihilationPayload.ERASE, 0, -1, FEET.add(1, 0, 0)), 104);
            var far = EntityType.PIG.create(level);
            var apart = scene.start(level, far, payload(far, AnnihilationPayload.ERASE, 0, -1, FEET.add(4.5, 0, 0)), 101);
            helper.assertTrue(afterwards.twirl != twirl && apart.twirl != twirl && afterwards.twirl != apart.twirl,
                    "A body 4 ticks late or 3.5 blocks from the group's centre joined it");

            Vec3 camera = FEET.add(0, 1, 6);
            double half = EntityType.PIG.create(level).getBbWidth() / 2.0;
            var region = RefTwirls.region(twirl, 106.0);
            AABB union = twirl.box(106.0);
            helper.assertTrue(near(union.minX, FEET.x - half) && near(union.maxX, FEET.x + 2 + half),
                    "The group's region does not cover every body: " + union);
            helper.assertTrue(near(region.centre().x, FEET.x + 1.0) && near(region.rx(), 1 + half + EraseTwirl.PAD),
                    "The region is not the union's: " + region);
            Vec3 centre = group.getFirst().centre(106.0);
            for (var picture : group) {
                helper.assertTrue(picture.centre(106.0).equals(centre), "A copy collapses toward its own centre");
            }
            helper.assertTrue(centre.equals(region.centre()), "Copies do not collapse into the twirl's centre");
            AABB before = twirl.box(103.0);
            helper.assertTrue(near(before.maxX, FEET.x + 1 + half), "The late joiner's growth popped in: " + before);
            helper.assertTrue(near(twirl.box(105.0).maxX, FEET.x + 2 + half), "The growth did not finish in two ticks");
            double halfway = twirl.box(104.0).maxX;
            helper.assertTrue(halfway > FEET.x + 1 + half + 0.1 && halfway < FEET.x + 2 + half - 0.1,
                    "No eased growth: " + halfway);
            helper.assertTrue(RefTwirls.regions(camera, 105.0, RefTwirls.Twirl::feet, -1).size() == 3,
                    "Expected one region per group");

            RefTwirls.clear();
            scene.clear();
            List<AnnihilationScene.Picture<String>> kills = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                var body = EntityType.PIG.create(level);
                kills.add(scene.start(level, body, payload(body, AnnihilationPayload.KILL, 50, -1, FEET.add(dx[i], 0, 0)),
                        i));
            }
            var distant = EntityType.PIG.create(level);
            var lone = scene.start(level, distant, payload(distant, AnnihilationPayload.KILL, 50, -1, FEET.add(0, 0, 3.5)),
                    0);
            scene.tick(level, 50);
            var kill = kills.getFirst().twirl;
            for (var picture : kills) {
                helper.assertTrue(picture.start == 50 && picture.twirl == kill,
                        "Kills due within 3 ticks must begin one twirl together");
            }
            helper.assertTrue(lone.start == 50 && lone.twirl != kill, "A kill 3.5 blocks away joined the barrage's twirl");
            scene.clear();
            helper.succeed();
        } finally {
            RefTwirls.clear();
        }
    }

    @GameTest(template = "empty")
    public static void annihilationLocalVictimSkipsOwnVortex(GameTestHelper helper) {
        RefTwirls.clear();
        try {
            var level = helper.getLevel();
            var scene = new AnnihilationScene<>(new Copies());
            var victim = EntityType.PIG.create(level);
            var other = EntityType.PIG.create(level);
            scene.start(level, victim, payload(victim, AnnihilationPayload.EXECUTION, 0, -1, FEET), 10);
            scene.start(level, other, payload(other, AnnihilationPayload.ERASE, 0, -1, FEET.add(30, 0, 0)), 10);
            Vec3 camera = FEET.add(0, 1.6, 0);
            helper.assertValueEqual(RefTwirls.regions(camera, 12.0, RefTwirls.Twirl::feet, victim.getId()).size(), 1,
                    "first-person victim's regions");
            helper.assertTrue(RefTwirls.regions(camera, 12.0, RefTwirls.Twirl::feet, victim.getId()).getFirst()
                    .centre().x > FEET.x + 20, "The victim's own vortex stayed in its first-person view");
            helper.assertValueEqual(RefTwirls.regions(camera, 12.0, RefTwirls.Twirl::feet, -1).size(), 2,
                    "third-person regions");
            helper.assertValueEqual(RefTwirls.regions(camera, 12.0, RefTwirls.Twirl::feet, other.getId() + 1000).size(), 2,
                    "an onlooker's regions");
            scene.clear();
            helper.succeed();
        } finally {
            RefTwirls.clear();
        }
    }

    @GameTest(template = "empty")
    public static void eraseTwirlTimingMatchesReference(GameTestHelper helper) {
        helper.assertTrue(EraseTwirl.warpStrength(0) == 0 && EraseTwirl.warpStrength(0.5) > 0
                && EraseTwirl.warpStrength(0.5) < 1, "The onset is not one tick");
        for (double t : new double[] {1, 2, 4, 6.5, 7}) {
            helper.assertTrue(EraseTwirl.warpStrength(t) == 1.0, "Not at full strength at " + t);
        }
        double unwind = EraseTwirl.warpStrength(8);
        helper.assertTrue(unwind > 0 && unwind < 1 && EraseTwirl.warpStrength(9) == 0 && EraseTwirl.warpStrength(12) == 0,
                "The unwind is not ticks 7 to 9");
        helper.assertTrue(EraseTwirl.collapseScale(0) == 1 && EraseTwirl.collapseScale(4) == 1
                && EraseTwirl.collapseScale(5.5) > 0 && EraseTwirl.collapseScale(5.5) < 1
                && EraseTwirl.collapseScale(7) == 0, "The collapse is not ticks 4 to 7");
        helper.assertTrue(AnnihilationTimeline.VANISH == 7 && EraseTwirl.ERASE_TICKS == 27
                && EraseTwirl.MERGE_TICKS == 3 && EraseTwirl.MERGE_BLOCKS == 3.0, "Timeline constants moved");
        helper.assertTrue(AnnihilationTimeline.hold(AnnihilationPayload.KILL, 50) == 50
                && AnnihilationTimeline.hold(AnnihilationPayload.ERASE, 50) == 0
                && AnnihilationTimeline.hold(AnnihilationPayload.EXECUTION, 50) == 0, "Only a kill may hold");
        helper.assertValueEqual(EraseTwirl.afterglow(9, 10).motes().length, 6, "mote count");
        helper.assertTrue(EraseTwirl.draws(FEET, 9, 8.9).isEmpty() && EraseTwirl.draws(FEET, 9, 27).isEmpty(),
                "The classic motes must show only from the end of the unwind (age 9) to age 27");
        // RA-43 (c): the twirl pass is drawn after the motes, so a mote shown while the ground still turns is turned too.
        for (double t = 0; t < EraseTwirl.ERASE_TICKS; t += 0.25) {
            helper.assertTrue(EraseTwirl.warpStrength(t) == 0
                    || EraseTwirl.afterglow(9, t).strength() == 0 && EraseTwirl.draws(FEET, 9, t).isEmpty(),
                    "The motes show while the ground still twists at age " + t);
        }
        helper.assertTrue(EraseTwirl.afterglow(9, 9.5).strength() > 0 && !EraseTwirl.draws(FEET, 9, 10).isEmpty(),
                "The motes do not start as soon as the ground has unwound");
        for (double t = 7; t < 27; t += 0.5) {
            for (var draw : EraseTwirl.draws(FEET, 9, t)) {
                helper.assertTrue(draw.at().distanceTo(FEET) < 1.5, "A classic mote left the body's place at " + t);
                for (int colour : draw.texels().values()) {
                    helper.assertTrue(colour == EraseTwirl.AFTERGLOW || colour == EraseTwirl.AFTERGLOW_CORE,
                            "An arc or other colour returned to the erase's motes: " + Integer.toHexString(colour));
                }
            }
        }

        RefTwirls.clear();
        try {
            var level = helper.getLevel();
            var copies = new Copies();
            copies.bounds = new AABB(-1.0, 0.0, -0.3, 1.0, 0.6, 0.3);
            var scene = new AnnihilationScene<>(copies);
            var body = EntityType.ZOMBIE.create(level);
            var lying = scene.start(level, body, payload(body, AnnihilationPayload.ERASE, 0, -1, FEET), 0);
            var region = RefTwirls.region(lying.twirl, 3.0);
            helper.assertTrue(near(region.rx(), 1.5) && near(region.ry(), 0.8) && near(region.centre().y, FEET.y + 0.33),
                    "The region does not follow the lying body's extent: " + region);
            var standing = EntityType.ZOMBIE.create(level);
            copies.bounds = null;
            var upright = scene.start(level, standing, payload(standing, AnnihilationPayload.ERASE, 0, -1,
                    FEET.add(40, 0, 0)), 0);
            var box = RefTwirls.region(upright.twirl, 3.0);
            helper.assertTrue(near(box.rx(), standing.getBbWidth() / 2 + 0.5) && near(box.ry(), standing.getBbHeight() / 2 + 0.5),
                    "Without a recorded extent the region must use the body's box: " + box);
            scene.clear();
            helper.succeed();
        } finally {
            RefTwirls.clear();
        }
    }

    @GameTest(template = "empty")
    public static void annihilationMeshTwistOnlyWithoutScreenPass(GameTestHelper helper) {
        RefTwirls.clear();
        try {
            var group = RefTwirls.erase(41, RefTwirls.box(FEET, 1.8, 0.6), 0);
            helper.assertTrue(!RefTwirls.meshTwist(group), "The body twisted before any frame was rendered");
            RefTwirls.nextFrame();
            RefTwirls.covered();
            RefTwirls.nextFrame();
            helper.assertTrue(!RefTwirls.meshTwist(group), "The body twisted although the pass drew the last frame");
            RefTwirls.nextFrame();
            helper.assertTrue(RefTwirls.meshTwist(group), "The body did not twist itself when the pass missed a frame");
            RefTwirls.covered();
            RefTwirls.nextFrame();
            helper.assertTrue(!RefTwirls.meshTwist(group), "The body kept twisting after the pass drew again");
        } finally {
            RefTwirls.clear();
        }

        var twist = new FrozenMesh.Twist(1.0, 1.0, 1.0, new Vector3f(1, 0, 0), new Vector3f(0, 1, 0));
        float[] centre = {2F, 3F, 4F};
        FrozenMesh.place(centre, 2F, 3F, 4F, 1F, twist);
        helper.assertTrue(centre[0] == 2F && centre[1] == 3F && centre[2] == 4F, "The centre moved");
        float[] edge = {3F, 3F, 4.5F};
        FrozenMesh.place(edge, 2F, 3F, 4F, 1F, twist);
        helper.assertTrue(edge[0] == 3F && edge[1] == 3F && edge[2] == 4.5F, "The region's edge moved");
        float[] inside = {2.5F, 3F, 4F};
        FrozenMesh.place(inside, 2F, 3F, 4F, 1F, twist);
        // the screen pass draws the body point where its source() samples it: the twist undoes that sampling exactly
        double[] sampled = EraseTwirl.source(inside[0] - 2F, inside[1] - 3F, 1.0, 1.0, 1.0, 0.0, EraseTwirl.MAX,
                EraseTwirl.POWER, EraseTwirl.PINCH);
        helper.assertTrue(Math.abs(sampled[0] - 0.5) < 1.0e-4 && Math.abs(sampled[1]) < 1.0e-4
                && Math.atan2(inside[1] - 3F, inside[0] - 2F) > 0.1 && inside[2] == 4F,
                "An interior point was not put where the screen pass draws it: " + inside[0] + ", " + inside[1]);
        float[] shrunk = {3F, 5F, 4F};
        FrozenMesh.place(shrunk, 2F, 3F, 4F, 0.5F, null);
        helper.assertTrue(shrunk[0] == 2.5F && shrunk[1] == 4F && shrunk[2] == 4F, "The collapse is not toward the centre");

        var mesh = new FrozenMesh<String>(1.4F);
        mesh.add("skin", point(0, 0), point(1, 0), point(1, 1), point(0, 1));
        var cells = mesh.layers.get("skin");
        helper.assertTrue(cells.size() > 4, "The face was not subdivided for the twist");
        for (var cell : cells) {
            Vertex a = cell.a();
            helper.assertTrue(a.x() == a.u() && a.y() == a.v() && a.z() == 0.5F && a.nz() == 1F
                    && a.light() == 0x00B00070 && a.color() == 0xFF8A6F5C, "Changed pose, UV, light or natural colour");
        }
        helper.assertValueEqual(mesh.bounds(), new AABB(0, 0, 0.5, 1, 1, 0.5), "recorded extent");
        helper.succeed();
    }

    /** RA-43 (b), rc-a-318: the quarter-size copy stood untwisted at tick 6; it must turn as the body did, in miniature. */
    @GameTest(template = "empty")
    public static void annihilationShrinkingCopyTwistsItself(GameTestHelper helper) {
        double rx = 0.8;
        double ry = 1.4;
        helper.assertTrue(EraseTwirl.copyTwist(rx, ry, 3.0, false) == null && EraseTwirl.copyTwist(rx, ry, 7.0, false) == null,
                "The whole copy, or none, twisted itself although the screen pass drew the frame");
        double[] missed = EraseTwirl.copyTwist(rx, ry, 3.0, true);
        helper.assertTrue(missed != null && missed[0] == rx && missed[1] == ry,
                "A missed frame no longer gives the copy the region's own twist");
        var right = new Vector3f(0.6F, 0, -0.8F);
        var up = new Vector3f(0, 1, 0);
        float[] centre = {2F, 3F, 4F};
        var whole = new FrozenMesh.Twist(rx, ry, 1.0, right, up);
        for (double t = 4.25; t < 7; t += 0.25) {
            float s = AnnihilationTimeline.scale(t);
            double[] axes = EraseTwirl.copyTwist(rx, ry, t, false);
            helper.assertTrue(axes != null && Math.abs(axes[0] - rx * s) < 1.0e-6 && Math.abs(axes[1] - ry * s) < 1.0e-6,
                    "The shrinking copy's twist is not the region's shrunk with it at tick " + t);
            var own = new FrozenMesh.Twist(axes[0], axes[1], 1.0, right, up);
            int moved = 0;
            int points = 0;
            for (int ring = 1; ring <= 4; ring++) {
                for (int k = 0; k < 8; k++) {
                    // a point of the body at normalised radius 0.2 x ring of the region, turned k eighths round
                    float a = (float) (0.2 * ring * Math.cos(k * Math.PI / 4) * rx);
                    float b = (float) (0.2 * ring * Math.sin(k * Math.PI / 4) * ry);
                    float[] p = {centre[0] + a * right.x(), centre[1] + b, centre[2] + a * right.z()};
                    float[] copy = p.clone();
                    FrozenMesh.place(copy, centre[0], centre[1], centre[2], s, own);
                    float[] body = p.clone();
                    FrozenMesh.place(body, centre[0], centre[1], centre[2], 1F, whole);
                    float[] still = p.clone();
                    FrozenMesh.place(still, centre[0], centre[1], centre[2], s, null);
                    for (int i = 0; i < 3; i++) {
                        helper.assertTrue(Math.abs(copy[i] - (centre[i] + s * (body[i] - centre[i]))) < 1.0e-4,
                                "The shrunk copy is not the twisted body in miniature at tick " + t);
                    }
                    points++;
                    double off = Math.sqrt(Math.pow(copy[0] - still[0], 2) + Math.pow(copy[1] - still[1], 2)
                            + Math.pow(copy[2] - still[2], 2));
                    if (off > 0.01 * s) {
                        moved++;
                    }
                }
            }
            helper.assertTrue(moved == points, "Only " + moved + " of " + points
                    + " points of the copy left their untwisted place at tick " + t);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void annihilationOutlivesRemovalWithoutMaskingRespawn(GameTestHelper helper) {
        RefTwirls.clear();
        try {
            var level = helper.getLevel();
            var scene = new AnnihilationScene<>(new Copies());
            var body = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(1, 2, 1));
            var replacement = EntityType.PIG.create(level);
            var fx = payload(body, AnnihilationPayload.ERASE, 0, -1, FEET);
            replacement.setId(body.getId());
            helper.assertTrue(scene.start(level, replacement, fx, 100) == null, "Network ID reuse captured another UUID");
            replacement.setUUID(body.getUUID());
            var picture = scene.start(level, body, fx, 100);
            helper.assertTrue(picture != null && scene.hides(body), "Original body remains visible");
            helper.assertTrue(scene.start(level, body, fx, 100) == null, "Repeated event added another body");
            body.discard();
            scene.tick(level, 103);
            helper.assertTrue(scene.pictures.size() == 1 && scene.pictures.getFirst() == picture
                    && ("living#" + body.getId()).equals(picture.geometry) && picture.feet.equals(fx.feet())
                    && picture.age(103.5) == 3.5, "Detached picture lost its pose, feet or timing");
            helper.assertTrue(!scene.hides(body) && !scene.hides(replacement), "Old mask survived removal");
            scene.tick(level, 107);
            helper.assertTrue(scene.pictures.isEmpty() && picture.geometry == null, "Picture outlived its vanish");
            helper.succeed();
        } finally {
            RefTwirls.clear();
        }
    }

    @GameTest(template = "empty")
    public static void annihilationUnloadsCapturedAndPendingBodies(GameTestHelper helper) {
        RefTwirls.clear();
        try {
            var level = helper.getLevel();
            var other = level.getServer().getLevel(Level.NETHER);
            helper.assertTrue(other != null && other != level, "Expected a second level");
            var copies = new Copies();
            var scene = new AnnihilationScene<>(copies);
            var first = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(1, 2, 1));
            var second = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(3, 2, 3));
            var captured = scene.start(level, first, payload(first, AnnihilationPayload.ERASE, 0, -1, FEET), 10);
            copies.fail = true;
            var pending = scene.start(level, second, payload(second, AnnihilationPayload.EXECUTION, 0, -1, FEET), 10);
            helper.assertTrue(!captured.pending && pending.pending && pending.capturable,
                    "A failed copy must wait for its one in-frame attempt");
            scene.copyLate(pending, second);
            helper.assertTrue(!pending.pending && pending.geometry == null, "The in-frame attempt was not the last");
            scene.unload(other);
            helper.assertTrue(scene.pictures.size() == 2 && scene.hides(first) && scene.hides(second),
                    "Unloading another level cleared the current world");
            scene.unload(level);
            helper.assertTrue(scene.isEmpty() && captured.geometry == null && captured.twirl == null
                    && !scene.hides(first) && !scene.suppresses(second, EntityEvent.POOF),
                    "Level unload retained a capture, a twirl or a death mask");
            copies.fail = false;
            var next = scene.start(level, first, payload(first, AnnihilationPayload.ERASE, 0, -1, FEET), 15);
            scene.enter(other);
            helper.assertTrue(!next.pending && scene.pictures.isEmpty() && !scene.hides(first),
                    "A dimension change carried a snapshot into the next level");
            scene.clear();
            helper.assertTrue(scene.isEmpty(), "Logout retained a level binding");
            helper.succeed();
        } finally {
            RefTwirls.clear();
        }
    }

    private static Vertex point(float x, float y) {
        return new Vertex(x, y, 0.5F, x, y, 0xFF8A6F5C, 0x00B00070, 0, 0, 1);
    }

    private static boolean near(double a, double b) {
        return Math.abs(a - b) < 1.0e-6;
    }

    private static AnnihilationPayload payload(LivingEntity body, byte kind, int hold, int killer, Vec3 feet) {
        return new AnnihilationPayload(body.getId(), body.getUUID(), body.level().dimension().location(), feet, hold,
                killer, kind);
    }
}
