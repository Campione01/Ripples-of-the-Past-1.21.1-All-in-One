package rotp.addons.twoh;

import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import javax.annotation.Nullable;

import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.blackhole.BlackHoleAim;
import rotp.addons.twoh.blackhole.BlackHoleRuntime;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.conversion.ConversionService.RecordView;
import rotp.addons.twoh.overwrite.conversion.VesselLocations.Kind;
import rotp.core.api.history.SilentBlocks;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** A being that is a block has the whole nature of that block, and lives as long as the block goes on. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohVesselBlockGameTests {
    private static final String BATCH = "twoh_vessel_block";
    private static final BlockPos AT = new BlockPos(2, 2, 2);
    private static final BlockPos BESIDE = AT.east();

    private TwohVesselBlockGameTests() {}

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void aMadeBlockFlowsGoesOutAndFallsLikeAnyOther(GameTestHelper helper) {
        var scene = new Scene(helper);
        var high = new BlockPos(2, 5, 5);
        scene.basin(AT, BESIDE);
        scene.turn(Blocks.WATER, AT);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(helper.getBlockState(BESIDE).is(Blocks.WATER), "The water does not flow"))
                .thenExecute(() -> {
                    scene.undo(AT);
                    helper.setBlock(BESIDE, Blocks.AIR);
                    scene.turn(Blocks.FIRE, AT);
                    helper.assertTrue(scene.level.getBlockTicks().hasScheduledTick(helper.absolutePos(AT), Blocks.FIRE), "The fire does not burn");
                    helper.setBlock(BESIDE, Blocks.WATER);
                })
                .thenWaitUntil(() -> scene.assertKilledBy(null, "the water that put the fire out"))
                .thenExecute(() -> {
                    helper.setBlock(BESIDE, Blocks.AIR);
                    scene.turn(Blocks.SAND, high);
                })
                .thenWaitUntil(() -> scene.assertStands(Blocks.SAND, high.below(3)))
                .thenExecute(() -> scene.undo(high.below(3)))
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void whoeverDestroysTheBlockHasKilledTheBeing(GameTestHelper helper) {
        var scene = new Scene(helper);
        var player = scene.player();
        scene.turn(Blocks.OAK_PLANKS, AT);
        helper.assertTrue(scene.level.destroyBlock(helper.absolutePos(AT), true, scene.stand()), "The planks were not broken");
        scene.assertKilledBy(player, "the fist of his Stand");

        scene.turn(Blocks.TORCH, AT);
        helper.assertTrue(player.gameMode.destroyBlock(helper.absolutePos(AT.below())), "The block under the torch was not mined");
        scene.assertKilledBy(player, "whoever mined what it stood on");

        helper.setBlock(AT.below(), Blocks.DIRT);
        scene.turn(Blocks.SHORT_GRASS, AT);
        scene.use(new ItemStack(Items.STONE), AT);
        helper.startSequence()
                .thenIdle(1)
                .thenExecute(() -> {
                    helper.assertTrue(helper.getBlockState(AT).is(Blocks.STONE), "Nothing was built over the grass");
                    scene.assertKilledBy(player, "whoever built over it");
                    helper.setBlock(AT, Blocks.AIR);
                    scene.turn(Blocks.GOLD_BLOCK, AT);
                    SilentBlocks.set(scene.level, helper.absolutePos(AT), Blocks.AIR.defaultBlockState());
                })
                .thenIdle(1)
                .thenExecute(() -> scene.assertKilledBy(null, "an erasure without a sound"))
                .thenSucceed();
    }

    /** A black hole pulls at everything around it, so nothing else may run beside this one. */
    @GameTest(template = "empty", batch = BATCH + "_black_hole", timeoutTicks = 200)
    public static void whatHisBlackHoleTakesHeHasKilled(GameTestHelper helper) {
        var scene = new Scene(helper);
        var player = scene.player();
        var centre = new BlockPos(4, 12, 4);
        TwohSoulEnergy.set(player, 10_000);
        scene.turn(Blocks.DIRT, centre.east(2));
        var refused = BlackHoleRuntime.open(player, scene.stand(),
                new BlackHoleAim.Target(helper.absoluteVec(Vec3.atCenterOf(centre)), false, 2), 0);
        helper.assertTrue(refused == null, "The black hole did not open: " + refused);
        helper.startSequence()
                .thenWaitUntil(() -> scene.assertKilledBy(player, "the black hole that took his block"))
                .thenExecute(() -> scene.turn(new ConversionResult(ConversionResult.Kind.ITEM, BuiltInRegistries.ITEM.getKey(Items.STICK)),
                        Vec3.atBottomCenterOf(centre.west(2))))
                .thenWaitUntil(() -> scene.assertKilledBy(player, "the black hole that swallowed him as an item"))
                .thenExecute(() -> {
                    // What it has pulled up from all around must not lie in the way of the next test.
                    var around = new AABB(helper.absolutePos(centre)).inflate(16);
                    BlackHoleRuntime.zeroInRegion(scene.level, around, player);
                    scene.level.getEntities((Entity) null, around, thing -> !(thing instanceof LivingEntity)).forEach(Entity::discard);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aDoorAndABedStandWhole(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.turn(Blocks.OAK_DOOR, AT);
        helper.assertBlockPresent(Blocks.OAK_DOOR, AT);
        helper.assertBlockPresent(Blocks.OAK_DOOR, AT.above());
        scene.undo(AT);
        helper.assertBlockPresent(Blocks.AIR, AT.above());

        scene.turn(Blocks.OAK_DOOR, AT);
        helper.assertTrue(scene.player().gameMode.destroyBlock(helper.absolutePos(AT.above())), "The upper half was not mined");
        scene.assertKilledBy(scene.player(), "whoever mined half of the door");
        helper.assertBlockPresent(Blocks.AIR, AT);

        helper.setBlock(BESIDE.below(), Blocks.DIRT);
        helper.setBlock(BESIDE, Blocks.SHORT_GRASS);
        scene.turn(Blocks.RED_BED, AT);
        helper.assertBlockPresent(Blocks.RED_BED, AT);
        helper.assertBlockPresent(Blocks.RED_BED, BESIDE);
        scene.undo(AT);
        helper.assertBlockPresent(Blocks.SHORT_GRASS, BESIDE);

        scene.basin(AT);
        scene.basin(AT.above());
        var zombie = helper.spawn(EntityType.ZOMBIE, AT);
        var refused = ConversionService.convert(scene.player(), zombie, block(Blocks.RED_BED), 100, null, () -> true);
        helper.assertValueEqual(refused.code(), ResultCode.POSITION_UNSAFE, "The answer for a bed in a hole");
        helper.assertTrue(zombie.isAlive() && helper.getBlockState(AT).isAir(), "A refused form must change nothing");
        zombie.discard();
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aPistonTakesTheBeingAlong(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.turn(Blocks.OAK_PLANKS, BESIDE);
        helper.setBlock(AT, Blocks.PISTON.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST));
        helper.setBlock(AT.west(), Blocks.REDSTONE_BLOCK);
        helper.startSequence()
                .thenWaitUntil(() -> scene.assertStands(Blocks.OAK_PLANKS, BESIDE.east()))
                .thenExecute(() -> {
                    scene.undo(BESIDE.east());
                    helper.setBlock(AT.west(), Blocks.AIR);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void anEndermanTakesTheBeingAlong(GameTestHelper helper) {
        var scene = new Scene(helper);
        var away = new BlockPos(3, 2, 5);
        scene.turn(Blocks.MELON, AT);
        var enderman = helper.spawn(EntityType.ENDERMAN, BESIDE);
        TwohTestIsolation.of(helper).guard(enderman);
        scene.take(enderman);
        enderman.setPos(helper.absoluteVec(Vec3.atBottomCenterOf(away)));
        scene.until(enderman, 10, () -> enderman.getCarriedBlock() == null);
        var set = scene.cell();
        scene.assertStands(Blocks.MELON, set);
        helper.assertTrue(!set.equals(AT), "The enderman did not set the melon down elsewhere");

        scene.take(enderman);
        scene.undo(away);
        helper.assertTrue(enderman.getCarriedBlock() == null, "The enderman still holds what is a zombie again");
        enderman.discard();
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aBucketTakesTheBeingAlong(GameTestHelper helper) {
        var scene = new Scene(helper);
        var player = scene.player();
        var other = BESIDE.east();
        scene.basin(AT);
        scene.basin(other);
        scene.turn(Blocks.WATER, AT);
        player.setPos(helper.absoluteVec(Vec3.atBottomCenterOf(BESIDE.above())));
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BUCKET));
        scene.useTowards(new Vec3(2.5, 2.8, 2.5));
        helper.startSequence()
                .thenIdle(1)
                .thenExecute(() -> {
                    scene.assertHeld(Items.WATER_BUCKET);
                    helper.assertBlockPresent(Blocks.AIR, AT);
                    scene.useTowards(new Vec3(4.5, 2, 2.5));
                })
                .thenIdle(1)
                .thenExecute(() -> {
                    helper.assertTrue(player.getMainHandItem().is(Items.BUCKET), "The bucket was not emptied");
                    scene.assertStands(Blocks.WATER, other);
                    scene.useTowards(new Vec3(4.5, 2.8, 2.5));
                })
                .thenIdle(1)
                .thenExecute(() -> {
                    scene.assertHeld(Items.WATER_BUCKET);
                    scene.undo(BESIDE.above());
                    helper.assertTrue(player.getMainHandItem().is(Items.BUCKET), "The bucket itself is the player's: " + player.getMainHandItem());
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void whatIsPutDownIsTheBeing(GameTestHelper helper) {
        var scene = new Scene(helper);
        // A boat at the usual place touches the barrier that the game puts around every test.
        var open = AT.offset(1, 0, 1);
        scene.carry(Items.OAK_PLANKS);
        scene.use(scene.player().getMainHandItem(), AT.below());
        helper.startSequence()
                .thenIdle(1)
                .thenExecute(() -> {
                    scene.assertStands(Blocks.OAK_PLANKS, AT);
                    scene.undo(AT);
                    scene.carry(Items.OAK_DOOR);
                    scene.use(scene.player().getMainHandItem(), AT.below());
                })
                .thenIdle(1)
                .thenExecute(() -> {
                    scene.assertStands(Blocks.OAK_DOOR, AT);
                    scene.undo(AT);
                    helper.assertBlockPresent(Blocks.AIR, AT.above());
                    scene.carry(Items.OAK_BOAT);
                    scene.useTowards(Vec3.atBottomCenterOf(open));
                })
                .thenIdle(1)
                .thenExecute(() -> {
                    var boat = scene.loaded(scene.record().site().entity());
                    helper.assertTrue(boat instanceof Boat && boat.isAlive() && scene.player().getMainHandItem().isEmpty(),
                            "The boat that was set down must be the being: " + scene.record());
                    scene.undo(open);
                    helper.assertTrue(boat.isRemoved(), "The boat is still there beside the being it was");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aBlockThatTurnsIntoAnotherIsStillTheBeing(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.turn(Blocks.OAK_LOG, AT);
        scene.use(new ItemStack(Items.IRON_AXE), AT);
        helper.startSequence()
                .thenIdle(1)
                .thenExecute(() -> {
                    scene.assertStands(Blocks.STRIPPED_OAK_LOG, AT);
                    scene.undo(AT);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aBeingComesBackWhereItHasRoom(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.turn(Blocks.STONE, AT);
        scene.basin(AT);
        helper.setBlock(AT.above(), Blocks.STONE);
        var being = scene.restore();
        helper.assertTrue(scene.level.noBlockCollision(being, being.getBoundingBox())
                        && being.position().distanceTo(helper.absoluteVec(Vec3.atBottomCenterOf(AT))) <= 3,
                "Walled in since, it must come back beside its block and not inside another: " + being.position());
        being.discard();

        // On a path the feet are in the cell of the path.
        var path = new BlockPos(5, 2, 2);
        helper.setBlock(path, Blocks.DIRT_PATH);
        scene.turn(block(Blocks.GOLD_BLOCK), Vec3.atBottomCenterOf(path).add(0, 0.9375, 0));
        scene.assertStands(Blocks.GOLD_BLOCK, path.above());
        scene.undo(path.above());
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 300)
    public static void aBlockLostWithoutATraceIsMadeAgain(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.turn(Blocks.GOLD_BLOCK, AT);
        var lost = helper.absolutePos(AT);
        var chunk = scene.level.getChunkAt(lost);
        chunk.setBlockState(lost, Blocks.AIR.defaultBlockState(), false);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(scene.record().generation() == 1, "The being waits for its block in vain"))
                .thenExecute(() -> {
                    helper.assertTrue(scene.record().active() && scene.cell().equals(AT) && helper.getBlockState(AT).is(Blocks.GOLD_BLOCK),
                            "The block must be made again where it stood: " + scene.record());
                    chunk.setBlockState(lost, Blocks.STONE.defaultBlockState(), false);
                })
                .thenWaitUntil(() -> helper.assertTrue(scene.record().generation() == 2, "The being waits for its second block in vain"))
                .thenExecute(() -> {
                    var now = scene.cell();
                    helper.assertTrue(scene.record().active() && helper.getBlockState(now).is(Blocks.GOLD_BLOCK)
                                    && now.distManhattan(AT) == 1 && helper.getBlockState(AT).is(Blocks.STONE),
                            "With its own cell taken, the block must be made again in the next free one: " + scene.record());
                    scene.undo(now);
                })
                .thenSucceed();
    }

    private static ConversionResult block(Block block) {
        return ConversionResult.block(block.defaultBlockState());
    }

    /** One player who turns one zombie after the other into something. They look to the east. */
    private static final class Scene {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final TwohOnlinePlayer author;
        private UUID id;
        private UUID being;

        Scene(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            for (BlockPos floor : BlockPos.betweenClosed(new BlockPos(1, 1, 1), new BlockPos(6, 1, 6))) helper.setBlock(floor, Blocks.STONE);
            author = new TwohOnlinePlayer(helper, new BlockPos(5, 2, 5));
        }

        ServerPlayer player() {
            return author.player();
        }

        StandEntity stand() {
            var type = TheWorldOverHeavenAddon.TWOH.get();
            var power = PowerClass.STAND.attachGet(player());
            power.setStand(type);
            helper.assertTrue(type.summon(player(), power), "The Stand did not come");
            return power.getSummonedStandEntity();
        }

        /** Walls beside these cells, so that no water floods the tests around this one. */
        void basin(BlockPos... cells) {
            for (BlockPos cell : cells) {
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    if (!List.of(cells).contains(cell.relative(side))) helper.setBlock(cell.relative(side), Blocks.STONE);
                }
            }
        }

        void turn(Block result, BlockPos at) {
            turn(block(result), Vec3.atBottomCenterOf(at));
        }

        void turn(ConversionResult result, Vec3 at) {
            var zombie = helper.spawn(EntityType.ZOMBIE, at);
            zombie.setYRot(Direction.EAST.toYRot());
            TwohTestIsolation.of(helper).guard(zombie);
            being = zombie.getUUID();
            var outcome = ConversionService.convert(player(), zombie, result, 100, null, () -> true);
            helper.assertTrue(outcome.success(), "Could not turn the being into " + result + ": " + outcome.code());
            id = outcome.recordId();
        }

        /** Turned into this item, the being is picked up into the player's empty hand. */
        void carry(Item item) {
            player().setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            turn(new ConversionResult(ConversionResult.Kind.ITEM, BuiltInRegistries.ITEM.getKey(item)), Vec3.atBottomCenterOf(AT));
            var thing = (ItemEntity) loaded(record().site().entity());
            thing.setNoPickUpDelay();
            thing.playerTouch(player());
            helper.assertTrue(player().getMainHandItem().is(item), "The player does not hold the thing");
        }

        void use(ItemStack held, BlockPos on) {
            player().setItemInHand(InteractionHand.MAIN_HAND, held);
            var at = helper.absolutePos(on);
            player().gameMode.useItemOn(player(), level, held, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(at).add(0, 0.5, 0), Direction.UP, at, false));
        }

        void useTowards(Vec3 local) {
            player().lookAt(EntityAnchorArgument.Anchor.EYES, helper.absoluteVec(local));
            var used = player().gameMode.useItem(player(), level, player().getMainHandItem(), InteractionHand.MAIN_HAND);
            helper.assertTrue(used.consumesAction(), "He could not use the " + player().getMainHandItem() + " towards " + local + ": " + used
                    + ", near him are " + level.getEntities(player(), player().getBoundingBox().inflate(3)));
        }

        void take(EnderMan enderman) {
            until(enderman, 11, () -> enderman.getCarriedBlock() != null);
            helper.assertTrue(record().site().kind() == Kind.CARRIER && enderman.getUUID().equals(record().site().entity()),
                    "The being must be with the enderman: " + record());
        }

        /** Its goal tries a random cell each time. */
        void until(EnderMan enderman, int goalPriority, BooleanSupplier done) {
            var goal = enderman.goalSelector.getAvailableGoals().stream().filter(it -> it.getPriority() == goalPriority).findFirst().orElseThrow();
            for (int tries = 0; tries < 5000 && !done.getAsBoolean(); tries++) goal.getGoal().tick();
            helper.assertTrue(done.getAsBoolean(), "The enderman did not find the block or a place for it");
        }

        RecordView record() {
            return ConversionService.record(level.getServer(), id).orElseThrow();
        }

        BlockPos cell() {
            return BlockPos.containing(record().site().position()).subtract(helper.absolutePos(BlockPos.ZERO));
        }

        @Nullable Entity loaded(UUID entity) {
            return level.getEntity(entity);
        }

        void assertStands(Block block, BlockPos at) {
            var record = record();
            helper.assertTrue(record.active() && record.generation() == 0 && record.site().kind() == Kind.BLOCK
                            && BlockPos.containing(record.site().position()).equals(helper.absolutePos(at))
                            && record.result().equals(block(block)) && helper.getBlockState(at).is(block),
                    "The being must be the " + block + " at " + at + ": " + record + ", there is " + helper.getBlockState(at));
        }

        void assertHeld(Item item) {
            var record = record();
            helper.assertTrue(record.active() && record.site().kind() == Kind.INVENTORY && player().getUUID().equals(record.site().entity())
                    && player().getMainHandItem().is(item), "The being must be the " + item + " in his hand: " + record);
        }

        void assertKilledBy(@Nullable LivingEntity killer, String by) {
            helper.assertTrue(loaded(being) instanceof Zombie dead && dead.isDeadOrDying() && dead.getKillCredit() == killer
                    && !record().active(), "The being must die by " + by + ": " + loaded(being) + ", " + record());
            loaded(being).discard();
        }

        LivingEntity restore() {
            helper.assertTrue(ConversionService.restore(player(), id, () -> true).success(), "The form was not undone");
            helper.assertTrue(loaded(being) instanceof Zombie back && back.isAlive(), "The being is not back");
            return (LivingEntity) loaded(being);
        }

        void undo(BlockPos at) {
            var back = restore();
            helper.assertTrue(back.position().distanceTo(helper.absoluteVec(Vec3.atBottomCenterOf(at))) < 0.2,
                    "The being must stand in the middle of " + at + ": " + helper.relativeVec(back.position()));
            helper.assertBlockPresent(Blocks.AIR, at);
            back.discard();
        }
    }
}
