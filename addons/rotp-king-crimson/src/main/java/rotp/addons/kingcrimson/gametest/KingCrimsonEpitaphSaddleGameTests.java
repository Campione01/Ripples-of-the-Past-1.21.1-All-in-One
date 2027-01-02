package rotp.addons.kingcrimson.gametest;

import java.util.function.Consumer;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Saddleable;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.epitaph.EpitaphSession;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipChooser;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipEvents.Kind;
import rotp.addons.kingcrimson.epitaph.record.ActorKey;
import rotp.addons.kingcrimson.epitaph.record.EntityTrack;
import rotp.core.api.fate.FateLedger;
import rotp.core.init.ModEntityTypes;

/**
 * A rider who is on his way at the press goes on in the room with what he rides, as one (the owner, 2026-12-31): the way he
 * steered last and as that mount moves, not standing where the press found them (SaddleCourse).
 */
@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonEpitaphSaddleGameTests {
    private static final int PRESS_AT = 8;
    /** So long after the press the phantom is held against the one who really rode on. */
    private static final int LATER_TICKS = 40;
    private static final double HORSE_SPEED = 0.15D;
    /** What the server is told of a key that is held (LocalPlayer). */
    private static final float HELD = 0.98F;
    /** The share of its stride the ground takes from a creature in a tick: its pace is its push over this (LivingEntity.travel). */
    private static final double GROUND_TAKES = 1.0D - 0.6D * 0.91D;
    /** What a horse of that speed goes in a tick with the key held. */
    private static final double GALLOP = HELD * HORSE_SPEED / GROUND_TAKES;
    /** A boat with both paddles on open water: 0.04 a tick, of which water leaves nine tenths (Boat). */
    private static final double ROWED = 0.4D;

    private KingCrimsonEpitaphSaddleGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 120, batch = "kc_ep_saddle_on")
    public static void aHorseRiddenPastIsWhereItsRiderTakesIt(GameTestHelper helper) {
        var scene = KingCrimsonEpitaphClipGameTests.scene(helper, "kc-saddle-on", 44, 8);
        Rider rider = horseman(scene, 4.5D, 2.0D, 4.5D, 1);
        comesAsFar(scene, rider, "A horse ridden past is where its rider takes it");
    }

    // It runs by itself where its rider's carrot points, with no key held, and by a share of its speed (Pig).
    @GameTest(template = "empty", timeoutTicks = 120, batch = "kc_ep_saddle_pig")
    public static void aPigLedByTheCarrotIsWhereItsRiderTakesIt(GameTestHelper helper) {
        var scene = KingCrimsonEpitaphClipGameTests.scene(helper, "kc-saddle-pig", 44, 8);
        ServerPlayer player = scene.other("kc-saddle-him", 4.5D, 4.5D);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CARROT_ON_A_STICK));
        Pig pig = scene.mob(EntityType.PIG, 4.5D, 4.5D);
        double push = 0.225D * pig.getAttributeValue(Attributes.MOVEMENT_SPEED);
        comesAsFar(scene, inTheSaddle(scene, player, pig, scene.spot(4.5D, 2.0D, 4.5D), 1, push, 0.0F),
                "A pig led by the carrot is where its rider takes it");
    }

    @GameTest(template = "empty", timeoutTicks = 120, batch = "kc_ep_saddle_camel")
    public static void aCamelRiddenPastIsWhereItsRiderTakesIt(GameTestHelper helper) {
        var scene = KingCrimsonEpitaphClipGameTests.scene(helper, "kc-saddle-camel", 44, 8);
        Camel camel = scene.mob(EntityType.CAMEL, 4.5D, 4.5D);
        helper.assertTrue(!camel.refuseToMove(), "Setup: the camel sits");
        double push = HELD * camel.getAttributeValue(Attributes.MOVEMENT_SPEED);
        comesAsFar(scene, inTheSaddle(scene, scene.other("kc-saddle-him", 4.5D, 4.5D), camel, scene.spot(4.5D, 2.0D, 4.5D), 1, push, HELD),
                "A camel ridden past is where its rider takes it");
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_ep_saddle_step")
    public static void aRiddenHorseGoesOverAStep(GameTestHelper helper) {
        var scene = KingCrimsonEpitaphClipGameTests.scene(helper, "kc-saddle-step", 44, 8);
        fill(scene, 14, 2, -1, 20, 2, 8, Blocks.STONE.defaultBlockState());
        Rider rider = horseman(scene, 4.5D, 2.0D, 4.5D, 1);
        foresee(scene, rider, session -> {
            EntityTrack track = session.record().track(rider.mount.getId());
            helper.assertTrue(highest(track) - track.frame(0).y() > 0.99D && went(track, 100).x > 20.0D,
                    "The horse did not go over the step: " + KingCrimsonEpitaphClipGameTests.describe(track));
            scene.finish("A ridden horse goes over a step");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_ep_saddle_wall")
    public static void aRiderGoesRoundAWall(GameTestHelper helper) {
        var scene = KingCrimsonEpitaphClipGameTests.scene(helper, "kc-saddle-wall", 44, 10);
        fill(scene, 16, 2, -1, 16, 4, 5, Blocks.STONE.defaultBlockState());
        Rider rider = horseman(scene, 4.5D, 2.0D, 3.5D, 1);
        foresee(scene, rider, session -> {
            EntityTrack track = session.record().track(rider.mount.getId());
            helper.assertTrue(went(track, 100).x > 16.0D, "The rider did not come round the wall: "
                    + KingCrimsonEpitaphClipGameTests.describe(track));
            scene.finish("A rider goes round a wall");
        });
    }

    // Five blocks high: no rider takes his horse over that.
    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_ep_saddle_edge")
    public static void aRiderPullsUpBeforeAnEdge(GameTestHelper helper) {
        var scene = KingCrimsonEpitaphClipGameTests.scene(helper, "kc-saddle-edge", 30, 8);
        fill(scene, 0, 2, 0, 20, 6, 7, Blocks.STONE.defaultBlockState());
        Rider rider = horseman(scene, 4.5D, 7.0D, 4.5D, 1);
        foresee(scene, rider, session -> {
            EntityTrack track = session.record().track(rider.mount.getId());
            double lowest = Double.MAX_VALUE;
            for (int tick = 0; tick <= track.lastTick(); tick++) {
                lowest = Math.min(lowest, track.frame(tick).y());
            }
            helper.assertTrue(track.frame(0).y() - lowest < 0.01D && went(track, 100).x > 5.0D,
                    "The rider went over the edge, or not up to it: lowest " + (lowest - track.frame(0).y()) + ", "
                            + KingCrimsonEpitaphClipGameTests.describe(track));
            scene.finish("A rider pulls up before an edge");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 120, batch = "kc_ep_saddle_boat")
    public static void aRowedBoatGoesOnOverTheWater(GameTestHelper helper) {
        var scene = KingCrimsonEpitaphClipGameTests.scene(helper, "kc-saddle-boat", 44, 8);
        fill(scene, 1, 2, 1, 42, 2, 8, Blocks.STONE.defaultBlockState());
        fill(scene, 2, 2, 2, 41, 2, 7, Blocks.WATER.defaultBlockState());
        // he stands on the bank
        Vec3 bank = scene.spot(0.5D, 2.0D, 0.5D);
        scene.user.teleportTo(bank.x, bank.y, bank.z);
        Vec3 at = scene.spot(4.5D, 2.45D, 4.5D);
        Boat boat = scene.thing(new Boat(scene.level, at.x, at.y, at.z));
        boat.setYRot(-90.0F);
        ServerPlayer rower = scene.other("kc-saddle-rower", 4.5D, 4.5D);
        helper.assertTrue(rower.startRiding(boat, true) && boat.getControllingPassenger() == rower, "Setup: nobody sits at the paddles");
        comesAsFar(scene, new Rider(rower, boat, new Vec3(ROWED, 0.0D, 0.0D), HELD), "A rowed boat goes on over the water");
    }

    @GameTest(template = "empty", timeoutTicks = 120, batch = "kc_ep_saddle_glider")
    public static void whatGlidesGoesOnGliding(GameTestHelper helper) {
        var scene = KingCrimsonEpitaphClipGameTests.scene(helper, "kc-saddle-glider", 44, 8);
        Entity glider = scene.thing(ModEntityTypes.LEAVES_GLIDER.get().create(scene.level));
        Vec3 at = scene.spot(4.5D, 14.0D, 4.5D);
        glider.moveTo(at.x, at.y, at.z, -90.0F, 0.0F);
        ServerPlayer pilot = scene.other("kc-saddle-pilot", 4.5D, 4.5D);
        helper.assertTrue(pilot.startRiding(glider, true) && glider.getControllingPassenger() == pilot, "Setup: nobody hangs from the glider");
        comesAsFar(scene, new Rider(pilot, glider, new Vec3(0.5D, -0.02D, 0.0D), 0.0F), "What glides goes on gliding");
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_ep_saddle_stands")
    public static void aRiderWhoStandsStays(GameTestHelper helper) {
        var scene = KingCrimsonEpitaphClipGameTests.scene(helper, "kc-saddle-stands");
        Rider rider = horseman(scene, 10.5D, 2.0D, 4.5D, 0);
        foresee(scene, rider, session -> {
            EntityTrack track = session.record().track(rider.mount.getId());
            helper.assertTrue(went(track, track.lastTick()).horizontalDistance() < 0.1D, "The horse of a rider who stands went "
                    + went(track, track.lastTick()));
            scene.finish("A rider who stands stays");
        });
    }

    // From the saddle, at a gallop, without a halt: he is past the user when the blow has been struck.
    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_ep_saddle_strikes")
    public static void aRiderWhoStrikesInPassingIsForeseenDoingIt(GameTestHelper helper) {
        var scene = KingCrimsonEpitaphClipGameTests.scene(helper, "kc-saddle-strikes", 34, 8);
        scene.noReflexErase();
        var user = scene.user;
        Vec3 stand = scene.spot(10.5D, 2.0D, 2.5D);
        user.teleportTo(stand.x, stand.y, stand.z);
        user.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200.0D);
        user.setHealth(200.0F);
        Rider rider = horseman(scene, 30.5D, 2.0D, 4.2D, -1);
        rider.player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        helper.runAfterDelay(PRESS_AT - 1, () -> scene.guarded(() -> scene.foe(rider.player)));
        foresee(scene, rider, session -> {
            var decision = session.decision();
            var chosen = EpitaphClipChooser.chosen(decision.events(), decision.clip());
            helper.assertTrue(chosen != null && chosen.victim() == user.getId() && chosen.attacker().equals(ActorKey.of(rider.player))
                    && (chosen.kind() == Kind.HIT || chosen.kind() == Kind.DODGE), "The rider's blow is not foreseen: " + session.clipSummary());
            EntityTrack track = session.record().track(rider.player.getId());
            helper.assertTrue(track.frame(100).x() < user.getX() - 5.0D, "The rider did not ride past: "
                    + KingCrimsonEpitaphClipGameTests.describe(track));
            long fixed = FateLedger.sessions(scene.level.getServer()).stream().filter(fate -> fate.source().equals(KingCrimsonAddon.id("epitaph_clip")))
                    .flatMap(fate -> fate.ledger().nodes().stream()).filter(node -> user.getUUID().equals(node.subject())).count();
            helper.assertTrue(fixed > 0, "The rider's blow is shown and not fixed: " + session.clipSummary());
            scene.finish("A rider who strikes in passing is foreseen doing it");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "kc_ep_saddle_own")
    public static void theUsersOwnHorseGoesOnAsTheySteeredIt(GameTestHelper helper) {
        var scene = KingCrimsonEpitaphClipGameTests.scene(helper, "kc-saddle-own", 44, 8);
        Rider rider = horseman(scene, scene.user, 4.5D, 2.0D, 4.5D, 1);
        foresee(scene, rider, session -> {
            EntityTrack track = session.record().track(scene.user.getId());
            helper.assertTrue(track != null && went(track, LATER_TICKS).x > GALLOP * LATER_TICKS * 0.8D, "The user's horse stands in the"
                    + " room: " + KingCrimsonEpitaphClipGameTests.describe(track));
            scene.finish("The user's own horse goes on as they steered it");
        });
    }

    /** What the server knows of a rider and his mount from the client of a rider who keeps his keys as they are. */
    private record Rider(ServerPlayer player, Entity mount, Vec3 stride, float forward) {
        void ride() {
            player.setPlayerInput(0.0F, forward, false, false);
            Vec3 to = mount.position().add(stride);
            mount.absMoveTo(to.x, to.y, to.z, mount.getYRot(), 0.0F);
            player.setKnownMovement(stride);
        }
    }

    private static Rider horseman(KingCrimsonEpitaphFixture scene, double x, double y, double z, int along) {
        return horseman(scene, scene.other("kc-saddle-him", x, z), x, y, z, along);
    }

    private static Rider horseman(KingCrimsonEpitaphFixture scene, ServerPlayer player, double x, double y, double z, int along) {
        Horse horse = scene.mob(EntityType.HORSE, x, z);
        horse.setTamed(true);
        horse.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(HORSE_SPEED);
        return inTheSaddle(scene, player, horse, scene.spot(x, y, z), along, HELD * HORSE_SPEED, along == 0 ? 0.0F : HELD);
    }

    // On a creature that answers to him, at its full pace east (1) or west (-1), or standing (0).
    private static <T extends Mob & Saddleable> Rider inTheSaddle(KingCrimsonEpitaphFixture scene, ServerPlayer player, T mount, Vec3 at,
            int along, double push, float forward) {
        float yaw = along < 0 ? 90.0F : -90.0F;
        mount.moveTo(at.x, at.y, at.z, yaw, 0.0F);
        mount.equipSaddle(new ItemStack(Items.SADDLE), null);
        player.setYRot(yaw);
        player.setYHeadRot(yaw);
        scene.helper.assertTrue(player.startRiding(mount, true) && mount.getControllingPassenger() == player,
                "Setup: the " + mount.getType() + " does not answer to its rider");
        return new Rider(player, mount, new Vec3(push / GROUND_TAKES * along, 0.0D, 0.0D), forward);
    }

    // He rides from the start of the test; the press is at him, or with nobody under the crosshair when he is the user or a foe.
    private static EpitaphSession[] foresee(KingCrimsonEpitaphFixture scene, Rider rider, Consumer<EpitaphSession> decided) {
        EpitaphSession[] pressed = new EpitaphSession[1];
        boolean[] told = new boolean[1];
        scene.helper.runAfterDelay(PRESS_AT, () -> scene.guarded(() -> {
            boolean apart = rider.player == scene.user || rider.stride.x < 0.0D;
            pressed[0] = scene.pressAtFriend(apart ? null : rider.player);
            pressed[0].foreseeAll();
        }));
        scene.helper.onEachTick(() -> scene.guarded(() -> {
            rider.ride();
            if (!told[0] && pressed[0] != null && pressed[0].ended()) {
                told[0] = true;
                scene.helper.assertTrue(pressed[0].decision() != null, "Setup: the prediction ended undecided");
                decided.accept(pressed[0]);
            }
        }));
        return pressed;
    }

    // Where the room has the mount so long after the press, against where the one who really rode on has it then.
    private static void comesAsFar(KingCrimsonEpitaphFixture scene, Rider rider, String title) {
        EpitaphSession[] pressed = foresee(scene, rider, session -> {});
        scene.helper.runAfterDelay(PRESS_AT + LATER_TICKS, () -> scene.guarded(() -> {
            EntityTrack track = pressed[0].record().track(rider.mount.getId());
            Vec3 foreseen = track.frame(LATER_TICKS).position();
            Vec3 real = rider.mount.position();
            double least = rider.stride.x * LATER_TICKS * 0.8D;
            scene.helper.assertTrue(went(track, LATER_TICKS).x > least && foreseen.distanceTo(real) < 1.5D, LATER_TICKS
                    + " ticks later it is foreseen " + went(track, LATER_TICKS) + " on, and is " + real.subtract(foreseen) + " from there");
            scene.finish(title);
        }));
    }

    private static Vec3 went(EntityTrack track, int tick) {
        return track.frame(tick).position().subtract(track.frame(0).position());
    }

    private static double highest(EntityTrack track) {
        double highest = Double.NEGATIVE_INFINITY;
        for (int tick = 0; tick <= track.lastTick(); tick++) {
            highest = Math.max(highest, track.frame(tick).y());
        }
        return highest;
    }

    private static void fill(KingCrimsonEpitaphFixture scene, int fromX, int fromY, int fromZ, int toX, int toY, int toZ, BlockState state) {
        for (int x = fromX; x <= toX; x++) {
            for (int y = fromY; y <= toY; y++) {
                for (int z = fromZ; z <= toZ; z++) {
                    scene.level.setBlockAndUpdate(scene.absolute(x, y, z), state);
                }
            }
        }
    }
}
