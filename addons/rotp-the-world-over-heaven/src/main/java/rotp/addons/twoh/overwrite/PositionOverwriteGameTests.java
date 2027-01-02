package rotp.addons.twoh.overwrite;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.CorpsePower;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohTestIsolation;
import rotp.addons.twoh.overwrite.OverwritePosition.Check;
import rotp.addons.twoh.overwrite.OverwritePosition.Status;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.position.PositionInput;
import rotp.addons.twoh.realm.RealmArrivalFixtures;

import static rotp.addons.twoh.TheWorldOverHeavenAddon.id;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PositionOverwriteGameTests {
    private static final PositionInput DEFAULT = PositionInput.Default.INSTANCE;
    private static final Vec3 NETHER_POINT = new Vec3(256.5, 180, 256.5);

    private PositionOverwriteGameTests() {}

    @GameTest(template = "empty", batch = "twohCorpsePosition")
    public static void legsChangeBanishDestinationAndReturn(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var author = scene.author;
            Cow first = scene.cow(2);
            Cow second = scene.cow(4);
            Vec3 origin = first.position();
            Vec3 far = scene.point(49.125, 8, 0.625);
            scene.floor(scene.level, far);
            var coordinates = new PositionInput.Coordinates(scene.level.dimension().location(), far);

            var base = check(author, "pos_banish", false, coordinates, first);
            helper.assertTrue(base.status() == Status.OK && base.plan().charges().getFirst().baseCost() == 20
                            && base.plan().charges().getFirst().way() == OverwritePosition.Way.SENT,
                    "BASE_FAR_BANISH: coordinates beyond 32 blocks must be legal at base cost 20");
            var baseResult = OverwritePosition.apply(base.plan(), 40);
            helper.assertTrue(baseResult.changed() && near(first.position(), far),
                    "BASE_EXACT_BANISH: the cast must use the selected fractional coordinates");
            first.setPos(origin);

            var nether = scene.nether();
            var air = new PositionInput.Coordinates(scene.level.dimension().location(), scene.point(7.5, 20, 0.5));
            var cross = new PositionInput.Coordinates(nether.dimension().location(), NETHER_POINT);
            expect(helper, Status.CORPSE_PART_REQUIRED, check(author, "pos_banish", false, air, first),
                    "BASE_MIDAIR_REFUSED");
            expect(helper, Status.CORPSE_PART_REQUIRED, check(author, "pos_banish", false, cross, first),
                    "BASE_CROSS_DIMENSION_REFUSED");
            expect(helper, Status.CORPSE_PART_REQUIRED, check(author, "pos_banish", false, coordinates, first, second),
                    "BASE_MULTI_BANISH_REFUSED");
            expect(helper, Status.WRONG_TARGET, check(author, "pos_banish", true, coordinates, first, first),
                    "DUPLICATE_TARGET_REFUSED");
            var lava = scene.point(7.5, 8, 0.5);
            scene.set(scene.level, BlockPos.containing(lava), Blocks.LAVA.defaultBlockState());
            expect(helper, Status.POSITION_UNSAFE, check(author, "pos_banish", true,
                    new PositionInput.Coordinates(scene.level.dimension().location(), lava), first), "LEGS_LAVA_REFUSED");
            expect(helper, Status.POSITION_UNSAFE, check(author, "pos_banish", true,
                    new PositionInput.Coordinates(scene.level.dimension().location(),
                            new Vec3(scene.level.getWorldBorder().getMaxX() + 1, 64, 0)), first), "WORLD_BORDER_REFUSED");
            expect(helper, Status.POSITION_UNSAFE, check(author, "pos_banish", true,
                    new PositionInput.Coordinates(scene.level.dimension().location(),
                            origin.with(net.minecraft.core.Direction.Axis.Y, scene.level.getMinBuildHeight() - 1)), first),
                    "VOID_DESTINATION_REFUSED");

            nether.getChunk(BlockPos.containing(NETHER_POINT));
            var enhanced = check(author, "pos_banish", true, cross, first, second);
            expect(helper, Status.OK, enhanced, "LEGS_CROSS_DIMENSION_MIDAIR_MULTI_ALLOWED");
            var charges = enhanced.plan().charges();
            helper.assertTrue(charges.size() == 2 && charges.stream().allMatch(charge -> charge.baseCost() == 20
                            && charge.way() == OverwritePosition.Way.DROPPED)
                            && Math.abs(charges.getFirst().factor()
                                - Math.min(8, 1 + Math.floor(origin.distanceTo(NETHER_POINT) / 64) / 4) * 2) < 1.0E-12,
                    "BANISH_PRICE: apply distance and dimension per target, and the life of whoever falls");
            var applied = OverwritePosition.apply(enhanced.plan(), 1050);
            scene.entities.addAll(applied.targets());
            helper.assertTrue(applied.targets().size() == 2 && applied.targets().stream().allMatch(
                            entity -> entity.level() == nether && entity.getY() == NETHER_POINT.y)
                            && near(applied.targets().getFirst().position(), NETHER_POINT)
                            && !applied.targets().getFirst().getBoundingBox().intersects(
                                applied.targets().getLast().getBoundingBox()),
                    "LEGS_MULTI_PLACEMENT: both targets must move across worlds without overlapping");

            Entity moved = applied.targets().getFirst();
            helper.assertTrue(moved.changeDimension(transition(scene.level, origin)) == null && moved.level() == nether,
                    "BANISH_RETURN_LOCK: the real return transit must be blocked after cross-world banishment");
            var lock = moved.getPersistentData().getList("rotp_twoh:banish_returns", Tag.TAG_COMPOUND).getCompound(0);
            helper.assertTrue(lock.getLong("expires") == OverwritePosition.now(scene.level) + 1200,
                    "BANISH_DURATION: the return lock must last 1200 server ticks");
            lock.putLong("expires", OverwritePosition.now(scene.level));
            var returned = moved.changeDimension(transition(scene.level, origin));
            helper.assertTrue(returned != null && returned.level() == scene.level && near(returned.position(), origin),
                    "BANISH_EXPIRES: return must work at the expiry tick");
            scene.entities.add(returned);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohPositionChunkReadiness")
    public static void banishRejectsAColdChunkUnderTheLandingFootprint(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var target = scene.cow(3);
            Vec3 original = target.position();
            var level = scene.level;
            var source = level.getChunkSource();
            int coldX = 1024;
            int chunkZ = 1024;
            double boundary = coldX * 16.0;
            Vec3 landing = new Vec3(boundary - 0.25, level.getMaxBuildHeight() - 8, chunkZ * 16 + 8.5);
            level.getChunk(coldX - 1, chunkZ);
            helper.assertTrue(source.getChunkNow(coldX - 1, chunkZ) != null && source.getChunkNow(coldX, chunkZ) == null
                            && target.getBbWidth() / 2 > boundary - landing.x,
                    "BANISH_COLD_FIXTURE: the landing center is in a full chunk and the hitbox crosses into a cold chunk");
            var input = new PositionInput.Coordinates(level.dimension().location(), landing);
            var refused = check(scene.author, "pos_banish", true, input, target);
            helper.assertTrue(source.getChunkNow(coldX, chunkZ) == null,
                    "BANISH_COLD_FOOTPRINT: planning loaded an adjacent destination chunk");
            expect(helper, Status.POSITION_UNSAFE, refused, "BANISH_COLD_DESTINATION");
            helper.assertTrue(refused.plan() == null && near(target.position(), original),
                    "BANISH_COLD_NO_EFFECT: an unready landing must leave no chargeable plan or movement");

            level.getChunk(coldX, chunkZ);
            expect(helper, Status.CORPSE_PART_REQUIRED, check(scene.author, "pos_banish", false, input, target),
                    "BANISH_READY_BASE_MIDAIR_RESTRICTION");
            expect(helper, Status.OK, check(scene.author, "pos_banish", true, input, target),
                    "BANISH_READY_FOOTPRINT");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohCorpsePosition")
    public static void banishCrosshairUsesTheServerHit(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var author = scene.author;
            var victim = scene.cow(3);
            var landing = scene.point(-2.5, 8, 0.5);
            scene.floor(scene.level, landing);
            author.moveTo(landing.add(0, 5, 0), 0, 90);
            apply(helper, check(author, "pos_banish", false, PositionInput.Crosshair.INSTANCE, victim));
            helper.assertTrue(near(victim.position(), landing),
                    "CROSSHAIR_HIT: base banishment must land on the block selected by the server ray");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohCorpsePosition")
    public static void positionMovesItemsAndUnoccupiedVehicles(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            scene.line();
            scene.author.setYRot(-90);
            var source = scene.point(3.5, 8, 0.5);
            var item = new ItemEntity(scene.level, source.x, source.y, source.z, new ItemStack(Items.DIAMOND));
            scene.level.addFreshEntity(item);
            scene.entities.add(item);
            var originalItem = item.getItem().copy();
            var pull = check(scene.author, "pos_pull", false, DEFAULT, item);
            helper.assertValueEqual(pull.plan().charges().getFirst().baseCost(), 1.0, "The base of pulling a dropped stack");
            apply(helper, pull);
            helper.assertTrue(near(item.position(), scene.point(-1.5, 8, 0.5)) && ItemStack.matches(item.getItem(), originalItem),
                    "PULL_ITEM must move the selected dropped stack");

            var boat = helper.spawn(EntityType.BOAT, new BlockPos(7, 8, 0));
            scene.entities.add(boat);
            var landing = scene.point(5.5, 8, 0.5);
            var coordinates = new PositionInput.Coordinates(scene.level.dimension().location(), landing);
            var banish = check(scene.author, "pos_banish", false, coordinates, boat);
            helper.assertValueEqual(banish.plan().charges().getFirst().baseCost(), 7.0, "The base of sending a boat away");
            apply(helper, banish);
            helper.assertTrue(near(boat.position(), landing), "BANISH_VEHICLE must move the selected boat");
            var passenger = scene.cow(5);
            helper.assertTrue(passenger.startRiding(boat, true), "Could not put a passenger in the test boat");
            expect(helper, Status.NO_PERMISSION, check(scene.author, "pos_banish", false,
                    new PositionInput.Coordinates(scene.level.dimension().location(), source), boat),
                    "VEHICLE_PASSENGER is not a selected target");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohCorpsePosition")
    public static void legsOpenMultiPullAndMarkedPairSwap(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var author = scene.author;
            author.setYRot(-90);
            scene.line();
            Cow first = scene.cow(3);
            Cow second = scene.cow(6);
            Vec3 firstOrigin = first.position();
            Vec3 secondOrigin = second.position();
            Vec3 authorOrigin = author.position();
            expect(helper, Status.CORPSE_PART_REQUIRED, check(author, "pos_pull", false, DEFAULT, first, second),
                    "BASE_PULL_SINGLE_ONLY");
            apply(helper, check(author, "pos_pull", true, DEFAULT, first, second));
            helper.assertTrue(first.position().distanceToSqr(authorOrigin) < 16
                            && second.position().distanceToSqr(authorOrigin) < 16
                            && !first.getBoundingBox().intersects(second.getBoundingBox()),
                    "LEGS_PULL_MANY: both targets must move in front of their author");
            first.setPos(firstOrigin);
            second.setPos(secondOrigin);
            expect(helper, Status.CORPSE_PART_REQUIRED, check(author, "pos_swap", false, DEFAULT, first, second),
                    "BASE_PAIR_REFUSED");
            expect(helper, Status.WRONG_TARGET, check(author, "pos_swap", true, DEFAULT, first, author),
                    "MARKED_PAIR_EXCLUDES_AUTHOR");
            apply(helper, check(author, "pos_swap", true, DEFAULT, first, second));
            helper.assertTrue(near(first.position(), secondOrigin) && near(second.position(), firstOrigin)
                            && near(author.position(), authorOrigin),
                    "LEGS_MARKED_SWAP: both marks must exchange places while the author stays put");

        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohCorpsePosition")
    public static void legsOpenFourReturnPointsAcrossWorlds(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            ServerPlayer author = scene.author;
            Cow victim = scene.cow(3);
            scene.line();
            Vec3 original = author.position();
            Vec3 away = scene.point(0.5, 8, 0.5);
            var saveZero = new PositionInput.ReturnPoint(0, true);
            var useZero = new PositionInput.ReturnPoint(0, false);
            var saveFourth = new PositionInput.ReturnPoint(3, true);
            var useFourth = new PositionInput.ReturnPoint(3, false);
            var baseSave = check(author, "pos_recall", false, saveZero, author);
            expect(helper, Status.OK, baseSave, "BASE_RETURN_SAVE");
            helper.assertTrue(baseSave.plan().charges().isEmpty(), "Saving a return point must be free");
            apply(helper, baseSave);
            expect(helper, Status.CORPSE_PART_REQUIRED, check(author, "pos_recall", false, saveFourth, author),
                    "BASE_RETURN_SINGLE_SLOT");
            expect(helper, Status.CORPSE_PART_REQUIRED, check(author, "pos_recall", false, useZero, victim),
                    "BASE_RETURN_SELF_ONLY");
            author.setPos(away);
            apply(helper, check(author, "pos_recall", false, useZero, author));
            helper.assertTrue(near(author.position(), original), "BASE_RETURN_LOCATION did not match the saved point");
            var staleRecall = check(author, "pos_recall", true, useZero, author);
            expect(helper, Status.OK, staleRecall, "B42 local recall can be planned before native travel");

            var nether = scene.nether();
            scene.floor(nether, NETHER_POINT);
            helper.assertTrue(author.changeDimension(transition(nether, NETHER_POINT)) == author,
                    "Return-point fixture did not enter the second dimension");
            apply(helper, check(author, "pos_recall", true, saveFourth, author));
            helper.assertTrue(!OverwritePosition.apply(staleRecall.plan(), 0).changed() && author.level() == nether,
                    "B42 a stale local recall cannot move its holder across dimensions");
            expect(helper, Status.CORPSE_PART_REQUIRED, check(author, "pos_recall", false, useZero, author),
                    "BASE_RETURN_CROSS_DIMENSION_REFUSED");
            var home = check(author, "pos_recall", true, useZero, author);
            helper.assertTrue(home.status() == Status.OK && home.plan().charges().getFirst().baseCost() == 5
                            && home.plan().charges().getFirst().factor() == 1,
                    "A recall to another world costs what every recall costs: " + home.status());
            apply(helper, home);
            helper.assertTrue(author.level() == scene.level && near(author.position(), original),
                    "The legs did not bring their holder home from another world");
            author.setPos(away);
            var returned = apply(helper, check(author, "pos_recall", true, useZero, victim)).targets().getFirst();
            helper.assertTrue(returned.level() == scene.level && near(returned.position(), original),
                    "LEGS_MARKED_LOCAL_RETURN must send a selected mark to a point in its current world");
            var sent = apply(helper, check(author, "pos_recall", true, useFourth, victim)).targets().getFirst();
            scene.entities.add(sent);
            helper.assertTrue(sent.level() == nether && near(sent.position(), NETHER_POINT)
                            && author.level() == scene.level, "The legs did not send a marked target to another world");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohCorpsePosition")
    public static void recallNeitherEntersNorLeavesAParallelWorldOrAHeaven(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var author = scene.author;
            scene.line();
            var use = new PositionInput.ReturnPoint(0, false);
            for (String closed : List.of("rotp_d4c:parallel_world", "rotp_d4c:parallel/minecraft/overworld",
                    "rotp_twoh:over_heaven")) {
                apply(helper, check(author, "pos_recall", true, new PositionInput.ReturnPoint(0, true), author));
                var points = author.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG)
                        .getCompound("rotp_twoh:return_points");
                points.getCompound("0").putString("dimension", closed);
                expect(helper, Status.NO_PERMISSION, check(author, "pos_recall", true, use, author), "Recall into " + closed);
                var world = ResourceLocation.parse(closed);
                var home = Level.OVERWORLD.location();
                helper.assertTrue(OverwritePosition.recallCloses(world, home) && !OverwritePosition.recallCloses(world, world)
                        && !OverwritePosition.recallCloses(home, Level.NETHER.location()), "The ways out of " + closed);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_cold_cross_world_recall", timeoutTicks = 200)
    public static void recallReachesAPointWhoseGroundIsNotLoaded(GameTestHelper helper) {
        var scene = new Scene(helper);
        helper.testInfo.addListener(new GameTestListener() {
            @Override public void testStructureLoaded(GameTestInfo test) {}
            @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { scene.close(); }
            @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { scene.close(); }
            @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
        });
        var author = scene.author;
        var level = scene.level;
        var far = new Vec3(100_000.5, level.getMinBuildHeight() + 4, 100_000.5);
        apply(helper, check(author, "pos_recall", true, new PositionInput.ReturnPoint(0, true), author));
        author.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getCompound("rotp_twoh:return_points")
                .put("0", PositionRestrictions.point(level.dimension().location(), far));
        var nether = scene.nether();
        scene.floor(nether, NETHER_POINT);
        helper.assertTrue(author.changeDimension(transition(nether, NETHER_POINT)) == author, "Could not leave the world");
        helper.assertTrue(!level.hasChunkAt(BlockPos.containing(far)), "The far ground is loaded already");
        var point = new PositionInput.ReturnPoint(0, false);
        var recall = check(author, "pos_recall", true, point, author);
        expect(helper, Status.OK, recall, "Cold recall preflight");
        var replies = new ArrayList<Status>();
        var arrivals = new ArrayList<OverwritePosition.Applied>();
        helper.assertTrue(OverwritePosition.awaitReturn(author, author, point, status -> {
            replies.add(status);
            if (status == Status.OK) arrivals.add(OverwritePosition.apply(recall.plan(), 200));
        }) && replies.isEmpty() && author.level() == nether, "The return did not wait for its ground");
        var pacer = new RealmArrivalFixtures.Pacer(level);
        helper.startSequence().thenWaitUntil(() -> {
            if (replies.isEmpty()) pacer.waitATick();
            helper.assertTrue(!replies.isEmpty(), "Waiting for the return ticket");
        }).thenExecute(() -> {
            helper.assertTrue(replies.equals(List.of(Status.OK)) && arrivals.size() == 1 && arrivals.getFirst().changed(),
                    "Position order execution refused an approved plan: " + replies);
            helper.assertTrue(author.level() == level && near(author.position(), far), "He arrived at " + author.position());
        }).thenSucceed();
    }

    @GameTest(template = "empty", batch = "twohCorpsePosition")
    public static void banishingNeitherEntersNorLeavesAParallelWorldOrAHeaven(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            scene.line();
            var cow = scene.cow(3);
            for (String world : List.of("rotp_d4c:parallel_world", "rotp_d4c:parallel/minecraft/overworld", "rotp_twoh:over_heaven")) {
                expect(helper, Status.NO_PERMISSION, check(scene.author, "pos_banish", true,
                        new PositionInput.Coordinates(ResourceLocation.parse(world), cow.position()), cow), "Banish into " + world);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohCorpsePosition")
    public static void legsRewindTenSecondsWithHistoricalFacingAndMotion(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var author = scene.author;
            Cow cow = scene.cow(3);
            expect(helper, Status.POSITION_HISTORY_UNAVAILABLE, check(author, "pos_rewind", false, DEFAULT, cow),
                    "MISSING_REWIND_HISTORY");
            long now = OverwritePosition.now(scene.level);
            var older = scene.point(5.5, 14, 1.5);
            var recent = scene.point(6.5, 14, 1.5);
            scene.floor(scene.level, older);
            scene.floor(scene.level, recent);
            var olderSpeed = new Vec3(0.4, -0.3, 0.2);
            var currentSpeed = new Vec3(-0.25, -0.7, 0.2);
            cow.moveTo(older, 75, 25);
            cow.setDeltaMovement(olderSpeed);
            PositionHistory.capture(cow, now - 200);
            cow.moveTo(recent, 15, 12);
            PositionHistory.capture(cow, now - 60);
            cow.moveTo(scene.point(2.5, 14, 1.5), -34, -13);
            cow.setDeltaMovement(currentSpeed);
            apply(helper, check(author, "pos_rewind", false, DEFAULT, cow));
            helper.assertTrue(near(cow.position(), recent) && cow.getYRot() == -34 && cow.getXRot() == -13
                            && cow.getDeltaMovement().equals(currentSpeed),
                    "BASE_REWIND_60: only position must come from the frame exactly 60 ticks ago");
            apply(helper, check(author, "pos_rewind", true, DEFAULT, cow));
            helper.assertTrue(near(cow.position(), older) && cow.getYRot() == 75 && cow.getXRot() == 25
                            && cow.getDeltaMovement().equals(olderSpeed),
                    "LEGS_REWIND_200: the 200-tick frame must restore position, direction and velocity");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohCorpsePosition")
    public static void legsThrowWhileBaseClearsMomentumAndFallDistance(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var author = scene.author;
            Cow subject = scene.cow(3);
            subject.setDeltaMovement(2, -2, 1);
            subject.fallDistance = 9;
            var stop = check(author, "pos_momentum", false, DEFAULT, subject);
            expect(helper, Status.OK, stop, "BASE_MOMENTUM_STOP");
            helper.assertTrue(stop.plan().charges().getFirst().baseCost() == 2, "MOMENTUM_STOP_COST must use B=2");
            apply(helper, stop);
            helper.assertTrue(subject.getDeltaMovement().equals(Vec3.ZERO) && subject.fallDistance == 0,
                    "MOMENTUM_STOP clears velocity and fall distance");
            var input = new PositionInput.Throw(new Vec3(-20, 10, 5));
            expect(helper, Status.CORPSE_PART_REQUIRED, check(author, "pos_momentum", false, input, subject),
                    "BASE_MOMENTUM_THROW_REFUSED");
            expect(helper, Status.WRONG_TARGET, check(author, "pos_momentum", true,
                    new PositionInput.Throw(Vec3.ZERO), subject), "ZERO_THROW_DIRECTION_REFUSED");
            var thrown = check(author, "pos_momentum", true, input, subject);
            expect(helper, Status.OK, thrown, "LEGS_MOMENTUM_THROW_ALLOWED");
            helper.assertTrue(thrown.plan().charges().getFirst().baseCost() == 20, "MOMENTUM_THROW_COST must use B=20");
            apply(helper, thrown);
            helper.assertTrue(near(subject.getDeltaMovement(), input.direction().normalize().scale(1.5)),
                    "MOMENTUM_THROW must use the requested direction at the server speed");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohCorpsePosition")
    public static void anchorClampsMovementAndWithLegsBlocksDirectTeleport(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            scene.line();
            Cow subject = scene.cow(0);
            Vec3 origin = subject.position();
            apply(helper, check(scene.author, "pos_anchor", false, DEFAULT, subject));
            subject.move(MoverType.SELF, new Vec3(7, 0, 0));
            helper.assertTrue(Math.abs(subject.position().distanceTo(origin) - 6) < 1.0E-6,
                    "BASE_ANCHOR_MOVEMENT: movement must stop 6 blocks from the anchor");
            Vec3 near = origin.add(1, 0, 0);
            subject.teleportTo(near.x, near.y, near.z);
            helper.assertTrue(near(subject.position(), near), "BASE_ANCHOR allows teleporting within its sphere");

            apply(helper, check(scene.author, "pos_anchor", true, DEFAULT, subject));
            var strict = origin.add(2, 0, 0);
            subject.teleportTo(strict.x, strict.y, strict.z);
            helper.assertTrue(near(subject.position(), near), "LEGS_ANCHOR_DIRECT: a direct teleport must be blocked");
            helper.assertTrue(subject.changeDimension(transition(scene.nether(), NETHER_POINT)) == null,
                    "LEGS_ANCHOR_DIMENSION: a direct dimension transition must be blocked");
            var written = OverwriteStates.records(subject).getLast();
            helper.assertTrue(OverwriteStates.restore(subject, written.id()), "Anchor state could not be restored");
            subject.teleportTo(strict.x, strict.y, strict.z);
            helper.assertTrue(near(subject.position(), strict), "RESTORE_CLEARS_ANCHOR immediately");
        }
        helper.succeed();
    }

    private static Check check(ServerPlayer author, String operation, boolean legs, PositionInput input, Entity... targets) {
        var definition = Objects.requireNonNull(OverwriteDefinitions.current().operation(id(operation)), operation);
        var limits = TwohCorpseLimits.forParts(definition.id(), legs ? CorpsePower.BOTH_LEGS : Set.of());
        return OverwritePosition.plan(author, definition, List.of(targets), input, limits);
    }

    private static OverwritePosition.Applied apply(GameTestHelper helper, Check check) {
        expect(helper, Status.OK, check, "Position order preflight");
        var result = OverwritePosition.apply(Objects.requireNonNull(check.plan()), 200);
        helper.assertTrue(result.changed(), "Position order execution refused an approved plan");
        return result;
    }

    private static void expect(GameTestHelper helper, Status expected, Check check, String anchor) {
        helper.assertTrue(check.status() == expected, anchor + ": expected " + expected + ", got " + check.status());
    }

    private static boolean near(Vec3 first, Vec3 second) {
        return first.distanceToSqr(second) < 1.0E-10;
    }

    private static DimensionTransition transition(ServerLevel level, Vec3 destination) {
        return new DimensionTransition(level, destination, Vec3.ZERO, 0, 0, DimensionTransition.PLACE_PORTAL_TICKET);
    }

    private record Spot(ServerLevel level, BlockPos position) {}

    private static final class Scene implements AutoCloseable {
        final GameTestHelper helper;
        final ServerLevel level;
        final ServerPlayer author;
        final EmbeddedChannel channel;
        final List<Entity> entities = new ArrayList<>();
        final Map<Spot, BlockState> previous = new LinkedHashMap<>();

        Scene(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            UUID uuid = UUID.randomUUID();
            var profile = new GameProfile(uuid, "position" + uuid.toString().substring(0, 8));
            author = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault());
            var transport = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(transport);
            author.connection = new ServerGamePacketListenerImpl(level.getServer(), transport, author,
                    CommonListenerCookie.createInitial(profile, false)) {
                @Override
                public void send(Packet<?> packet, PacketSendListener listener) {}
            };
            author.setPos(point(-3.5, 8, 0.5));
            level.addNewPlayer(author);
            TwohTestIsolation.of(helper).guard(author);
        }

        Vec3 point(double x, double y, double z) {
            return helper.absoluteVec(new Vec3(x, y, z));
        }

        ServerLevel nether() {
            return Objects.requireNonNull(level.getServer().getLevel(Level.NETHER), "GameTest needs a second dimension");
        }

        Cow cow(int x) {
            var cow = helper.spawn(EntityType.COW, new BlockPos(x, 8, 0));
            cow.setNoGravity(true);
            entities.add(cow);
            return cow;
        }

        void line() {
            for (int x = -8; x <= 9; x++) {
                floor(level, point(x + 0.5, 8, 0.5));
            }
        }

        void floor(ServerLevel level, Vec3 feet) {
            set(level, BlockPos.containing(feet).below(), Blocks.STONE.defaultBlockState());
        }

        void set(ServerLevel level, BlockPos pos, BlockState state) {
            previous.putIfAbsent(new Spot(level, pos), level.getBlockState(pos));
            level.setBlockAndUpdate(pos, state);
        }

        @Override
        public void close() {
            author.discard();
            channel.finishAndReleaseAll();
            entities.forEach(Entity::discard);
            previous.forEach((spot, state) -> spot.level().setBlockAndUpdate(spot.position(), state));
        }
    }
}
