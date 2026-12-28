package rotp.addons.twoh;

import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.entity.BeehiveBlockEntity;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import rotp.addons.twoh.overwrite.conversion.ConversionService;

/** What others put into a being that is a thing, or gave to it, is theirs: it stays behind when the form ends. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohVesselContentsGameTests {
    private static final String BATCH = "twoh_vessel_contents";
    private static final BlockPos AT = new BlockPos(2, 2, 2);

    private TwohVesselContentsGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void undoingAStorageLeavesWhatWasPutIn(GameTestHelper helper) {
        var scene = new Scene(helper);
        for (Block block : List.of(Blocks.CHEST, Blocks.BARREL, Blocks.HOPPER, Blocks.FURNACE, Blocks.SHULKER_BOX, Blocks.JUKEBOX)) {
            var zombie = scene.turn(block, null);
            var put = block == Blocks.JUKEBOX ? new ItemStack(Items.MUSIC_DISC_13) : new ItemStack(Items.DIAMOND, 40);
            ((Container) helper.getBlockEntity(AT)).setItem(0, put.copy());
            scene.undo();
            scene.assertLeft("The undone " + block, put, block.asItem(), 0);
            helper.assertTrue(helper.getBlockState(AT).isAir() && scene.loaded(zombie) instanceof Zombie original && original.isAlive(),
                    "The undo of " + block + " must give the being back");
            scene.loaded(zombie).discard();
        }

        scene.turn(Blocks.LECTERN, null);
        LecternBlock.tryPlaceBook(null, helper.getLevel(), helper.absolutePos(AT), helper.getBlockState(AT), new ItemStack(Items.WRITABLE_BOOK));
        scene.undo();
        scene.assertLeft("The undone lectern", new ItemStack(Items.WRITABLE_BOOK), Items.LECTERN, 0);

        scene.turn(Blocks.CAMPFIRE, null);
        ((CampfireBlockEntity) helper.getBlockEntity(AT)).placeFood(null, new ItemStack(Items.BEEF), 600);
        scene.undo();
        scene.assertLeft("The undone campfire", new ItemStack(Items.BEEF), Items.CAMPFIRE, 0);

        scene.turn(Blocks.BEE_NEST, null);
        var bee = helper.spawn(EntityType.BEE, AT.above());
        TwohTestIsolation.of(helper).guard(bee);
        ((BeehiveBlockEntity) helper.getBlockEntity(AT)).addOccupant(bee);
        scene.undo();
        var out = helper.getLevel().getEntitiesOfClass(Bee.class, new AABB(helper.absolutePos(AT)).inflate(3), Entity::isAlive);
        helper.assertTrue(out.size() == 1, "The undone nest must let its bee out, not " + out.size());
        out.getFirst().discard();
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aStorageThatEndsWithTheRealmLeavesWhatWasPutIn(GameTestHelper helper) {
        var scene = new Scene(helper);
        var realm = UUID.randomUUID();
        scene.turn(Blocks.CHEST, realm);
        ((Container) helper.getBlockEntity(AT)).setItem(5, new ItemStack(Items.DIAMOND, 40));
        helper.assertTrue(ConversionService.restoreRealm(helper.getLevel().getServer(), scene.id, realm).success(),
                "The realm could not end its chest");
        scene.assertLeft("The chest that ended with the realm", new ItemStack(Items.DIAMOND, 40), Items.CHEST, 0);

        ((Container) scene.turn(EntityType.CHEST_BOAT, realm)).setItem(5, new ItemStack(Items.DIAMOND, 40));
        helper.assertTrue(ConversionService.restoreRealm(helper.getLevel().getServer(), scene.id, realm).success(),
                "The realm could not end its boat");
        scene.assertLeft("The boat that ended with the realm", new ItemStack(Items.DIAMOND, 40), Items.OAK_CHEST_BOAT, 0);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_vessel_contents_broken")
    public static void aBrokenStorageLeavesItsContentsOnce(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.author.player().setInvulnerable(true);
        scene.turn(Blocks.CHEST, null);
        ((Container) helper.getBlockEntity(AT)).setItem(5, new ItemStack(Items.DIAMOND, 40));
        helper.assertTrue(scene.author.player().gameMode.destroyBlock(helper.absolutePos(AT)), "The chest was not broken");
        scene.assertLeft("The broken chest", new ItemStack(Items.DIAMOND, 40), Items.CHEST, 1);

        scene.turn(Blocks.CHEST, null);
        ((Container) helper.getBlockEntity(AT)).setItem(5, new ItemStack(Items.DIAMOND, 40));
        var beside = helper.absolutePos(AT.above()).getCenter();
        helper.getLevel().explode(null, beside.x, beside.y, beside.z, 2, Level.ExplosionInteraction.BLOCK);
        helper.assertFalse(helper.getBlockState(AT).is(Blocks.CHEST), "The chest was not blown up");
        scene.assertCount("The blown up chest", Items.DIAMOND, 40);
        helper.assertTrue(scene.count(Items.CHEST) <= 1, "The blown up chest must not leave more than itself");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void undoingAFilledItemLeavesWhatWasPutIn(GameTestHelper helper) {
        var scene = new Scene(helper);
        var filling = ItemContainerContents.fromItems(List.of(new ItemStack(Items.DIAMOND, 40)));
        ((ItemEntity) scene.turn(Items.SHULKER_BOX)).getItem().set(DataComponents.CONTAINER, filling);
        scene.undo();
        scene.assertLeft("The undone shulker box on the ground", new ItemStack(Items.DIAMOND, 40), Items.SHULKER_BOX, 0);

        var thing = (ItemEntity) scene.turn(Items.SHULKER_BOX);
        thing.getItem().set(DataComponents.CONTAINER, filling);
        thing.setNoPickUpDelay();
        thing.playerTouch(scene.author.player());
        helper.assertTrue(thing.isRemoved(), "The shulker box was not picked up");
        scene.undo();
        helper.assertTrue(scene.author.player().getInventory().countItem(Items.SHULKER_BOX) == 0, "The undone shulker box stayed");
        scene.assertLeft("The undone shulker box in an inventory", new ItemStack(Items.DIAMOND, 40), Items.SHULKER_BOX, 0);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void undoingAnObjectOrABodyLeavesWhatItWasGiven(GameTestHelper helper) {
        var scene = new Scene(helper);
        ((ItemFrame) scene.turn(EntityType.ITEM_FRAME, null)).setItem(new ItemStack(Items.DIAMOND));
        scene.undo();
        scene.assertLeft("The undone item frame", new ItemStack(Items.DIAMOND), Items.ITEM_FRAME, 0);

        ((LivingEntity) scene.turn(EntityType.ARMOR_STAND, null)).setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
        scene.undo();
        scene.assertLeft("The undone armor stand", new ItemStack(Items.DIAMOND_HELMET), Items.ARMOR_STAND, 0);

        ((Container) scene.turn(EntityType.CHEST_MINECART, null)).setItem(5, new ItemStack(Items.DIAMOND, 40));
        scene.undo();
        scene.assertLeft("The undone minecart", new ItemStack(Items.DIAMOND, 40), Items.CHEST_MINECART, 0);

        var donkey = scene.turn(EntityType.DONKEY, null);
        donkey.getSlot(400).set(new ItemStack(Items.SADDLE));
        donkey.getSlot(499).set(new ItemStack(Items.CHEST));
        donkey.getSlot(500).set(new ItemStack(Items.DIAMOND, 40));
        ((Leashable) donkey).setLeashedTo(scene.author.player(), true);
        scene.undo();
        scene.assertCount("The undone donkey", Items.SADDLE, 1);
        scene.assertCount("The undone donkey", Items.LEAD, 1);
        scene.assertLeft("The undone donkey", new ItemStack(Items.DIAMOND, 40), Items.CHEST, 1);

        var horse = (LivingEntity) scene.turn(EntityType.HORSE, null);
        horse.setItemSlot(EquipmentSlot.BODY, new ItemStack(Items.DIAMOND_HORSE_ARMOR));
        scene.undo();
        scene.assertLeft("The undone horse", new ItemStack(Items.DIAMOND_HORSE_ARMOR), Items.SADDLE, 0);
        helper.succeed();
    }

    /** One author who turns one zombie after the other into something, always in the same cell. */
    private static final class Scene {
        private final GameTestHelper helper;
        private final TwohOnlinePlayer author;
        private UUID id;

        Scene(GameTestHelper helper) {
            this.helper = helper;
            author = new TwohOnlinePlayer(helper, AT.offset(2, 0, 0));
            helper.setBlock(AT.below(), Blocks.STONE);
        }

        UUID turn(Block block, @Nullable UUID realm) {
            return turn(new ConversionResult(ConversionResult.Kind.BLOCK, BuiltInRegistries.BLOCK.getKey(block)), realm);
        }

        Entity turn(Item item) {
            turn(new ConversionResult(ConversionResult.Kind.ITEM, BuiltInRegistries.ITEM.getKey(item)), null);
            return thing();
        }

        Entity turn(EntityType<?> type, @Nullable UUID realm) {
            turn(ConversionResult.entity(helper.getLevel(), type).orElseThrow(), realm);
            return thing();
        }

        private UUID turn(ConversionResult result, @Nullable UUID realm) {
            lying().forEach(Entity::discard);
            var zombie = helper.spawn(EntityType.ZOMBIE, AT);
            TwohTestIsolation.of(helper).guard(zombie);
            var outcome = ConversionService.convert(author.player(), zombie, result, 100, realm, () -> true);
            helper.assertTrue(outcome.success(), "Could not turn the being into " + result + ": " + outcome.code());
            id = outcome.recordId();
            return zombie.getUUID();
        }

        private Entity thing() {
            return loaded(ConversionService.record(helper.getLevel().getServer(), id).orElseThrow().site().entity());
        }

        void undo() {
            helper.assertTrue(ConversionService.restore(author.player(), id, () -> true).success(), "The form was not undone");
        }

        Entity loaded(UUID entity) {
            return helper.getLevel().getEntity(entity);
        }

        private List<ItemEntity> lying() {
            return helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(AT)).inflate(3), Entity::isAlive);
        }

        void assertLeft(String what, ItemStack put, Item own, int ownCount) {
            assertCount(what, put.getItem(), put.getCount());
            assertCount(what, own, ownCount);
        }

        void assertCount(String what, Item item, int count) {
            int found = count(item);
            helper.assertTrue(found == count, what + " must leave " + count + " " + item + ", not " + found);
        }

        int count(Item item) {
            return lying().stream().map(ItemEntity::getItem).filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
        }
    }
}
