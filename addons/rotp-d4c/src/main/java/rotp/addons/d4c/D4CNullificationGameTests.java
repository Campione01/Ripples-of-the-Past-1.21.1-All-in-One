package rotp.addons.d4c;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.d4c.entity.D4CAnnihilationCloneEntity;
import rotp.addons.d4c.entity.D4CMarkerEntity;
import rotp.addons.d4c.entity.D4CMinionEntity;
import rotp.core.api.stand.StandNullificationEvent;

/**
 * R773: D4C's answers to Gold Experience Requiem's Disabler (D4CNullification). Each test presses it from the caster's
 * place with a box of half-size 2 around the test's cell: what another user keeps up in the box ends by its own path,
 * what is out of the box and what the caster keeps up stays. Every test has a batch of its own, because the core's sweep
 * clears the effects and discards the projectiles of everything in its box.
 */
@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CNullificationGameTests {
    private static final ResourceLocation DISABLER = ResourceLocation.fromNamespaceAndPath("geraddon", "disabler");
    private static final String MARK = D4CGameTestScene.ANNIHILATION_TARGET;
    private static final String LOVE_TRAIN_CORPSE = "rotp_d4c.phase2b.love_train_corpse";
    private static final double RADIUS = 2.0D;
    // the users stand at the cell's own spot shifted along x: 6 blocks away is out of the box
    private static final double AWAY = 6.0D;

    private D4CNullificationGameTests() {}

    // R773 D1: another user's mark on a creature in the box is lifted whoever stands where; a mark on a creature out of
    // the box and the caster's own mark stay
    @GameTest(template = "empty", batch = "d4cNullificationMark", timeoutTicks = 40 + GameTestChunkTickets.WAIT_TICKS)
    public static void anotherUsersMarkOnACreatureInRangeIsLifted(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> markBody(h));
    }

    private static void markBody(GameTestHelper helper) {
        List<String> wrong = new ArrayList<>();
        try (D4CGameTestScene caster = scene(helper, "d4c-nl-mark-caster", 1.0D);
                D4CGameTestScene inside = scene(helper, "d4c-nl-mark-in", -1.0D);
                D4CGameTestScene outside = scene(helper, "d4c-nl-mark-out", AWAY);
                D4CGameTestScene beside = scene(helper, "d4c-nl-mark-beside", 0.0D)) {
            Cow insideCow = inside.cow(Vec3.ZERO);
            Cow nearCasterCow = caster.cow(new Vec3(0.0D, 0.0D, 1.0D));
            Cow castersCow = caster.cow(Vec3.ZERO);
            Cow farCow = outside.cow(Vec3.ZERO);
            mark(inside, insideCow);
            mark(outside, nearCasterCow);
            mark(caster, castersCow);
            mark(beside, farCow);

            StandNullificationEvent.post(caster.owner, centre(helper), RADIUS, DISABLER);

            if (inside.owner.getPersistentData().hasUUID(MARK)) {
                wrong.add("a user in the box kept his mark on a creature in the box");
            }
            if (outside.owner.getPersistentData().hasUUID(MARK)) {
                wrong.add("a user out of the box kept his mark on a creature in the box: the thing marked decides");
            }
            if (!marked(caster, castersCow)) {
                wrong.add("the caster's own mark was lifted");
            }
            if (!marked(beside, farCow)) {
                wrong.add("a mark on a creature out of the box was lifted, though its user stands in the box");
            }
        }
        helper.assertTrue(wrong.isEmpty(), "Disabler table D1: " + wrong);
        helper.succeed();
    }

    // R773 D2: another user's annihilation clone in the box is discarded; one out of the box and the caster's stay
    @GameTest(template = "empty", batch = "d4cNullificationClone", timeoutTicks = 40 + GameTestChunkTickets.WAIT_TICKS)
    public static void anotherUsersAnnihilationCloneInRangeIsDiscarded(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> cloneBody(h));
    }

    private static void cloneBody(GameTestHelper helper) {
        List<String> wrong = new ArrayList<>();
        try (D4CGameTestScene caster = scene(helper, "d4c-nl-clone-caster", 1.0D);
                D4CGameTestScene other = scene(helper, "d4c-nl-clone-other", 0.0D);
                D4CGameTestScene away = scene(helper, "d4c-nl-clone-away", AWAY)) {
            D4CAnnihilationCloneEntity inRange = clone(other, other.cow(new Vec3(0.0D, 0.0D, 1.0D)));
            D4CAnnihilationCloneEntity outOfRange = clone(away, away.cow(new Vec3(0.0D, 0.0D, 1.0D)));
            D4CAnnihilationCloneEntity castersOwn = clone(caster, caster.cow(new Vec3(0.0D, 0.0D, 1.0D)));

            StandNullificationEvent.post(caster.owner, centre(helper), RADIUS, DISABLER);

            if (!inRange.isRemoved()) {
                wrong.add("another user's clone in the box stayed");
            }
            if (outOfRange.isRemoved()) {
                wrong.add("a clone out of the box was discarded");
            }
            if (castersOwn.isRemoved()) {
                wrong.add("the caster's own clone was discarded");
            }
        }
        helper.assertTrue(wrong.isEmpty(), "Disabler table D2: " + wrong);
        helper.succeed();
    }

    // R773 D3: another user's summoned player in the box is discarded; one out of the box and the caster's stay
    @GameTest(template = "empty", batch = "d4cNullificationMinion", timeoutTicks = 40 + GameTestChunkTickets.WAIT_TICKS)
    public static void anotherUsersMinionInRangeIsDiscarded(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> minionBody(h));
    }

    private static void minionBody(GameTestHelper helper) {
        List<String> wrong = new ArrayList<>();
        try (D4CGameTestScene caster = scene(helper, "d4c-nl-minion-caster", 1.0D);
                D4CGameTestScene other = scene(helper, "d4c-nl-minion-other", 0.0D);
                D4CGameTestScene away = scene(helper, "d4c-nl-minion-away", AWAY)) {
            D4CMinionEntity inRange = minion(other, new Vec3(0.0D, 0.0D, 1.0D));
            D4CMinionEntity outOfRange = minion(away, new Vec3(0.0D, 0.0D, 1.0D));
            D4CMinionEntity castersOwn = minion(caster, new Vec3(0.0D, 0.0D, 1.0D));

            StandNullificationEvent.post(caster.owner, centre(helper), RADIUS, DISABLER);

            if (!inRange.isRemoved()) {
                wrong.add("another user's minion in the box stayed");
            }
            if (outOfRange.isRemoved()) {
                wrong.add("a minion out of the box was discarded");
            }
            if (castersOwn.isRemoved()) {
                wrong.add("the caster's own minion was discarded");
            }
        }
        helper.assertTrue(wrong.isEmpty(), "Disabler table D3: " + wrong);
        helper.succeed();
    }

    // R773 D4: another user's flags in the box are discarded; one out of the box and the caster's stay
    @GameTest(template = "empty", batch = "d4cNullificationMarker", timeoutTicks = 40 + GameTestChunkTickets.WAIT_TICKS)
    public static void anotherUsersFlagInRangeIsDiscarded(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> markerBody(h));
    }

    private static void markerBody(GameTestHelper helper) {
        List<String> wrong = new ArrayList<>();
        try (D4CGameTestScene caster = scene(helper, "d4c-nl-flag-caster", 1.0D);
                D4CGameTestScene other = scene(helper, "d4c-nl-flag-other", 0.0D);
                D4CGameTestScene away = scene(helper, "d4c-nl-flag-away", AWAY)) {
            D4CMarkerEntity travelFlag = marker(other, D4CMarkerEntity.Mode.FLAG, other.cow(new Vec3(0.0D, 0.0D, 1.0D)));
            D4CMarkerEntity kickFlag = marker(other, D4CMarkerEntity.Mode.KICK_FLAG, null);
            D4CMarkerEntity outOfRange = marker(away, D4CMarkerEntity.Mode.FLAG, away.cow(new Vec3(0.0D, 0.0D, 1.0D)));
            D4CMarkerEntity castersOwn = marker(caster, D4CMarkerEntity.Mode.KICK_FLAG, null);

            StandNullificationEvent.post(caster.owner, centre(helper), RADIUS, DISABLER);

            if (!travelFlag.isRemoved()) {
                wrong.add("another user's travel flag in the box stayed");
            }
            if (!kickFlag.isRemoved()) {
                wrong.add("another user's kick flag in the box stayed");
            }
            if (outOfRange.isRemoved()) {
                wrong.add("a flag out of the box was discarded");
            }
            if (castersOwn.isRemoved()) {
                wrong.add("the caster's own flag was discarded");
            }
        }
        helper.assertTrue(wrong.isEmpty(), "Disabler table D4: " + wrong);
        helper.succeed();
    }

    // R775, the owner: the Stand of whoever has the whole corpse is not nullified, so another user's Love Train in the box
    // runs on with it. R773 D6: what runs of it without the corpse ends by the manual exit; one out of the box and the
    // caster's stay
    @GameTest(template = "empty", batch = "d4cNullificationLoveTrain", timeoutTicks = 40 + GameTestChunkTickets.WAIT_TICKS)
    public static void anotherUsersLoveTrainInRangeRunsOnWithTheCorpseAndEndsWithout(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> loveTrainBody(h));
    }

    private static void loveTrainBody(GameTestHelper helper) {
        List<String> wrong = new ArrayList<>();
        try (D4CGameTestScene caster = scene(helper, "d4c-nl-train-caster", 1.0D, true);
                D4CGameTestScene other = scene(helper, "d4c-nl-train-other", 0.0D, true);
                D4CGameTestScene away = scene(helper, "d4c-nl-train-away", AWAY, true)) {
            runLoveTrain(caster);
            runLoveTrain(other);
            runLoveTrain(away);

            StandNullificationEvent.post(caster.owner, centre(helper), RADIUS, DISABLER);

            if (!runs(other) || corpses(other) != 0) {
                wrong.add("another user's Love Train in the box ended although it has the whole corpse: running "
                        + runs(other) + ", corpses back " + corpses(other));
            }

            other.owner.getPersistentData().remove(LOVE_TRAIN_CORPSE);
            StandNullificationEvent.post(caster.owner, centre(helper), RADIUS, DISABLER);

            if (other.owner.hasEffect(D4CAddon.LOVE_TRAIN) || other.owner.hasEffect(D4CAddon.LOVE_TRAIN_LIGHT_WALL)
                    || other.owner.hasEffect(D4CAddon.LUCKY_GODDESS)) {
                wrong.add("another user's Love Train, light wall or Lucky Goddess in the box ran on without the corpse");
            }
            if (other.stand.hasEffect(D4CAddon.LOVE_TRAIN)) {
                wrong.add("another user's Stand kept the Love Train effect without the corpse");
            }
            if (corpses(other) != 0) {
                wrong.add("a corpse that was not there came back: " + corpses(other));
            }
            if (!runs(away) || corpses(away) != 0) {
                wrong.add("a Love Train out of the box ended: running " + runs(away) + ", corpses back " + corpses(away));
            }
            if (!runs(caster) || corpses(caster) != 0) {
                wrong.add("the caster's own Love Train ended: running " + runs(caster) + ", corpses back "
                        + corpses(caster));
            }
        }
        helper.assertTrue(wrong.isEmpty(), "Disabler table D6: " + wrong);
        helper.succeed();
    }

    private static D4CGameTestScene scene(GameTestHelper helper, String name, double shiftX) {
        return scene(helper, name, shiftX, false);
    }

    // Love Train tells the trackers of its user through the user's connection, which a FakePlayer has no channel for
    private static D4CGameTestScene scene(GameTestHelper helper, String name, double shiftX, boolean connected) {
        return new D4CGameTestScene(helper, name, connected, new Vec3(shiftX, 0.0D, 0.0D));
    }

    private static Vec3 centre(GameTestHelper helper) {
        return helper.absoluteVec(new Vec3(4.5D, 4.0D, 1.5D));
    }

    private static void mark(D4CGameTestScene scene, Cow cow) {
        scene.owner.getPersistentData().putUUID(MARK, cow.getUUID());
    }

    private static boolean marked(D4CGameTestScene scene, Cow cow) {
        return scene.owner.getPersistentData().hasUUID(MARK)
                && scene.owner.getPersistentData().getUUID(MARK).equals(cow.getUUID());
    }

    private static D4CAnnihilationCloneEntity clone(D4CGameTestScene scene, Cow target) {
        ServerLevel level = scene.helper.getLevel();
        D4CAnnihilationCloneEntity clone = D4CAddon.ANNIHILATION_CLONE.get().create(level);
        scene.helper.assertTrue(clone != null, "fixture: no clone");
        clone.moveTo(scene.owner.position());
        clone.initialize(scene.owner, target);
        scene.helper.assertTrue(level.addFreshEntity(clone), "fixture: the clone could not join the level");
        scene.spawned.add(clone);
        return clone;
    }

    private static D4CMinionEntity minion(D4CGameTestScene scene, Vec3 offset) {
        ServerLevel level = scene.helper.getLevel();
        D4CMinionEntity minion = D4CAddon.SUMMONED_PLAYER.get().create(level);
        scene.helper.assertTrue(minion != null, "fixture: no minion");
        minion.setNoAi(true);
        minion.setNoGravity(true);
        minion.moveTo(scene.owner.position().add(offset));
        minion.setOwner(scene.owner);
        scene.helper.assertTrue(level.addFreshEntity(minion), "fixture: the minion could not join the level");
        scene.spawned.add(minion);
        return minion;
    }

    private static D4CMarkerEntity marker(D4CGameTestScene scene, D4CMarkerEntity.Mode mode, Cow anchor) {
        ServerLevel level = scene.helper.getLevel();
        D4CMarkerEntity marker = D4CAddon.FLAG.get().create(level);
        scene.helper.assertTrue(marker != null, "fixture: no flag");
        if (anchor != null) {
            marker.initialize(scene.owner, anchor, mode);
        }
        else {
            Vec3 at = scene.owner.position();
            marker.initializeFixed(scene.owner, at.x, at.y, at.z);
        }
        scene.helper.assertTrue(level.addFreshEntity(marker), "fixture: the flag could not join the level");
        scene.spawned.add(marker);
        return marker;
    }

    // as the press leaves it: the corpse is spent, its effects and the Stand's run
    private static void runLoveTrain(D4CGameTestScene scene) {
        scene.owner.getPersistentData().putBoolean(LOVE_TRAIN_CORPSE, true);
        for (var effect : List.of(D4CAddon.LOVE_TRAIN, D4CAddon.LUCKY_GODDESS, D4CAddon.LOVE_TRAIN_LIGHT_WALL)) {
            scene.owner.addEffect(new MobEffectInstance(effect, 200, 0, false, false, true));
        }
        scene.stand.addEffect(new MobEffectInstance(D4CAddon.LOVE_TRAIN, 200, 0, false, false, true));
    }

    private static boolean runs(D4CGameTestScene scene) {
        return scene.owner.hasEffect(D4CAddon.LOVE_TRAIN) && scene.owner.hasEffect(D4CAddon.LOVE_TRAIN_LIGHT_WALL)
                && scene.owner.hasEffect(D4CAddon.LUCKY_GODDESS) && scene.stand.hasEffect(D4CAddon.LOVE_TRAIN)
                && D4CPhase2BService.ownsLoveTrainCorpse(scene.owner);
    }

    private static int corpses(D4CGameTestScene scene) {
        int count = 0;
        for (ItemStack stack : scene.owner.getInventory().items) {
            if (stack.is(D4CAddon.COMPLETE_SAINT_CORPSE.get())) {
                count += stack.getCount();
            }
        }
        return count;
    }
}
