package rotp.addons.twoh.client.overwrite.fx;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.joml.Matrix4f;
import org.joml.Vector2f;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.entity.vehicle.Minecart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.canonfx.infuse.real.RealDissolve;
import rotp.addons.twoh.client.overwrite.OwCodes;
import rotp.addons.twoh.net.OverwriteFxPayload;
import rotp.addons.twoh.net.OverwriteWire.TargetDescriptor;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;

/** Which picture a write gets, and where it plays on the writer himself. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WriteStyleGameTests {
    private static final String BATCH = "twoh_write_pictures";

    private WriteStyleGameTests() {}

    /** The living erase alone plays from a payload of its own (AnnihilationPayload); it was the style of these two as well. */
    @GameTest(template = "empty", batch = BATCH)
    public static void onlyTheLivingEraseLeavesItsPictureToAnotherPayload(GameTestHelper helper) {
        for (var definition : OverwriteDefinitions.current().operations()) {
            String path = definition.id().getNamespace().equals(TheWorldOverHeavenAddon.MOD_ID) ? definition.id().getPath() : null;
            var group = OwCodes.parse(OwCodes.Group.class, definition.group(), OwCodes.Group.VITAL);
            helper.assertTrue(FxStyle.of(path, group, false, true) != FxStyle.ERASE || "erase".equals(path),
                    definition.id() + " on a living being has no picture");
            helper.assertTrue(FxStyle.of(path, group, false, false) != FxStyle.ERASE,
                    definition.id() + " on a thing has no picture");
        }
        helper.assertTrue(FxStyle.of(null, OwCodes.Group.EXISTENCE, false, true) != FxStyle.ERASE,
                "An operation of another mod on a living being has no picture");
        helper.assertTrue(FxStyle.of("erase", OwCodes.Group.EXISTENCE, false, true) == FxStyle.ERASE,
                "The living erase must leave its picture to its own payload");
        // what the server names for a worn, a carried and a held item: whoever has it lives, and is not what was erased
        for (var item : List.of(OverwriteFxPayload.itemIn(EquipmentSlot.HEAD), OverwriteFxPayload.itemIn(null),
                new TargetRef(TargetKind.HELD_MAIN, -1), new TargetRef(TargetKind.HELD_OFF, -1), TargetRef.NONE)) {
            var spot = OwFx.Spot.of(new TargetDescriptor(item, 7, Component.empty(), BlockPos.ZERO), -1);
            helper.assertTrue((spot.style("erase", OwCodes.Group.EXISTENCE, true) == FxStyle.ERASE) == (item == TargetRef.NONE),
                    "Erasing " + item + " of a living being is taken for the wrong thing");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void whatIsNoPlainFlareHasAStyleOfItsOwn(GameTestHelper helper) {
        helper.assertTrue(FxStyle.of("form", OwCodes.Group.EXISTENCE, false, true) == FxStyle.RESHAPE
                        && FxStyle.of("form", OwCodes.Group.EXISTENCE, false, false) == FxStyle.ERASE_OBJECT
                        && FxStyle.of("revive", OwCodes.Group.EXISTENCE, true, false) == FxStyle.REVIVE,
                "Reshaping a living being, taking a thing away or a revive lost its style");
        for (var definition : OverwriteDefinitions.current().operations()) {
            boolean ours = definition.id().getNamespace().equals(TheWorldOverHeavenAddon.MOD_ID);
            if (ours && definition.id().getPath().startsWith("pos_")) {
                var group = OwCodes.parse(OwCodes.Group.class, definition.group(), OwCodes.Group.VITAL);
                helper.assertTrue(FxStyle.of(definition.id().getPath(), group, false, true) == FxStyle.POSITION,
                        definition.id() + " does not show the place that is left");
            }
        }
        helper.assertTrue(FxStyle.byWord("world") == FxStyle.WORLD && FxStyle.byWord("race") == FxStyle.FLARE
                && FxStyle.byWord("vital") == null, "A world rule or a race change lost its style");
        helper.succeed();
    }

    /** Whatever is written on a being is the one flare; what has a picture elsewhere, or only the warp, is named here. */
    @GameTest(template = "empty", batch = BATCH)
    public static void everyWriteOnABeingIsTheOneFlare(GameTestHelper helper) {
        var elsewhere = List.of("erase", "revive", "area_rewind", "area_note", "area_return");
        for (var definition : OverwriteDefinitions.current().operations()) {
            boolean ours = definition.id().getNamespace().equals(TheWorldOverHeavenAddon.MOD_ID);
            String path = definition.id().getPath();
            var group = OwCodes.parse(OwCodes.Group.class, definition.group(), OwCodes.Group.VITAL);
            FxStyle style = FxStyle.of(ours ? path : null, group, false, true);
            helper.assertTrue(style.flares() != (ours && elsewhere.contains(path)), definition.id() + " is drawn as " + style);
        }
        helper.assertTrue(!FxStyle.WORLD.flares() && !FxStyle.ERASE_OBJECT.flares(),
                "A world rule or a thing that is taken away has the wrong picture");
        helper.succeed();
    }

    /** Whoever writes on himself is not bent: his view gives way, and not for a thing that he holds. */
    @GameTest(template = "empty", batch = BATCH)
    public static void onlyAWriteOnHisOwnBodyTwistsHisView(GameTestHelper helper) {
        for (boolean ownEyes : new boolean[] {false, true}) {
            for (boolean onAnItem : new boolean[] {false, true}) {
                helper.assertTrue(FxStyle.twist(false, false, ownEyes, onAnItem) == FxStyle.Twist.TARGET,
                        "Somebody else's write must bend the air round its target");
                helper.assertTrue(FxStyle.twist(true, true, ownEyes, onAnItem) == FxStyle.Twist.STAND,
                        "A write on a Stand must bend the air round it");
                helper.assertTrue(FxStyle.twist(false, true, ownEyes, onAnItem)
                                == (ownEyes && !onAnItem ? FxStyle.Twist.OWN_VIEW : FxStyle.Twist.NOTHING),
                        "His own write, own eyes " + ownEyes + ", on an item " + onAnItem);
            }
        }
        helper.succeed();
    }

    /** Where somebody was moved from or to, and where a shape was given up, the flare stays; on a body it ends with it. */
    @GameTest(template = "empty", batch = BATCH)
    public static void aFlareEndsWithTheBodyItIsOn(GameTestHelper helper) {
        for (FxStyle style : FxStyle.values()) {
            boolean atItsPlace = style == FxStyle.POSITION || style == FxStyle.RESHAPE;
            helper.assertTrue(style.goesWithItsBody(null) == (style.flares() && !atItsPlace), style + " stays or goes wrongly");
        }
        var putsElsewhere = List.of("pos_banish", "pos_pull", "pos_recall", "pos_rewind", "pos_swap");
        int moving = 0;
        for (var definition : OverwriteDefinitions.current().operations()) {
            String path = definition.id().getPath();
            if (definition.id().getNamespace().equals(TheWorldOverHeavenAddon.MOD_ID) && path.startsWith("pos_")) {
                boolean moves = putsElsewhere.contains(path);
                moving += moves ? 1 : 0;
                helper.assertTrue(FxStyle.POSITION.goesWithItsBody(path) != moves, path + " stays or goes wrongly");
            }
        }
        helper.assertTrue(moving == putsElsewhere.size(), "Only " + moving + " of " + putsElsewhere + " are in the catalogue");
        var dying = new BodyBond(true);
        helper.assertTrue(dying.share(100, 0.5F) == 1, "A flare on a living body must be whole");
        dying.died(100);
        dying.died(103);
        float before = 1;
        for (int tick = 1; tick <= BodyBond.GOES_OUT_TICKS; tick++) {
            float share = dying.share(100 + tick, 0);
            helper.assertTrue(share < before, "The flare on a dying body does not go out: " + share + " after " + tick + " ticks");
            before = share;
        }
        helper.assertTrue(before == 0, "The flare on a dead body is still there: " + before);
        var gone = new BodyBond(true);
        gone.left();
        var place = new BodyBond(false);
        place.died(100);
        place.left();
        helper.assertTrue(gone.share(100, 0) == 0 && place.share(120, 0) == 1,
                "A flare must be gone with its body, and stay at a place");
        helper.succeed();
    }

    /** What the writer sees in first person: his whole view must neither miss the picture nor be filled by it. */
    @GameTest(template = "empty", batch = BATCH)
    public static void aWriteOnOneselfPlaysInViewAndNotInTheEyes(GameTestHelper helper) {
        Vec3 eye = new Vec3(4, 70, -3), look = new Vec3(0, 0, 1), right = new Vec3(-1, 0, 0), up = new Vec3(0, 1, 0);
        double ahead = FxPlaces.besideHand(1).ahead();
        for (double fov : new double[] {30, 70, 110}) {
            double spread = Math.tan(Math.toRadians(fov / 2));
            Vec3 at = FxPlaces.inView(eye, look, right, up, fov, 0.4, -0.2, ahead).subtract(eye);
            Vec3 normal = FxPlaces.inView(eye, look, right, up, 70, 0.4, -0.2, ahead).subtract(eye);
            helper.assertTrue(Math.abs(at.z - ahead) < 1e-9 && at.x < 0 && at.y < 0
                            && Math.abs(at.x / spread - normal.x / Math.tan(Math.toRadians(35))) < 1e-6
                            && Math.abs(at.y / spread - normal.y / Math.tan(Math.toRadians(35))) < 1e-6,
                    "A sign in view left its place on the screen at a field of view of " + fov + ": " + at);
        }
        double[] heat = RealDissolve.heatBox(0.6F, 1.8F);
        helper.assertTrue(RealDissolve.inside(heat, 0, 1.62, 0) && !RealDissolve.inside(heat, 3, 1.62, 0),
                "The shimmer must leave out only an eye inside it");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aWrittenHandIsInFrontOnItsOwnSide(GameTestHelper helper) {
        for (float yaw : new float[] {0, 90, -135}) {
            Vec3 forward = Vec3.directionFromRotation(0, yaw), right = forward.yRot((float) -Math.PI / 2);
            for (int side : new int[] {1, -1}) {
                Vec3 hand = FxPlaces.hand(Vec3.ZERO, 1.8F, yaw, side);
                helper.assertTrue(Math.abs(hand.dot(right) - 0.35 * side) < 1e-3 && Math.abs(hand.dot(forward) - 0.45) < 1e-3
                        && Math.abs(hand.y - 0.75) < 1e-3, "The hand of side " + side + " at yaw " + yaw + ": " + hand);
            }
        }
        helper.assertTrue(FxPlaces.hand(Vec3.ZERO, 3.6F, 0, 1).distanceTo(FxPlaces.hand(Vec3.ZERO, 1.8F, 0, 1).scale(2)) < 1e-6,
                "A body of twice the height does not hold twice as high");
        helper.succeed();
    }

    /** What a body wears shows where it wears it, and what nobody can place at its breast. */
    @GameTest(template = "empty", batch = BATCH)
    public static void aWornItemIsWrittenOnWhereItIsWorn(GameTestHelper helper) {
        for (float size : new float[] {1, 0.5F, 3}) {
            float height = 1.8F * size, eyes = 1.62F * size;
            double before = FxPlaces.worn(Vec3.ZERO, height, eyes, EquipmentSlot.HEAD).y;
            helper.assertTrue(before == eyes, "A helmet on eyes " + eyes + " high is at " + before);
            for (var slot : new EquipmentSlot[] {EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
                double at = FxPlaces.worn(Vec3.ZERO, height, eyes, slot).y;
                helper.assertTrue(at > 0 && at < before - 0.15 * height, slot + " on a body " + height + " high is at " + at);
                before = at;
            }
            for (var slot : new EquipmentSlot[] {null, EquipmentSlot.BODY}) {
                helper.assertTrue(FxPlaces.worn(Vec3.ZERO, height, eyes, slot).equals(
                        FxPlaces.worn(Vec3.ZERO, height, eyes, EquipmentSlot.CHEST)), "An item that is nowhere is not at the breast");
            }
        }
        helper.succeed();
    }

    /** A sword as the game holds it in either hand, by the numbers of ItemInHandRenderer and of the model item/handheld. */
    @GameTest(template = "empty", batch = BATCH)
    public static void theStarStaysOnTheBladeInEitherHand(GameTestHelper helper) {
        var arms = new Matrix4f().rotateXYZ(0.3F, 1.1F, -0.2F).translate(0.02F, -0.03F, 0);
        var toClip = new Matrix4f().perspective((float) Math.toRadians(70), 16 / 9F, 0.05F, 100)
                .mul(new Matrix4f().rotateXYZ(0.3F, 1.1F, -0.2F).invert());
        for (int side : new int[] {1, -1}) {
            Vector2f still = null;
            for (float lowered : new float[] {0, 0.4F, 1}) {
                var item = new Matrix4f(arms).translate(0.56F * side, -0.52F - 0.6F * lowered, -0.72F)
                        .translate(1.13F / 16 * side, 3.2F / 16, 1.13F / 16)
                        .rotateXYZ(0, (float) Math.toRadians(-90), (float) Math.toRadians(25)).scale(0.68F);
                Vector2f at = FxPlaces.onScreen(toClip, arms, item, lowered);
                helper.assertTrue(at != null && at.x * side > 0.7 && at.x * side < 0.95 && at.y > -0.75 && at.y < -0.35,
                        "On the side " + side + " with the arm " + lowered + " down the star is at " + at);
                helper.assertTrue(still == null || still.distance(at) < 1e-3, "The star goes down with the arm: " + still + ", " + at);
                still = at;
            }
        }
        helper.assertTrue(FxPlaces.onScreen(toClip, arms, new Matrix4f(arms).translate(0, 0, 1), 0) == null,
                "A thing behind the eye is on the screen");
        helper.succeed();
    }

    /** A client hears of an erased or reshaped thing only when it is gone from its level. */
    @GameTest(template = "empty", batch = BATCH)
    public static void aThingTakenAwayStillHasItsPlaceAndItsPicture(GameTestHelper helper) {
        var level = helper.getLevel();
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1, 1.5));
        for (Entity thing : List.of(new ItemEntity(level, at.x, at.y, at.z, new ItemStack(Items.STICK)),
                new Boat(level, at.x, at.y, at.z), new Minecart(level, at.x, at.y, at.z),
                new Arrow(level, at.x, at.y, at.z, new ItemStack(Items.ARROW), null),
                new ArmorStand(level, at.x, at.y, at.z), new ItemFrame(level, BlockPos.containing(at), Direction.NORTH))) {
            var left = Departed.of(thing, 100);
            helper.assertTrue(left.feet().add(0, left.height() / 2, 0).distanceTo(thing.getBoundingBox().getCenter()) < 1e-5
                            && left.width() > 0, thing.getType() + " lost its place: " + left);
            for (String path : new String[] {"erase", "form"}) {
                helper.assertTrue(FxStyle.of(path, OwCodes.Group.EXISTENCE, false, left.living()) ==FxStyle.ERASE_OBJECT,
                        thing.getType() + " has no picture for " + path);
            }
        }
        var cow = EntityType.COW.create(level);
        cow.setPos(at);
        var left = Departed.of(cow, 100);
        helper.assertTrue(left.living() && left.body().get() == cow && left.feet().distanceTo(at) < 1e-6,
                "A living being lost its body or its place: " + left);
        helper.assertTrue(!left.stale(110) && left.stale(111) && left.stale(99),
                "What has left is kept for ten ticks, and never from another level's clock");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aWriteOnOneselfBeginsWhenThePageIsGone(GameTestHelper helper) {
        int me = 7, other = 3;
        var unseen = new Unseen();
        var both = write("vital", me, other);
        helper.assertTrue(unseen.take(both, me, false) == both && unseen.due(false) == null,
                "Without a page everything must play at once, and only once");
        var atOnce = unseen.take(both, me, true);
        helper.assertTrue(atOnce.spots().stream().map(OwFx.Spot::entityId).toList().equals(List.of(other)),
                "Behind the page only what is on others may play at once: " + atOnce);
        helper.assertTrue(unseen.due(true) == null, "It began while the page was still open");
        unseen.take(write("time", me), me, true);
        var late = unseen.due(false);
        helper.assertTrue(late != null && late.group().equals("time") && late.spots().size() == 1
                && late.spots().getFirst().entityId() == me, "The last write on himself must play once the page is gone: " + late);
        helper.assertTrue(unseen.due(false) == null, "It played twice, or the earlier write came after it");
        unseen.take(both, me, true);
        unseen.clear();
        helper.assertTrue(unseen.due(false) == null, "A write waited over a change of the world");
        var onABlock = new OwFx.Event(OwFx.Phase.SUCCESS, "world", me,
                List.of(new OwFx.Spot(-1, BlockPos.ZERO, false, -1, null, true)), 0, 0, new int[0], false);
        helper.assertTrue(unseen.take(onABlock, -1, true) == onABlock, "What is on no body was taken for the viewer's");
        helper.succeed();
    }

    private static OwFx.Event write(String group, int... bodies) {
        return new OwFx.Event(OwFx.Phase.SUCCESS, group, bodies[0], Arrays.stream(bodies)
                .mapToObj(id -> new OwFx.Spot(id, null, false, -1, null, false)).toList(), 0, 0, new int[0], false);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void theLightOfAWorldWriteStandsOnTheGroundAndNotInIt(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = new BlockPos(1, 2, 1);
        Map<BlockState, Double> tops = new LinkedHashMap<>();
        tops.put(Blocks.AIR.defaultBlockState(), 0.0);
        tops.put(Blocks.SMOOTH_STONE_SLAB.defaultBlockState(), 0.5);
        tops.put(Blocks.WHITE_CARPET.defaultBlockState(), 1 / 16.0);
        tops.put(Blocks.FARMLAND.defaultBlockState(), 15 / 16.0);
        tops.put(Blocks.DIRT_PATH.defaultBlockState(), 15 / 16.0);
        tops.put(Blocks.SOUL_SAND.defaultBlockState(), 1.0);
        tops.put(Blocks.MUD.defaultBlockState(), 1.0);
        tops.put(Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 3), 6 / 16.0);
        tops.put(Blocks.WATER.defaultBlockState(), 8 / 9.0);
        tops.put(Blocks.STONE.defaultBlockState(), 1.0);
        tops.put(Blocks.OAK_FENCE.defaultBlockState(), 1.0);
        try {
            helper.setBlock(pos.below(), Blocks.STONE);
            tops.forEach((block, top) -> {
                helper.setBlock(pos, block);
                double ground = FxMath.ground(level, helper.absolutePos(pos));
                helper.assertTrue(helper.getBlockState(pos) == block && Math.abs(ground - top) < 1e-6,
                        "The ground of " + block + " lies at " + ground + " instead of " + top);
            });
        } finally {
            helper.setBlock(pos, Blocks.AIR);
            helper.setBlock(pos.below(), Blocks.AIR);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aSignInViewStandsBeforeTheWall(GameTestHelper helper) {
        var level = helper.getLevel();
        Vec3 look = new Vec3(0, 0, 1), right = new Vec3(-1, 0, 0), up = new Vec3(0, 1, 0);
        double wall = helper.absoluteVec(new Vec3(0, 0, 2)).z;
        // above the barriers that the game puts round a test
        BlockPos low = new BlockPos(1, 11, 2), high = low.above();
        try {
            for (var block : new BlockState[] {Blocks.AIR.defaultBlockState(), Blocks.STONE.defaultBlockState(),
                    Blocks.GLASS.defaultBlockState()}) {
                helper.setBlock(low, block);
                helper.setBlock(high, block);
                for (double gap : new double[] {0.2, 0.3, 0.5, 0.8}) {
                    Vec3 eye = helper.absoluteVec(new Vec3(1.5, 12.5, 2 - gap));
                    for (var sign : List.of(FxPlaces.besideHand(1), FxPlaces.besideHand(-1))) {
                        Vec3[] points = new Vec3[5];
                        for (int i = 0; i < 5; i++) {
                            int x = i == 4 ? 0 : i % 2 * 2 - 1, y = i == 4 ? 0 : i / 2 * 2 - 1;
                            points[i] = FxPlaces.inView(eye, look, right, up, 70, sign.x() + x * sign.halfWidth(),
                                    sign.y() + y * sign.halfHeight(), sign.ahead());
                        }
                        float near = FxPlaces.clear(level, eye, points);
                        boolean free = block.isAir() || sign.ahead() < gap;
                        helper.assertTrue(free ? near == 1 : near < 1 && sign.ahead() * near < wall - eye.z,
                                block + " at " + gap + " hides " + sign + " drawn at " + near);
                        helper.assertTrue(sign.ahead() * near > 0.05, "The game cuts off " + sign + " drawn at " + near);
                    }
                }
            }
        } finally {
            helper.setBlock(low, Blocks.AIR);
            helper.setBlock(high, Blocks.AIR);
        }
        Vec3 eye = new Vec3(4, 70, -3);
        for (double far : new double[] {0.1, 0.3, 0.6}) {
            Vec3 place = eye.add(0.6 * far, 0, -0.8 * far), at = FxPlaces.behind(eye, place, 0.3);
            // the flash of a hit is drawn this much nearer to the eye, at most half the way
            Vec3 seen = at.add(eye.subtract(at).normalize().scale(Math.min(0.3, at.distanceTo(eye) / 2)));
            helper.assertTrue(seen.distanceTo(place) < 1e-9, "A flash meant " + far + " before the eye is seen at " + seen);
        }
        helper.succeed();
    }
}
