package rotp.addons.twoh.client.overwrite.fx;

import java.util.ArrayList;
import java.util.List;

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
import rotp.addons.twoh.client.canonfx.TickCount;
import rotp.addons.twoh.client.overwrite.fx.FrozenMesh.Vertex;
import rotp.addons.twoh.net.AnnihilationPayload;

/**
 * Drives the three annihilations' client timeline and the copy's geometry without loading a client renderer on the game-test
 * server. How a body goes is PetalShowGameTests'. Times are ticks of the FX clock.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AnnihilationGameTests {
    private static final Vec3 FEET = new Vec3(4.25, 72, -3.75);

    private AnnihilationGameTests() {}

    /** The test's copier: records each copy and its pose. */
    private static final class Copies implements AnnihilationScene.Copier<String> {
        final List<String> made = new ArrayList<>();
        boolean fail;

        @Override
        public String copy(LivingEntity body, boolean keepPose, boolean last) {
            if (fail) return null;
            String copy = (keepPose ? "lying#" : "living#") + body.getId();
            made.add(copy);
            return copy;
        }
    }

    @GameTest(template = "empty")
    public static void annihilationKillHoldsCorpseThenGoes(GameTestHelper helper) {
        var level = helper.getLevel();
        var copies = new Copies();
        var scene = new AnnihilationScene<>(copies);
        var body = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(1, 2, 1));
        var fx = payload(body, AnnihilationPayload.KILL, 50, -1, FEET);
        var picture = scene.start(level, body, fx, 1000);
        helper.assertTrue(picture != null && copies.made.isEmpty() && picture.start == AnnihilationScene.UNSET,
                "A kill was copied or taken away before its hold");
        body.setHealth(0F);
        for (long t : new long[] {1000, 1020, 1049}) {
            helper.assertTrue(scene.tick(level, t).isEmpty() && picture.age(t) < 0,
                    "The body began to go, or a soul left, during the kill's hold at " + t);
            helper.assertTrue(!scene.hides(body) && scene.suppresses(body, EntityEvent.POOF),
                    "Vanilla's death fall must show and its puff must not, at " + t);
        }
        scene.tick(level, 1050);
        helper.assertTrue(picture.start == 1050 && picture.age(1050.5) == 0.5, "The body did not begin to go when the hold ended");
        helper.assertValueEqual(copies.made, List.of("lying#" + body.getId()), "corpse copied where it lies");
        helper.assertTrue(scene.hides(body), "The corpse copied at the hold's end stayed drawn by vanilla");
        helper.assertTrue(AnnihilationTimeline.drawn(picture.age(1056.9)) && !AnnihilationTimeline.drawn(picture.age(1057)),
                "The corpse must be gone at age 7");
        scene.tick(level, 1056);
        helper.assertTrue(scene.pictures.size() == 1, "The picture ended before the vanish");
        scene.tick(level, 1057);
        helper.assertTrue(scene.pictures.isEmpty() && picture.geometry == null, "The picture outlived the vanish");
        scene.clear();
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void annihilationKillCapturesOnLeaveOrHoldEnd(GameTestHelper helper) {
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
                "The removed body began to go before its hold ended");
        scene.tick(level, 50);
        helper.assertTrue(a.start == 50 && b.start == 50, "The holds did not end at 50");
        helper.assertValueEqual(copies.made, List.of("lying#" + flung.getId(), "lying#" + lingering.getId()),
                "copies after the hold's end");
        helper.assertTrue(b.feet.equals(lingering.position()) && scene.hides(lingering),
                "The corpse still in the level was not copied and masked at the hold's end");
        helper.assertTrue(c.start == AnnihilationScene.UNSET && !scene.hides(spared),
                "A body whose death never came was taken away");
        scene.tick(level, 70);
        helper.assertTrue(!scene.pictures.contains(c) && !scene.suppresses(spared, EntityEvent.POOF),
                "A body that never died kept its picture or mask");
        scene.clear();
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void annihilationEraseTakesLivingBodyAtOnce(GameTestHelper helper) {
        var level = helper.getLevel();
        var copies = new Copies();
        var scene = new AnnihilationScene<>(copies);
        var body = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(1, 2, 1));
        var picture = scene.start(level, body, payload(body, AnnihilationPayload.ERASE, 50, 3, FEET), 200);
        helper.assertTrue(picture != null && scene.hides(body) && picture.start == 200,
                "An erase must hide the living body and begin on arrival, whatever hold it carries");
        helper.assertValueEqual(copies.made, List.of("living#" + body.getId()), "erase copy");
        helper.assertTrue(AnnihilationTimeline.drawn(picture.age(206.9)) && !AnnihilationTimeline.drawn(picture.age(207)),
                "The erased body must be gone at 7");
        for (long t = 200; t < 207; t++) {
            helper.assertTrue(scene.tick(level, t).isEmpty(), "An erase sent a soul");
        }
        helper.assertTrue(scene.pictures.size() == 1 && scene.hides(body), "The erase ended early");
        helper.assertTrue(scene.tick(level, 207).isEmpty() && scene.pictures.isEmpty(), "The erase outlived 7");
        scene.clear();
        helper.succeed();
    }

    /**
     * A server below 20 ticks a second sets the client's clock back with each of its time packets, one every 20 of its ticks:
     * an erased body has to go as on a fast one, whenever that falls into its seven ticks.
     */
    @GameTest(template = "empty")
    public static void annihilationEndsOnTimeWhenTheServerSetsTheClockBack(GameTestHelper helper) {
        var level = helper.getLevel();
        var body = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(1, 2, 1));
        for (int pace : new int[] {18, 15, 10, 7}) {
            int setBack = 20 * 20 / pace - 20;
            for (int before = 1; before <= 7; before++) {
                String when = "At " + pace + " ticks a second, " + before + " ticks before a time packet: ";
                var count = new TickCount();
                long gameTime = 5_000;
                count.at(gameTime - 50);
                var scene = new AnnihilationScene<>(new Copies());
                var picture = scene.start(level, body, payload(body, AnnihilationPayload.ERASE, 0, -1, FEET), count.at(gameTime));
                int shown = 0;
                for (int tick = 1; !scene.pictures.isEmpty() && tick <= 30; tick++) {
                    gameTime += tick == before ? 1 - setBack : 1;
                    long now = count.at(gameTime);
                    helper.assertTrue(picture.age(now) >= 0 && (now - picture.start >= 7 || scene.hides(body)),
                            when + "the erased body stands there again at its tick " + tick);
                    scene.tick(level, now);
                    shown = tick;
                }
                helper.assertTrue(shown == 7 || shown == 8, when + "the body was gone after " + shown + " ticks");
                scene.clear();
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void annihilationExecutionAbsorbsSoulAtVanish(GameTestHelper helper) {
        var level = helper.getLevel();
        var copies = new Copies();
        var scene = new AnnihilationScene<>(copies);
        var body = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(1, 2, 1));
        var unowned = EntityType.ZOMBIE.create(level);
        var picture = scene.start(level, body, payload(body, AnnihilationPayload.EXECUTION, 0, 5, FEET), 300);
        scene.start(level, unowned, payload(unowned, AnnihilationPayload.EXECUTION, 0, -1, FEET.add(20, 0, 0)), 300);
        helper.assertTrue(picture != null && scene.hides(body) && picture.start == 300,
                "An execution must take the living body at once");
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
    }

    /** The owner, 2026-12-31: a body goes within its own outline to its own middle, whoever goes beside it. */
    @GameTest(template = "empty")
    public static void annihilationOfManyTakesEachByItself(GameTestHelper helper) {
        var level = helper.getLevel();
        var scene = new AnnihilationScene<>(new Copies());
        long[] at = {100, 101, 103};
        for (int i = 0; i < 3; i++) {
            var body = EntityType.PIG.create(level);
            var picture = scene.start(level, body, payload(body, AnnihilationPayload.EXECUTION, 0, 5, FEET.add(i, 0, 0)), at[i]);
            helper.assertTrue(picture.start == at[i] && picture.end() == at[i] + 7 && picture.feet.equals(FEET.add(i, 0, 0)),
                    "A body beside others did not begin and end by itself");
        }
        scene.clear();
        List<AnnihilationScene.Picture<String>> kills = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            var body = EntityType.PIG.create(level);
            kills.add(scene.start(level, body, payload(body, AnnihilationPayload.KILL, 50, -1, FEET.add(i, 0, 0)), i));
        }
        for (long t = 50; t < 53; t++) {
            scene.tick(level, t);
            for (int i = 0; i < 3; i++) {
                helper.assertValueEqual(kills.get(i).start, t >= 50 + i ? 50L + i : AnnihilationScene.UNSET,
                        "start of kill " + i + " at " + t);
            }
        }
        scene.clear();
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void annihilationHoldsOnlyKills(GameTestHelper helper) {
        helper.assertTrue(AnnihilationTimeline.hold(AnnihilationPayload.KILL, 50) == 50
                && AnnihilationTimeline.hold(AnnihilationPayload.ERASE, 50) == 0
                && AnnihilationTimeline.hold(AnnihilationPayload.EXECUTION, 50) == 0, "Only a kill may hold");
        helper.assertTrue(AnnihilationTimeline.VANISH == 7, "A body must be gone at tick 7");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void annihilationCopyKeepsItsFacesAndKnowsItsMiddle(GameTestHelper helper) {
        var mesh = new FrozenMesh<String>();
        helper.assertTrue(mesh.bounds() == null && mesh.middle() == null, "A body that draws nothing has a place");
        mesh.add("skin", point(0, 0), point(1, 0), point(1, 1), point(0, 1));
        var cells = mesh.layers.get("skin");
        helper.assertValueEqual(cells.size(), 1, "faces of one face");
        for (Vertex corner : new Vertex[] {cells.getFirst().a(), cells.getFirst().b(), cells.getFirst().c(), cells.getFirst().d()}) {
            helper.assertTrue(corner.x() == corner.u() && corner.y() == corner.v() && corner.z() == 0.5F && corner.nz() == 1F
                    && corner.light() == 0x00B00070 && corner.color() == 0xFF8A6F5C, "Changed pose, UV, light or natural colour");
        }
        helper.assertValueEqual(mesh.bounds(), new AABB(0, 0, 0.5, 1, 1, 0.5), "recorded extent");
        helper.assertTrue(mesh.middle().distanceTo(new Vec3(0.5, 0.5, 0.5)) < 1.0e-6, "the middle of one face: " + mesh.middle());
        // a face three times as large pulls the middle to itself three times as much
        mesh.add("skin", point(0, 10), point(3, 10), point(3, 11), point(0, 11));
        helper.assertTrue(mesh.middle().distanceTo(new Vec3((0.5 + 3 * 1.5) / 4, (0.5 + 3 * 10.5) / 4, 0.5)) < 1.0e-5,
                "the middle does not go by the faces' size: " + mesh.middle());

        float[] shrunk = {3F, 5F, 4F};
        FrozenMesh.place(shrunk, 2F, 3F, 4F, 0.5F);
        helper.assertTrue(shrunk[0] == 2.5F && shrunk[1] == 4F && shrunk[2] == 4F, "The collapse is not toward the centre");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void annihilationOutlivesRemovalWithoutMaskingRespawn(GameTestHelper helper) {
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
    }

    @GameTest(template = "empty")
    public static void annihilationUnloadsCapturedAndPendingBodies(GameTestHelper helper) {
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
        helper.assertTrue(scene.isEmpty() && captured.geometry == null && !scene.hides(first)
                && !scene.suppresses(second, EntityEvent.POOF), "Level unload retained a capture or a death mask");
        copies.fail = false;
        var next = scene.start(level, first, payload(first, AnnihilationPayload.ERASE, 0, -1, FEET), 15);
        scene.enter(other);
        helper.assertTrue(!next.pending && scene.pictures.isEmpty() && !scene.hides(first),
                "A dimension change carried a snapshot into the next level");
        scene.clear();
        helper.assertTrue(scene.isEmpty(), "Logout retained a level binding");
        helper.succeed();
    }

    private static Vertex point(float x, float y) {
        return new Vertex(x, y, 0.5F, x, y, 0xFF8A6F5C, 0x00B00070, 0, 0, 1);
    }

    private static AnnihilationPayload payload(LivingEntity body, byte kind, int hold, int killer, Vec3 feet) {
        return new AnnihilationPayload(body.getId(), body.getUUID(), body.level().dimension().location(), feet, hold,
                killer, kind);
    }
}
