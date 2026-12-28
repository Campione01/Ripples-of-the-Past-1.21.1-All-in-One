package rotp.addons.twoh.overwrite.conversion.body;

import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohOnlinePlayer;
import rotp.addons.twoh.net.OverwriteWire.CrosshairKind;
import rotp.addons.twoh.overwrite.OverwriteReach;
import rotp.addons.twoh.overwrite.OverwriteTargetLock;
import rotp.addons.twoh.overwrite.rewind.TwohRewindJournal;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.RewindTransaction;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WorldHistory;

import static rotp.addons.twoh.overwrite.conversion.body.WalkingBodyScene.MIDDLE;

/** A walking block that stands still: it is the real one then, and goes on whole. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SettlingGameTests {
    private static final String BATCH = "twohSettling";
    private static final BlockPos CELL = BlockPos.containing(MIDDLE);
    private static final double NEAR = 0.02;

    private SettlingGameTests() {}

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
    public static void whoeverStandsStillIsTheRealBlockUntilHeMoves(GameTestHelper helper) {
        var scene = new WalkingBodyScene(helper);
        helper.setBlock(CELL.below(), Blocks.GRASS_BLOCK);
        helper.setBlock(CELL, Blocks.SHORT_GRASS);
        helper.setBlock(CELL.east(), Blocks.REDSTONE_BLOCK);
        LivingEntity lamp = scene.wear(scene.being(EntityType.COW, MIDDLE.add(-0.2, 0, 0.2)), Blocks.REDSTONE_LAMP);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertBlockPresent(Blocks.REDSTONE_LAMP, CELL))
                .thenExecuteAfter(1, () -> {
                    helper.assertBlockProperty(CELL, RedstoneLampBlock.LIT, true);
                    helper.assertTrue(lamp.isAlive() && lamp.position().distanceTo(helper.absoluteVec(MIDDLE)) < NEAR,
                            "It is not in the middle of its block: " + helper.relativeVec(lamp.position()));
                    BlockPos pos = helper.absolutePos(CELL);
                    var aimed = OverwriteTargetLock.fromHit(helper.getLevel(), new OverwriteReach.Target(CrosshairKind.BLOCK,
                            BuiltInRegistries.BLOCK.getKey(Blocks.REDSTONE_LAMP), pos, Direction.UP, null, Vec3.atCenterOf(pos), 1));
                    helper.assertValueEqual(aimed.selection().entity(), lamp.getUUID(), "whom one aims at");
                    lamp.move(MoverType.SELF, new Vec3(0, 0, 0.3));
                })
                .thenExecuteAfter(1, () -> {
                    helper.assertBlockPresent(Blocks.SHORT_GRASS, CELL);
                    helper.assertValueEqual(WalkingForms.of(lamp), new WalkingForm(Blocks.REDSTONE_LAMP.defaultBlockState(), false),
                            "what walks on");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 140)
    public static void nobodyIsStuckInItAndWhoeverStandsOnItStaysThere(GameTestHelper helper) {
        var scene = new WalkingBodyScene(helper);
        LivingEntity dirt = scene.wear(scene.being(EntityType.COW, MIDDLE), Blocks.DIRT);
        LivingEntity rider = scene.being(EntityType.PIG, MIDDLE.add(0, 1, 0));
        // Half a block and half a pig: it touches the side of the body.
        LivingEntity leaning = scene.being(EntityType.PIG, MIDDLE.add(0.94, 0, 0));
        Entity statue = scene.own(helper.spawn(EntityType.ARMOR_STAND, MIDDLE));
        helper.startSequence()
                .thenExecuteAfter(30, () -> {
                    helper.assertBlockPresent(Blocks.AIR, CELL);
                    statue.setPos(helper.absoluteVec(new Vec3(0.5, 2, 0.5)));
                })
                .thenWaitUntil(() -> helper.assertBlockPresent(Blocks.DIRT, CELL))
                .thenExecuteAfter(2, () -> {
                    for (LivingEntity pig : List.of(rider, leaning)) {
                        helper.assertTrue(helper.getLevel().noBlockCollision(pig, pig.getBoundingBox()), "Stuck in it: " + pig.getBoundingBox());
                    }
                    helper.assertTrue(rider.onGround() && Math.abs(rider.getY() - dirt.getY() - 1) < NEAR,
                            "It does not stand on the block but at " + helper.relativeVec(rider.position()));
                    dirt.move(MoverType.SELF, new Vec3(-0.4, 0, 0));
                })
                .thenExecuteAfter(4, () -> {
                    helper.assertBlockPresent(Blocks.AIR, CELL);
                    helper.assertTrue(rider.onGround() && Math.abs(rider.getY() - dirt.getY() - 1) < NEAR,
                            "It does not stand on the body but at " + helper.relativeVec(rider.position()));
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
    public static void whatLiesInItGoesAlongAndComesOutWhenItIsMined(GameTestHelper helper) {
        var scene = new WalkingBodyScene(helper);
        LivingEntity chest = scene.wear(scene.being(EntityType.COW, MIDDLE), Blocks.CHEST);
        ServerPlayer miner = new TwohOnlinePlayer(helper, new BlockPos(2, 2, 0)).player();
        miner.interactOn(chest, InteractionHand.MAIN_HAND);
        helper.assertTrue(miner.containerMenu instanceof ChestMenu, "The chest did not open");
        ((ChestMenu) miner.containerMenu).getContainer().setItem(5, new ItemStack(Items.DIAMOND, 3));
        miner.closeContainer();
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertBlockPresent(Blocks.CHEST, CELL))
                .thenExecute(() -> {
                    helper.assertTrue(diamonds(helper, CELL) == 3 && BodyContents.of(chest) == null, "The block does not hold what lay in it");
                    chest.move(MoverType.SELF, new Vec3(1, 0, 0));
                })
                .thenExecuteAfter(1, () -> {
                    helper.assertBlockPresent(Blocks.AIR, CELL);
                    helper.assertTrue(diamonds(BodyContents.of(chest)) == 3 && scene.dropped(Items.DIAMOND) == 0, "It did not take along what lay in it");
                })
                .thenWaitUntil(() -> helper.assertBlockPresent(Blocks.CHEST, CELL.east()))
                .thenExecute(() -> {
                    helper.assertTrue(miner.gameMode.destroyBlock(helper.absolutePos(CELL.east())), "He cannot mine it");
                    helper.assertTrue(chest.isDeadOrDying() && chest.getKillCredit() == miner, "It did not die by the miner");
                    helper.assertBlockPresent(Blocks.AIR, CELL.east());
                    helper.assertTrue(scene.dropped(Items.CHEST) == 1 && scene.dropped(Items.DIAMOND) == 3,
                            "It left " + scene.dropped(Items.CHEST) + " chests and " + scene.dropped(Items.DIAMOND) + " diamonds");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
    public static void withoutAHoldOrBurntOutItGoesOn(GameTestHelper helper) {
        var scene = new WalkingBodyScene(helper);
        LivingEntity torch = scene.wear(scene.being(EntityType.COW, MIDDLE.add(-2, 0, 0)), Blocks.TORCH);
        LivingEntity rail = scene.wear(scene.being(EntityType.COW, MIDDLE), Blocks.RAIL);
        LivingEntity fire = scene.wear(scene.being(EntityType.COW, MIDDLE.add(2, 0, 0)), Blocks.FIRE);
        helper.startSequence()
                .thenWaitUntil(() -> {
                    helper.assertBlockPresent(Blocks.TORCH, CELL.west(2));
                    helper.assertBlockPresent(Blocks.RAIL, CELL);
                    helper.assertBlockPresent(Blocks.FIRE, CELL.east(2));
                })
                .thenExecute(() -> {
                    helper.setBlock(CELL.west(2).below(), Blocks.AIR);
                    helper.setBlock(CELL.below(), Blocks.AIR);
                    burnDown(helper, CELL.east(2));
                    helper.assertBlockPresent(Blocks.AIR, CELL.east(2));
                })
                .thenExecuteAfter(2, () -> {
                    helper.assertBlockPresent(Blocks.AIR, CELL.west(2));
                    helper.assertBlockPresent(Blocks.AIR, CELL);
                    helper.assertTrue(scene.dropped(Items.TORCH) == 0 && scene.dropped(Items.RAIL) == 0, "It is there twice");
                    goesOn(helper, torch, Blocks.TORCH);
                    goesOn(helper, rail, Blocks.RAIL);
                    goesOn(helper, fire, Blocks.FIRE);
                })
                .thenSucceed();
    }

    /** Unloaded it leaves its block where that is. When it comes back it is that one, or takes it along to where it is by now. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 140)
    public static void itFindsItsBlockAgainAndLeavesNoneBehind(GameTestHelper helper) {
        var scene = new WalkingBodyScene(helper);
        LivingEntity chest = scene.wear(scene.being(EntityType.COW, MIDDLE), Blocks.CHEST);
        LivingEntity[] back = {chest};
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertBlockPresent(Blocks.CHEST, CELL))
                .thenExecute(() -> {
                    ((Container) helper.getLevel().getBlockEntity(helper.absolutePos(CELL))).setItem(5, new ItemStack(Items.DIAMOND, 3));
                    back[0] = reloaded(helper, back[0], Vec3.ZERO);
                })
                .thenExecuteAfter(2, () -> {
                    helper.assertTrue(Walkers.settledAt(helper.getLevel(), helper.absolutePos(CELL)) == back[0] && diamonds(helper, CELL) == 3
                            && BodyContents.of(back[0]) == null, "It is not the block it was, but " + WalkingForms.of(back[0]));
                    back[0] = reloaded(helper, back[0], new Vec3(1, 0, 0));
                })
                .thenExecuteAfter(2, () -> {
                    helper.assertBlockPresent(Blocks.AIR, CELL);
                    helper.assertTrue(diamonds(BodyContents.of(back[0])) == 3 && scene.dropped(Items.DIAMOND) == 0, "It did not take its block along");
                })
                .thenWaitUntil(() -> helper.assertTrue(helper.getBlockState(CELL.east()).is(Blocks.CHEST), "It does not settle again but is at "
                        + helper.relativeVec(back[0].position()) + (back[0].onGround() ? " on the ground as " : " in the air as ") + WalkingForms.of(back[0])))
                .thenExecute(() -> {
                    back[0].discard();
                    helper.assertBlockPresent(Blocks.AIR, CELL.east());
                    helper.assertTrue(scene.dropped(Items.DIAMOND) == 3, "What lay in it went with it");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
    public static void aPlayerSettlesAndStepsOutOfHisBlock(GameTestHelper helper) {
        var scene = new WalkingBodyScene(helper);
        var online = new TwohOnlinePlayer(helper, CELL);
        ServerPlayer player = online.player();
        for (int id = 1; id <= 3; id++) player.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(id));
        scene.change(player, Blocks.DIRT, 0);
        Vec3 middle = helper.absoluteVec(MIDDLE);
        // With the last teleport he was put back to where he came into the world.
        player.setPos(middle);
        player.connection.resetPosition();
        step(player, middle);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertBlockPresent(Blocks.DIRT, CELL))
                .thenExecute(() -> {
                    step(player, middle.add(0.2, 0, 0));
                    helper.assertBlockPresent(Blocks.AIR, CELL);
                    helper.assertTrue(player.position().distanceTo(middle) > 0.2 - NEAR, "Thrown back to " + helper.relativeVec(player.position()));
                    step(player, middle);
                })
                .thenWaitUntil(() -> helper.assertBlockPresent(Blocks.DIRT, CELL))
                .thenExecute(() -> {
                    online.logout();
                    helper.assertBlockPresent(Blocks.AIR, CELL);
                    helper.assertValueEqual(WalkingForms.of(online.login()), new WalkingForm(Blocks.DIRT.defaultBlockState(), false),
                            "what he comes back as");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 120)
    public static void aPistonPushesItOnAndItsUndoLeavesNoBlock(GameTestHelper helper) {
        var scene = new WalkingBodyScene(helper);
        LivingEntity dirt = scene.being(EntityType.COW, MIDDLE);
        UUID record = scene.change(dirt, Blocks.DIRT, 0);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertBlockPresent(Blocks.DIRT, CELL))
                .thenExecute(() -> {
                    helper.setBlock(CELL.west(), Blocks.PISTON.defaultBlockState().setValue(DirectionalBlock.FACING, Direction.EAST));
                    helper.setBlock(CELL.west(2), Blocks.REDSTONE_BLOCK);
                })
                .thenWaitUntil(() -> helper.assertBlockPresent(Blocks.DIRT, CELL.east()))
                .thenExecute(() -> {
                    helper.assertBlockProperty(CELL.west(), PistonBaseBlock.EXTENDED, true);
                    helper.assertBlockPresent(Blocks.PISTON_HEAD, CELL);
                    helper.assertTrue(dirt.isAlive() && Walkers.settledAt(helper.getLevel(), helper.absolutePos(CELL.east())) == dirt,
                            "The block was pushed without it: " + helper.relativeVec(dirt.position()));
                    helper.assertTrue(scene.undo(record).success() && WalkingForms.of(dirt) == null && dirt.isAlive(), "It was not undone");
                    helper.assertBlockPresent(Blocks.AIR, CELL.east());
                })
                .thenSucceed();
    }

    /** Under a roof that is too low for a cow. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
    public static void itsAuthorMakesItAnotherBlockRightWhereItStands(GameTestHelper helper) {
        var scene = new WalkingBodyScene(helper);
        LivingEntity cow = scene.wear(scene.being(EntityType.COW, MIDDLE), Blocks.DIRT);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertBlockPresent(Blocks.DIRT, CELL))
                .thenExecute(() -> {
                    helper.setBlock(CELL.above(), Blocks.OBSIDIAN);
                    scene.wear(cow, Blocks.GLASS);
                    helper.assertBlockPresent(Blocks.AIR, CELL);
                    helper.assertTrue(cow.position().distanceTo(helper.absoluteVec(MIDDLE)) < NEAR,
                            "It was moved to " + helper.relativeVec(cow.position()));
                })
                .thenWaitUntil(() -> helper.assertBlockPresent(Blocks.GLASS, CELL))
                .thenExecute(() -> {
                    UUID record = scene.enclose(cow, Blocks.GOLD_BLOCK);
                    helper.assertBlockPresent(Blocks.GOLD_BLOCK, CELL);
                    helper.assertTrue(cow.isRemoved() && scene.undo(record).success(), "It does not lie in that block, or not to be undone");
                    helper.assertBlockPresent(Blocks.AIR, CELL);
                    helper.assertTrue(helper.getLevel().getEntity(cow.getUUID()) instanceof LivingEntity back && back.isAlive()
                            && WalkingForms.of(back) == null, "It did not come back as itself");
                })
                .thenSucceed();
    }

    /**
     * In a batch of its own: everything goes back that has changed since the mark. The rewind makes the being anew, with a will of
     * its own, and some set out in their first tick already.
     */
    @GameTest(template = "empty", batch = BATCH + "Rewind", timeoutTicks = 140)
    public static void aRewindBringsItBackOnceWithWhatLiesInIt(GameTestHelper helper) {
        var scene = new WalkingBodyScene(helper);
        var server = helper.getLevel().getServer();
        LivingEntity chest = scene.wear(scene.being(EntityType.COW, MIDDLE), Blocks.CHEST);
        RewindTransaction[] rewound = {null};
        Seen[] seen = {null, null};
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertBlockPresent(Blocks.CHEST, CELL))
                .thenExecute(() -> {
                    ((Container) helper.getLevel().getBlockEntity(helper.absolutePos(CELL))).setItem(5, new ItemStack(Items.DIAMOND, 3));
                    var opened = WorldHistory.openWholeWorld(server, WholeWorldRequest.of(TheWorldOverHeavenAddon.id("gametest_settled"), null)
                            .keepSavedData(TwohRewindJournal.DATA_NAME));
                    helper.assertTrue(opened.opened(), "No history: " + opened.refusal());
                    scene.closes(opened.session());
                    helper.runAfterDelay(2, () -> chest.move(MoverType.SELF, new Vec3(1, 0, 0)));
                    helper.runAfterDelay(30, () -> helper.assertTrue(WorldHistory.runAtSafePoint(server, () -> {
                        rewound[0] = opened.session().prepareRewind(RewindRequest.EVERYTHING.respectingTimeImmunities());
                        rewound[0].run();
                        seen[0] = Seen.now(helper, scene, chest.getUUID());
                        Vec3 aside = helper.absoluteVec(MIDDLE.add(0, 0, 1));
                        if (helper.getLevel().getEntity(chest.getUUID()) instanceof Mob back) back.getNavigation().moveTo(aside.x, aside.y, aside.z, 1);
                        seen[1] = Seen.now(helper, scene, chest.getUUID());
                    }), "The rewind was not taken on"));
                })
                .thenWaitUntil(() -> helper.assertBlockPresent(Blocks.CHEST, CELL.east()))
                .thenWaitUntil(() -> helper.assertTrue(rewound[0] != null && rewound[0].committed(), "Not rewound"))
                .thenExecute(() -> {
                    helper.assertValueEqual(seen[0], new Seen(Blocks.CHEST, Blocks.AIR, true, 3, 0, 0), "what the rewind brought back");
                    helper.assertValueEqual(seen[1], new Seen(Blocks.AIR, Blocks.AIR, false, 0, 3, 0), "what set out from there");
                })
                .thenSucceed();
    }

    /** The first cell and the one beside it, whether the being is the block in the first, and where its diamonds are. */
    private record Seen(Block first, Block second, boolean settled, int inBlock, int inBeing, int dropped) {
        static Seen now(GameTestHelper helper, WalkingBodyScene scene, UUID id) {
            Entity being = helper.getLevel().getEntity(id);
            return new Seen(helper.getBlockState(CELL).getBlock(), helper.getBlockState(CELL.east()).getBlock(),
                    being != null && Walkers.settledAt(helper.getLevel(), helper.absolutePos(CELL)) == being, diamonds(helper, CELL),
                    being instanceof LivingEntity living ? diamonds(BodyContents.of(living)) : 0, scene.dropped(Items.DIAMOND));
        }
    }

    private static void goesOn(GameTestHelper helper, LivingEntity being, Block block) {
        WalkingForm form = WalkingForms.of(being);
        helper.assertTrue(being.isAlive() && form != null && form.block().is(block), block + " has ended, and is " + form);
    }

    /** All the time a fire takes on a ground that does not burn. The world of the tests lets none burn down by itself. */
    static void burnDown(GameTestHelper helper, BlockPos cell) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(cell);
        var burning = level.getGameRules().getRule(GameRules.RULE_DOFIRETICK);
        boolean before = burning.get();
        burning.set(true, level.getServer());
        try {
            for (int i = 0; i < 1000 && level.getBlockState(pos).is(Blocks.FIRE); i++) level.getBlockState(pos).tick(level, pos, level.random);
        }
        finally {
            burning.set(before, level.getServer());
        }
    }

    private static void step(ServerPlayer player, Vec3 to) {
        player.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(to.x, to.y, to.z, true));
    }

    /** From the disk again, where it was saved or as far from there. */
    private static LivingEntity reloaded(GameTestHelper helper, LivingEntity being, Vec3 way) {
        CompoundTag saved = new CompoundTag();
        helper.assertTrue(being.save(saved), "It cannot be saved");
        being.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        Entity back = EntityType.loadEntityRecursive(saved, helper.getLevel(), entity -> {
            entity.setPos(entity.position().add(way));
            return entity;
        });
        // That it has none is not saved.
        ((Mob) back).removeFreeWill();
        helper.getLevel().addFreshEntity(back);
        return (LivingEntity) back;
    }

    private static int diamonds(GameTestHelper helper, BlockPos cell) {
        return diamonds(helper.getLevel().getBlockEntity(helper.absolutePos(cell)));
    }

    private static int diamonds(@Nullable BlockEntity store) {
        return store instanceof Container box ? box.countItem(Items.DIAMOND) : 0;
    }
}
