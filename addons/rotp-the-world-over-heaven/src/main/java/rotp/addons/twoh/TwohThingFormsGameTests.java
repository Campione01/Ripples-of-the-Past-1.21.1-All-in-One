package rotp.addons.twoh;

import java.util.List;

import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.decoration.Painting;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.vehicle.ChestBoat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TwohErasedUndoGameTests.Scene;
import rotp.addons.twoh.TwohOverwriteOrder.ResultSelection;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteClientPayloads;
import rotp.addons.twoh.net.OverwriteWire.FormKind;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;

/** What stands or hangs in the world and what he holds become anything he picks, and come back with all they held. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohThingFormsGameTests {
    /** Each test alone: its scene clears all around it. */
    private static final String BATCH = "twoh_thing_forms";
    private static final Into STONE = new Into(FormKind.BLOCK, "stone", 1);
    private static final Into STICK = new Into(FormKind.ITEM, "stick", 1);
    private static final Into PIG = new Into(FormKind.ENTITY, "pig", 1);
    private static final Into ARMOR_STAND = new Into(FormKind.ENTITY, "armor_stand", 1);
    private static final Into PAINTING = new Into(FormKind.ENTITY, "painting", 1);

    private TwohThingFormsGameTests() {}

    @GameTest(template = "empty", batch = BATCH + "_boat")
    public static void aLoadedBoatBecomesAnythingAndWhoRodeInItIsSafe(GameTestHelper helper) {
        var scene = scene(helper);
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                scene.level.setBlockAndUpdate(scene.pos.offset(x, -1, z), Blocks.COBBLESTONE.defaultBlockState());
            }
        }
        var boat = new ChestBoat(EntityType.CHEST_BOAT, scene.level);
        boat.setItem(0, new ItemStack(Items.COAL, 8));
        boat.setItem(13, scene.sword.copy());
        put(scene, boat, Vec3.atBottomCenterOf(scene.pos));
        var place = boat.position();
        var cow = scene.living(EntityType.COW);
        helper.assertTrue(cow.startRiding(boat, true), "The cow does not ride in the boat");
        for (var into : List.of(STONE, STICK, PIG, ARMOR_STAND)) {
            scene.write(into.order(TargetMode.CROSSHAIR));
            helper.assertTrue(scene.level.getEntity(boat.getUUID()) == null && into.isThere(scene), "Instead of " + into + " there are " + scene.things());
            helper.assertTrue(scene.drops().size() == (into == STICK ? 1 : 0), "What the boat held was dropped: " + scene.drops());
            helper.assertTrue(cow.isAlive() && !cow.isPassenger() && scene.level.noBlockCollision(cow, cow.getBoundingBox()),
                    "Beside " + into + " the cow is at " + cow.position() + " on " + cow.getVehicle());
            scene.undo(scene.row("form"));
            helper.assertTrue(!into.isThere(scene) && scene.level.getEntity(boat.getUUID()) instanceof ChestBoat back
                            && back.position().equals(place) && back.getItem(0).getCount() == 8 && ItemStack.matches(back.getItem(13), scene.sword)
                            && cow.startRiding(back, true),
                    "Instead of the loaded boat there are " + scene.things());
            scene.assertUndone();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "_frame")
    public static void aFrameComesBackToItsWallWithWhatItHolds(GameTestHelper helper) {
        var scene = scene(helper);
        scene.level.setBlockAndUpdate(scene.pos.east(), Blocks.COBBLESTONE.defaultBlockState());
        var frame = new ItemFrame(scene.level, scene.pos, Direction.WEST);
        frame.setItem(scene.sword.copy(), false);
        helper.assertTrue(scene.level.addFreshEntity(frame), "The frame does not hang");
        for (var into : List.of(STONE, STICK, PAINTING, PIG)) {
            scene.write(into.order(TargetMode.CROSSHAIR));
            helper.assertTrue(scene.level.getEntity(frame.getUUID()) == null && into.isThere(scene)
                    && scene.drops().size() == (into == STICK ? 1 : 0), "Instead of " + into + " there are " + scene.things());
            helper.assertTrue(into != PAINTING || only(scene, Painting.class).survives(), "The painting hangs on nothing");
            scene.undo(scene.row("form"));
            var back = only(scene, ItemFrame.class);
            helper.assertTrue(scene.things().equals(List.of(back)) && back.getPos().equals(scene.pos) && back.getDirection() == Direction.WEST
                    && back.survives() && ItemStack.matches(back.getItem(), scene.sword), "Instead of the frame there are " + scene.things());
            scene.assertUndone();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "_painting")
    public static void aBlockIsAPaintingOnlyWhereAWallHoldsIt(GameTestHelper helper) {
        var scene = scene(helper);
        scene.place(Blocks.OAK_LOG.defaultBlockState());
        long souls = TwohSoulEnergy.get(scene.author.player);
        var page = scene.author.openBook(helper);
        scene.author.send(new OverwriteClientPayloads.Arm(page.nonce(), new TargetRef(TargetKind.CROSSHAIR, -1), PAINTING.order(TargetMode.CROSSHAIR), -1));
        var answer = scene.author.last(OverwriteChargeV2Payload.class);
        helper.assertTrue(answer != null && answer.results().getFirst().code() == ResultCode.POSITION_UNSAFE
                && TwohSoulEnergy.get(scene.author.player) == souls, "In the open air he is told " + answer);
        scene.assertHolds(Blocks.OAK_LOG, "that could not become a painting");

        scene.level.setBlockAndUpdate(scene.pos.east(), Blocks.COBBLESTONE.defaultBlockState());
        scene.write(PAINTING.order(TargetMode.CROSSHAIR));
        var painting = only(scene, Painting.class);
        helper.assertTrue(scene.level.isEmptyBlock(scene.pos) && painting.getPos().equals(scene.pos) && painting.survives(),
                "The painting is at " + painting.getPos());
        scene.undo(scene.row("form"));
        scene.assertHolds(Blocks.OAK_LOG, "after the undo");
        helper.assertTrue(scene.things().isEmpty(), "Left of the painting: " + scene.things());
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "_hand")
    public static void whatHeHoldsBecomesAnythingAndGoesBackToHim(GameTestHelper helper) {
        var scene = scene(helper);
        var player = scene.author.player;
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.APPLE, 3));
        for (var into : List.of(PIG, ARMOR_STAND)) {
            scene.write(TargetKind.HELD_MAIN, into.order(TargetMode.HELD_MAIN));
            helper.assertTrue(player.getMainHandItem().getCount() == 2 && into.isThere(scene),
                    "Of his apples there are " + player.getMainHandItem() + ", and " + scene.things());
            scene.undo(scene.row("form"));
            helper.assertTrue(player.getInventory().countItem(Items.APPLE) == 3 && scene.things().isEmpty(),
                    "He has not got his apple back, or " + into + " stayed: " + scene.things());
        }

        scene.write(TargetKind.HELD_MAIN, new Into(FormKind.ITEM, "stick", 5).order(TargetMode.HELD_MAIN));
        helper.assertTrue(ItemStack.matches(player.getMainHandItem(), new ItemStack(Items.STICK, 5))
                && player.getInventory().countItem(Items.APPLE) == 0, "In his hand are " + player.getMainHandItem());
        scene.undo(scene.row("form"));
        helper.assertTrue(ItemStack.matches(player.getMainHandItem(), new ItemStack(Items.APPLE, 3)),
                "After the undo there are in his hand " + player.getMainHandItem());

        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.APPLE));
        scene.write(TargetKind.HELD_MAIN, PIG.order(TargetMode.HELD_MAIN));
        player.getInventory().items.replaceAll(before -> new ItemStack(Items.DIRT, 64));
        scene.undo(scene.row("form"));
        helper.assertTrue(scene.things().size() == 1 && scene.drops().getFirst().getItem().is(Items.APPLE),
                "With a full bag the apple does not lie there for him: " + scene.things());
        scene.assertUndone();
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "_carpet")
    public static void aDropOnACarpetBecomesABlockThatStandsOnIt(GameTestHelper helper) {
        var scene = scene(helper);
        scene.level.setBlockAndUpdate(scene.pos.below(), Blocks.COBBLESTONE.defaultBlockState());
        scene.place(Blocks.WHITE_CARPET.defaultBlockState());
        var drop = new ItemEntity(scene.level, 0, 0, 0, new ItemStack(Items.COAL, 3), 0, 0, 0);
        put(scene, drop, Vec3.atBottomCenterOf(scene.pos).add(0, 0.0625, 0));
        scene.write(STONE.order(TargetMode.CROSSHAIR));
        scene.assertHolds(Blocks.WHITE_CARPET, "that the drop lies on");
        helper.assertTrue(scene.level.getBlockState(scene.pos.above()).is(Blocks.STONE) && drop.getItem().getCount() == 2,
                "On the carpet are " + scene.level.getBlockState(scene.pos.above()) + " and " + drop.getItem());
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "_turned")
    public static void whatTheGameMakesOfHisCreatureGoesWithTheUndo(GameTestHelper helper) {
        var scene = scene(helper);
        scene.place(Blocks.OAK_LOG.defaultBlockState());
        scene.write(new Into(FormKind.ENTITY, "villager", 1).order(TargetMode.CROSSHAIR));
        only(scene, Villager.class).thunderHit(scene.level, EntityType.LIGHTNING_BOLT.create(scene.level));
        helper.assertTrue(new Into(FormKind.ENTITY, "witch", 1).isThere(scene), "The lightning made " + scene.things());
        scene.undo(scene.row("form"));
        scene.assertHolds(Blocks.OAK_LOG, "after the undo");
        helper.assertTrue(scene.things().isEmpty(), "Left of his villager: " + scene.things());
        scene.assertUndone();
        helper.succeed();
    }

    private static Scene scene(GameTestHelper helper) {
        var scene = new Scene(helper);
        TwohOwnedItems.add(scene.author.player, Items.STONE);
        TwohOwnedItems.add(scene.author.player, Items.STICK);
        return scene;
    }

    private static void put(Scene scene, Entity thing, Vec3 at) {
        thing.setPos(at);
        thing.setNoGravity(true);
        scene.helper.assertTrue(scene.level.addFreshEntity(thing), "Could not spawn the fixture's " + thing.getType());
    }

    private static <T extends Entity> T only(Scene scene, Class<T> kind) {
        var found = scene.level.getEntitiesOfClass(kind, new AABB(scene.pos).inflate(2));
        scene.helper.assertTrue(found.size() == 1, "Of " + kind.getSimpleName() + " there are " + found);
        return found.getFirst();
    }

    private record Into(FormKind kind, String id, int count) {
        Operation order(TargetMode mode) {
            return new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("form"), mode, 0, "", "", false, null,
                    new ResultSelection(kind, ResourceLocation.withDefaultNamespace(id), count)).wire(-1);
        }

        /** One of them, and no second. */
        boolean isThere(Scene scene) {
            var key = ResourceLocation.withDefaultNamespace(id);
            return switch (kind) {
                case BLOCK -> scene.count(BuiltInRegistries.BLOCK.get(key)) == 1;
                case ITEM -> scene.drops().stream().filter(drop -> drop.getItem().is(BuiltInRegistries.ITEM.get(key))).count() == 1;
                case ENTITY -> scene.things().stream().filter(thing -> EntityType.getKey(thing.getType()).equals(key)).count() == 1;
            };
        }
    }
}
