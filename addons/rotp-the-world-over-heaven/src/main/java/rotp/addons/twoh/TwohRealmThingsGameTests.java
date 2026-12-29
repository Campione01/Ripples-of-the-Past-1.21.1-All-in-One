package rotp.addons.twoh;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.decoration.Painting;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.entity.vehicle.ChestBoat;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.EnchantedBookItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BeehiveBlockEntity;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TwohOverwriteRuntime.Bound;
import rotp.addons.twoh.TwohRealmFormsGameTests.Arena;
import rotp.addons.twoh.net.OverwriteWire.EffectChoice;
import rotp.addons.twoh.net.OverwriteWire.FormKind;
import rotp.addons.twoh.net.OverwriteWire.ItemEdit;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.OverwriteTargetLock;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;
import rotp.addons.twoh.overwrite.conversion.FormAnswers;
import rotp.addons.twoh.overwrite.slots.CellRef.Part;
import rotp.addons.twoh.realm.RealmRecovery;
import rotp.addons.twoh.time.TwohZeroing;
import rotp.core.api.time.TimeImmunities;
import rotp.core.customobjects.entity_projectile.ClackersEntity;
import rotp.core.init.ModItems;

/**
 * What he writes on stacks and into cells in his own Dark Dimension costs a tenth and ends with it, unless he wants it to last. What he
 * writes on the ground there ends with it at the full price too. A thing that he made to last goes home, and so does what he took to
 * last, what somebody has put into a chest, hung up or set there, and what may be picked up again.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohRealmThingsGameTests {
    /** Each test alone: its scene sets server rules. */
    private static final String BATCH = "twoh_realm_things";
    private static final Bound HAND = new Bound(TargetKind.HELD_MAIN, null, false);

    private TwohRealmThingsGameTests() {}

    @GameTest(template = "empty", batch = BATCH + "_stacks")
    public static void whatHeCarriesIsAtHomeWhatHeWroteToLast(GameTestHelper helper) throws IOException {
        var arena = new Arena(helper);
        var author = arena.author();
        var speed = List.of(new EffectChoice(ResourceLocation.withDefaultNamespace("speed"), 1));

        author.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        write(arena, HAND, held("item_enchant", 3, "minecraft:sharpness").withPermanent(true));
        var sword = author.getMainHandItem().copy();
        write(arena, HAND, held("item_enchant", 5, "minecraft:sharpness"));
        write(arena, HAND, held("item_aura", 0, "").withEdit(new ItemEdit("HELD", speed, 200, false, false, 100, true, false)));
        write(arena, HAND, new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("form"), TargetMode.HELD_MAIN, 0, "", "", false, null,
                new TwohOverwriteOrder.ResultSelection(FormKind.ITEM, ResourceLocation.withDefaultNamespace("gold_ingot"), 1,
                        new FormAnswers(0, false, true, false))));
        helper.assertFalse(ItemStack.isSameItemSameComponents(author.getMainHandItem(), sword), "Nothing was written on the sword");
        author.getInventory().setItem(20, author.getMainHandItem());

        author.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.APPLE));
        write(arena, HAND, held("item_never_consumed", 1, "").withPermanent(true));
        var apple = author.getMainHandItem().copy();
        write(arena, HAND, held("item_meal", 0, "").withGrant(new ItemEdit("EATEN", speed, 200, false, false, 0, false, false)));
        helper.assertFalse(ItemStack.isSameItemSameComponents(author.getMainHandItem(), apple), "The apple is no meal");
        var lying = new ItemEntity(arena.realm, author.getX() + 2, author.getY(), author.getZ(), author.getMainHandItem(), 0, 0, 0);
        lying.setNoGravity(true);
        author.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        helper.assertTrue(arena.realm.addFreshEntity(lying), "Could not drop the apple");

        arena.closed(() -> {
            helper.assertTrue(ItemStack.matches(author.getInventory().getItem(20), sword),
                    "In his bag the sword is " + author.getInventory().getItem(20).getComponentsPatch() + " instead of " + sword.getComponentsPatch());
            var home = atHome(arena).stream().map(ItemEntity::getItem).filter(stack -> stack.is(Items.APPLE)).toList();
            helper.assertTrue(home.size() == 1 && ItemStack.matches(home.getFirst(), apple), "Of the apple there is at home " + home);
        }).thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "_made")
    public static void whatHeMadeInTheArenaStaysThereAndWhatItWasMadeOfIsHisAgain(GameTestHelper helper) throws IOException {
        var arena = new Arena(helper);
        var author = arena.author();
        var bag = author.getInventory();
        author.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.APPLE, 3));
        write(arena, HAND, TwohRealmFormsGameTests.into(TargetMode.HELD_MAIN, FormKind.ITEM, "stick", false));
        bag.setItem(20, author.getMainHandItem());
        author.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.COAL, 2));
        write(arena, HAND, TwohRealmFormsGameTests.into(TargetMode.HELD_MAIN, FormKind.ITEM, "stone", true));
        bag.setItem(21, author.getMainHandItem());
        author.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        outOfNothing(arena, "gold_block", false);
        outOfNothing(arena, "stick", true);
        helper.assertTrue(bag.countItem(Items.STICK) > 1 && bag.countItem(Items.GOLD_BLOCK) == 1 && bag.countItem(Items.APPLE) == 0,
                "He has not got what he made: " + bag.items);

        arena.closed(() -> helper.assertTrue(bag.countItem(Items.APPLE) == 3 && bag.countItem(Items.GOLD_BLOCK) == 0
                        && bag.countItem(Items.STONE) > 0 && bag.countItem(Items.COAL) == 0 && bag.countItem(Items.STICK) == 1,
                "At home he has " + bag.items)).thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "_crafted")
    public static void whatHeCraftsAloneFromThingsThatEndWithTheArenaEndsToo(GameTestHelper helper) throws IOException {
        var arena = new Arena(helper);
        var author = arena.author();
        var bag = author.getInventory();
        for (var item : List.of(Items.IRON_BLOCK, Items.RAW_IRON, Items.LAVA_BUCKET, Items.MILK_BUCKET)) TwohOwnedItems.add(author, item);
        for (var item : List.of("iron_block", "raw_iron", "lava_bucket", "milk_bucket", "milk_bucket", "milk_bucket")) outOfNothing(arena, item, false);

        craft(arena, author.inventoryMenu, taken(arena, Items.IRON_BLOCK));
        helper.assertValueEqual(bag.countItem(Items.IRON_INGOT), 9, "Ingots of the block");
        craft(arena, author.inventoryMenu, taken(arena, Items.IRON_INGOT), new ItemStack(Items.FLINT));
        author.openMenu(new SimpleMenuProvider((id, inventory, player) -> new CraftingMenu(id, inventory,
                ContainerLevelAccess.create(arena.realm, player.blockPosition())), Component.empty()));
        craft(arena, author.containerMenu, taken(arena, Items.MILK_BUCKET), taken(arena, Items.MILK_BUCKET), taken(arena, Items.MILK_BUCKET),
                new ItemStack(Items.SUGAR), new ItemStack(Items.EGG), new ItemStack(Items.SUGAR),
                new ItemStack(Items.WHEAT), new ItemStack(Items.WHEAT), new ItemStack(Items.WHEAT));
        author.closeContainer();

        var place = place(arena, 2, 2);
        arena.realm.setBlockAndUpdate(place, Blocks.FURNACE.defaultBlockState());
        var furnace = (AbstractFurnaceBlockEntity) arena.realm.getBlockEntity(place);
        furnace.setItem(0, taken(arena, Items.RAW_IRON));
        furnace.setItem(1, taken(arena, Items.LAVA_BUCKET));
        for (int tick = 0; furnace.getItem(2).isEmpty() && tick < 300; tick++) {
            AbstractFurnaceBlockEntity.serverTick(arena.realm, place, arena.realm.getBlockState(place), furnace);
        }
        for (int slot : new int[] {1, 2}) bag.add(furnace.removeItem(slot, 1));
        helper.assertTrue(bag.countItem(Items.IRON_INGOT) == 9 && bag.countItem(Items.FLINT_AND_STEEL) == 1 && bag.countItem(Items.CAKE) == 1
                && bag.countItem(Items.BUCKET) == 4, "He has not got all that he crafted and smelted: " + bag.items);

        arena.closed(() -> helper.assertTrue(bag.countItem(Items.IRON_INGOT) == 0 && bag.countItem(Items.BUCKET) == 0
                        && bag.countItem(Items.FLINT_AND_STEEL) == 1 && bag.countItem(Items.CAKE) == 1, "At home he has " + bag.items)).thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "_stations")
    public static void whatHeMakesWithAPartOfHisOwnLastsAtEveryStation(GameTestHelper helper) throws IOException {
        var arena = new Arena(helper);
        var author = arena.author();
        var bag = author.getInventory();
        for (var item : List.of(Items.DIAMOND_SWORD, Items.DIAMOND_PICKAXE, Items.DIAMOND_AXE, Items.SHEARS, Items.WHITE_BANNER)) {
            TwohOwnedItems.add(author, item);
        }
        for (var item : List.of("diamond_sword", "diamond_pickaxe", "diamond_axe", "shears", "white_banner")) outOfNothing(arena, item, false);
        author.giveExperienceLevels(30);

        shiftClick(arena, station(arena, Blocks.SMITHING_TABLE, new ItemStack(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE),
                taken(arena, Items.DIAMOND_SWORD), new ItemStack(Items.NETHERITE_INGOT)), 3);
        var efficiency = arena.realm.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.EFFICIENCY);
        var anvil = (AnvilMenu) station(arena, Blocks.ANVIL, taken(arena, Items.DIAMOND_PICKAXE),
                EnchantedBookItem.createForEnchantment(new EnchantmentInstance(efficiency, 1)));
        anvil.setItemName("Mine");
        shiftClick(arena, anvil, 2);
        anvil = (AnvilMenu) station(arena, Blocks.ANVIL, taken(arena, Items.DIAMOND_AXE));
        anvil.setItemName("Mine");
        shiftClick(arena, anvil, 2);
        shiftClick(arena, station(arena, Blocks.GRINDSTONE, taken(arena, Items.SHEARS), new ItemStack(Items.SHEARS)), 2);
        var loom = station(arena, Blocks.LOOM, taken(arena, Items.WHITE_BANNER), new ItemStack(Items.RED_DYE));
        loom.clickMenuButton(author, 0);
        shiftClick(arena, loom, 3);
        author.closeContainer();
        helper.assertTrue(bag.countItem(Items.NETHERITE_SWORD) == 1 && bag.countItem(Items.DIAMOND_PICKAXE) == 1 && bag.countItem(Items.DIAMOND_AXE) == 1
                && bag.countItem(Items.SHEARS) == 1 && bag.countItem(Items.WHITE_BANNER) == 1, "He has not got all that he made: " + bag.items);

        arena.closed(() -> helper.assertTrue(bag.countItem(Items.NETHERITE_SWORD) == 1 && bag.countItem(Items.DIAMOND_PICKAXE) == 1
                        && bag.countItem(Items.SHEARS) == 1 && bag.countItem(Items.WHITE_BANNER) == 1 && bag.countItem(Items.DIAMOND_AXE) == 0,
                "At home he has " + bag.items)).thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "_home")
    public static void aThingThatHeMadeToLastComesHomeAndCanBeUndoneThere(GameTestHelper helper) throws IOException {
        var arena = new Arena(helper);
        var author = arena.author();
        var cart = cart(arena, 3);
        var nobodys = cart(arena, -3);
        write(arena, arena.lockOn(cart), TwohRealmFormsGameTests.into(TargetMode.CROSSHAIR, FormKind.ENTITY, "chest_boat", true));
        var boat = arena.around(ChestBoat.class).getFirst();
        var sword = new ItemStack(Items.IRON_SWORD);
        sword.setDamageValue(7);
        boat.setItem(0, new ItemStack(Items.COAL, 5));
        boat.setItem(boat.getContainerSize() - 1, sword.copy());
        var pig = arena.being(EntityType.PIG, 4);
        helper.assertTrue(pig.startRiding(boat), "The pig does not ride in the boat");

        author.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.APPLE, 2));
        var painting = TwohRealmFormsGameTests.into(TargetMode.HELD_MAIN, FormKind.ENTITY, "painting", true);
        place(arena, 0, 3);
        write(arena, HAND, painting);
        var small = arena.around(Painting.class).getFirst();
        author.setYRot(180);
        for (int x = -2; x <= 2; x++) arena.realm.setBlockAndUpdate(place(arena, x, -3).above(), Blocks.STONE.defaultBlockState());
        write(arena, HAND, painting);
        var wide = arena.around(Painting.class).stream().filter(each -> each != small).findFirst().orElseThrow();
        helper.assertTrue(small.getVariant().value().width() == 1 && wide.getVariant().value().width() == 4,
                "The pictures are " + small.getVariant() + " and " + wide.getVariant());

        // A shaft just wide enough for him: walls for the small picture, none for the wide one, and no room for the boat.
        var entrance = new BlockPos(1, 2, 1);
        for (var side : Direction.Plane.HORIZONTAL) {
            helper.setBlock(entrance.relative(side), Blocks.STONE);
            helper.setBlock(entrance.relative(side).above(), Blocks.STONE);
        }
        helper.setBlock(entrance.above(2), Blocks.STONE);
        arena.closed(() -> {
            arena.assertBack(pig);
            helper.assertTrue(arena.loaded(boat.getUUID()) instanceof ChestBoat home && ItemStack.matches(home.getItem(0), new ItemStack(Items.COAL, 5))
                            && ItemStack.matches(home.getItem(home.getContainerSize() - 1), sword) && arena.level.noBlockCollision(home, home.getBoundingBox()),
                    "The boat with all it held is " + arena.loaded(boat.getUUID()));
            helper.assertTrue(arena.loaded(small.getUUID()) instanceof Painting home && home.survives() && home.getVariant().equals(small.getVariant()),
                    "The small painting is " + arena.loaded(small.getUUID()));
            helper.assertTrue(arena.loaded(wide.getUUID()) == null
                            && atHome(arena).stream().filter(drop -> drop.getItem().is(Items.PAINTING)).count() == 1,
                    "Without a wall the wide painting is " + arena.loaded(wide.getUUID()) + ", and there lies " + atHome(arena));
            helper.assertTrue(arena.loaded(nobodys.getUUID()) == null, "A cart that he did not make came home");
            var rows = TwohOwnWritesGameTests.operations(TwohOverwriteView.authored(author));
            helper.assertValueEqual(rows, List.of("form", "form", "form"), "On his list at home");

            ((ChestBoat) arena.loaded(boat.getUUID())).clearContent();
            arena.undoAll();
            var back = arena.loaded(cart.getUUID());
            helper.assertTrue(arena.loaded(boat.getUUID()) == null && back != null && back.distanceTo(author) < 2,
                    "After the undo at home the cart is " + back + ", the boat " + arena.loaded(boat.getUUID()));
            helper.assertTrue(arena.loaded(small.getUUID()) == null && author.getInventory().countItem(Items.APPLE) == 2,
                    "After the undo at home the painting is " + arena.loaded(small.getUUID()) + ", and he has " + author.getInventory().items);
            arena.assertNothingLeft();
            back.discard();
        }).thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "_timed", timeoutTicks = 300)
    public static void whatWasToLastForATimeEndsAtHomeAndGivesBackWhatItTook(GameTestHelper helper) throws IOException {
        var arena = new Arena(helper);
        var bag = arena.author().getInventory();
        var coal = drop(arena, new ItemStack(Items.COAL, 5), -2);
        var stone = place(arena, 0, 3);
        var iron = chest(arena, new ItemStack(Items.IRON_INGOT, 3));
        int seconds = 2;
        var stick = TwohAuthorScene.form(FormKind.ITEM, ResourceLocation.withDefaultNamespace("stick"), seconds).withPermanent(true);
        var pigs = new ArrayList<Pig>();
        arena.closed(() -> {
            write(arena, arena.lockOn(coal), stick);
            pickUp(arena, arena.around(ItemEntity.class).getFirst());
            write(arena, iron, stick);
            write(arena, on(arena, stone, TargetKind.CROSSHAIR), TwohAuthorScene.form(FormKind.ENTITY,
                    ResourceLocation.withDefaultNamespace("pig"), seconds).withPermanent(true));
            pigs.addAll(arena.around(Pig.class));
        }, () -> {
            arena.assertBack(pigs.getFirst());
            // The iron in the chest became one stick.
            helper.assertTrue(bag.countItem(Items.STICK) == 5 && hasAtHome(arena, Items.STICK) == 6 && hasAtHome(arena, Items.COAL) == 0
                    && hasAtHome(arena, Items.IRON_INGOT) == 0, "Before the time is over he has " + bag.items + " at home, and there lies " + atHome(arena));
            helper.assertValueEqual(TwohOwnWritesGameTests.operations(TwohOverwriteView.authored(arena.author())),
                    List.of("form", "form", "form"), "On his list at home");
        }).thenIdle(seconds * TwohTimedFormsGameTests.A_SECOND)
                .thenExecuteFor(TwohTimedFormsGameTests.LOOKED_THROUGH, arena.owner::tick)
                .thenExecute(() -> {
                    helper.assertTrue(arena.loaded(pigs.getFirst().getUUID()) == null, "The pig that he made of a stone is still there");
                    helper.assertTrue(hasAtHome(arena, Items.STICK) == 0 && hasAtHome(arena, Items.COAL) == 5 && hasAtHome(arena, Items.IRON_INGOT) == 3,
                            "When the time is over he has " + bag.items + ", and there lies " + atHome(arena));
                    helper.assertTrue(TwohOverwriteView.authored(arena.author()).isEmpty(), "Still on his list: "
                            + TwohOwnWritesGameTests.operations(TwohOverwriteView.authored(arena.author())));
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "_taken")
    public static void whatHeTookToLastIsThereAgainWhenHeUndoesItAtHome(GameTestHelper helper) throws IOException {
        var arena = new Arena(helper);
        var author = arena.author();
        write(arena, arena.lockOn(drop(arena, new ItemStack(Items.COAL, 5), -2)),
                TwohRealmFormsGameTests.into(TargetMode.CROSSHAIR, FormKind.ITEM, "stick", true));
        pickUp(arena, arena.around(ItemEntity.class).getFirst());
        author.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.APPLE));
        write(arena, HAND, TwohRealmFormsGameTests.into(TargetMode.HELD_MAIN, FormKind.ENTITY, "pig", true));
        arena.around(Pig.class).getFirst().discard();
        unasked(arena, chest(arena, new ItemStack(Items.IRON_INGOT, 3)), TwohAuthorScene.order("erase"));
        write(arena, on(arena, place(arena, 0, 3), TargetKind.CROSSHAIR), into("gold_block", true));

        arena.closed(() -> {
            helper.assertValueEqual(TwohOwnWritesGameTests.operations(TwohOverwriteView.authored(author)).stream().sorted().toList(),
                    List.of("erase", "form", "form"), "On his list at home");
            arena.undoAll();
            helper.assertTrue(hasAtHome(arena, Items.COAL) == 5 && hasAtHome(arena, Items.APPLE) == 1 && hasAtHome(arena, Items.IRON_INGOT) == 3,
                    "After the undo at home he has " + author.getInventory().items + ", and there lies " + atHome(arena));
            helper.assertTrue(TwohOverwriteView.authored(author).isEmpty(), "Still on his list: "
                    + TwohOwnWritesGameTests.operations(TwohOverwriteView.authored(author)));
        }).thenSucceed();
    }

    /** Each write is asked for where its target is by now. What he had made before the moment stays. */
    @GameTest(template = "empty", batch = BATCH + "_zeroed")
    public static void aReturnToZeroAtHomeTakesBackWhatHeHadWrittenInTheArenaToLast(GameTestHelper helper) throws IOException {
        var arena = new Arena(helper);
        var author = arena.author();
        var boat = TwohRealmFormsGameTests.into(TargetMode.CROSSHAIR, FormKind.ENTITY, "chest_boat", true);
        var stick = TwohRealmFormsGameTests.into(TargetMode.CROSSHAIR, FormKind.ITEM, "stick", true);
        var carts = List.of(cart(arena, 3), cart(arena, -3));
        arena.write(arena.lockOn(carts.getFirst()), boat);
        var boats = new ArrayList<>(arena.around(ChestBoat.class));
        var iron = chest(arena, new ItemStack(Items.IRON_INGOT, 3));
        var zombie = arena.being(EntityType.ZOMBIE, 5);
        zombie.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        helper.assertTrue(OverwriteMarks.contact(author, zombie), "Could not mark the zombie");
        var sword = cell(arena, zombie, EquipmentSlot.MAINHAND);
        var cow = arena.being(EntityType.COW, -5);

        helper.runAfterDelay(2, () -> {
            long moment = arena.level.getGameTime() - 1;
            arena.closed(() -> {
                arena.write(arena.lockOn(carts.getLast()), boat);
                arena.around(ChestBoat.class).stream().filter(each -> each != boats.getFirst()).forEach(boats::add);
                arena.write(iron, TwohAuthorScene.order("erase"));
                arena.write(sword, stick);
                arena.write(cow, TwohAuthorScene.order("erase"));
            }, () -> {
                var rows = TwohOverwriteView.authored(author);
                helper.assertTrue(rows.size() == 5 && rows.stream().allMatch(row -> row.place().dimension() == arena.level.dimension()),
                        "On his list at home: " + rows);
                var requiem = TwohZeroingContestGameTests.requiem(helper);
                arena.onEnd(() -> TwohZeroingContestGameTests.end(requiem));
                var region = new AABB(author.blockPosition()).inflate(9);
                TwohMockPlayer.holdParts(author, 1);
                TwohMockPlayer.holdParts(requiem, 1);
                helper.assertValueEqual(TwohZeroing.takeBackSince(arena.level, region, moment, requiem), Map.of(),
                        "What was taken back from one with as many parts");
                for (var thing : List.of(boats.getFirst(), boats.getLast(), carts.getFirst(), carts.getLast())) {
                    helper.assertTrue(TimeImmunities.exemptFromRewind(arena.level, thing.getUUID(), moment), "A rewind at home undoes " + thing);
                }

                TwohMockPlayer.holdParts(requiem, 2);
                helper.assertValueEqual(TwohZeroing.takeBackSince(arena.level, region, moment, requiem), Map.of(author.getUUID(), 4),
                        "What was taken back from one with fewer");
                helper.assertTrue(arena.loaded(boats.getFirst().getUUID()) instanceof ChestBoat && arena.loaded(carts.getFirst().getUUID()) == null,
                        "The boat from before the moment is " + arena.loaded(boats.getFirst().getUUID()));
                helper.assertTrue(arena.loaded(boats.getLast().getUUID()) == null && arena.loaded(carts.getLast().getUUID()) != null,
                        "The boat from after it is " + arena.loaded(boats.getLast().getUUID()));
                helper.assertTrue(arena.loaded(zombie.getUUID()) instanceof LivingEntity back && back.getMainHandItem().is(Items.IRON_SWORD),
                        "The zombie has not got its sword back");
                arena.assertBack(cow);
                var lying = atHome(arena).stream().filter(drop -> drop.getItem().is(Items.IRON_INGOT)).toList();
                helper.assertTrue(lying.size() == 1 && lying.getFirst().getItem().getCount() == 3
                        && TimeImmunities.exemptFromRewind(arena.level, lying.getFirst().getUUID(), moment), "Of the iron there lies " + lying);
                for (var thing : List.of(boats.getFirst(), carts.getLast())) arena.loaded(thing.getUUID()).discard();
            }).thenSucceed();
        });
    }

    @GameTest(template = "empty", batch = BATCH + "_contents")
    public static void whatHePutIntoAChestOfTheArenaComesHome(GameTestHelper helper) throws IOException {
        var arena = new Arena(helper);
        var author = arena.author();
        var bag = author.getInventory();
        outOfNothing(arena, "gold_block", false);
        for (var stack : List.of(new ItemStack(Items.COAL, 5), new ItemStack(Items.DIAMOND, 2))) bag.add(stack);
        var place = place(arena, 2, -2);
        arena.realm.setBlockAndUpdate(place, Blocks.CHEST.defaultBlockState());
        var menu = open(arena, place);
        for (int slot = menu.slots.size() - bag.items.size(); slot < menu.slots.size(); slot++) shiftClick(arena, menu, slot);
        author.closeContainer();
        var chest = (Container) arena.realm.getBlockEntity(place);
        helper.assertTrue(bag.isEmpty() && chest.countItem(Items.GOLD_BLOCK) == 1 && chest.countItem(Items.COAL) == 5
                && chest.countItem(Items.DIAMOND) == 2, "Not all of it has gone into the chest: " + bag.items);
        int diamonds = 0;
        while (!chest.getItem(diamonds).is(Items.DIAMOND)) diamonds++;
        write(arena, cell(arena, on(arena, place, TargetKind.CROSSHAIR), Part.STORE, diamonds),
                TwohAuthorScene.form(FormKind.ITEM, ResourceLocation.withDefaultNamespace("stick")));
        helper.assertTrue(chest.countItem(Items.DIAMOND) == 0 && chest.countItem(Items.STICK) > 0, "The diamonds are no sticks");
        var cart = EntityType.CHEST_MINECART.create(arena.realm);
        cart.setNoGravity(true);
        cart.setPos(author.position().add(-3, 0, 2));
        cart.setItem(4, new ItemStack(Items.IRON_INGOT, 3));
        helper.assertTrue(arena.realm.addFreshEntity(cart), "Could not spawn the cart");
        var hive = place(arena, 3, 0);
        arena.realm.setBlockAndUpdate(hive, Blocks.BEEHIVE.defaultBlockState());
        ((BeehiveBlockEntity) arena.realm.getBlockEntity(hive)).addOccupant(EntityType.BEE.create(arena.realm));

        arena.closed(() -> {
            var bees = arena.level.getEntitiesOfClass(Bee.class, new AABB(author.blockPosition()).inflate(6), Entity::isAlive);
            bees.forEach(Entity::discard);
            helper.assertTrue(hasAtHome(arena, Items.COAL) == 5 && hasAtHome(arena, Items.DIAMOND) == 2 && hasAtHome(arena, Items.IRON_INGOT) == 3
                    && bees.size() == 1, "Of what is his he has at home " + bag.items + " and " + bees + ", and there lies " + atHome(arena));
            helper.assertTrue(hasAtHome(arena, Items.GOLD_BLOCK) == 0 && hasAtHome(arena, Items.STICK) == 0 && arena.loaded(cart.getUUID()) == null,
                    "What ends with the arena or belongs to it came home: " + atHome(arena));
        }).thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "_hung")
    public static void whatHeHungInTheArenaComesHomeWithWhatIsInIt(GameTestHelper helper) throws IOException {
        var arena = new Arena(helper);
        var author = arena.author();
        hang(arena, Items.PAINTING, 2);
        var painting = arena.around(Painting.class).getFirst();
        hang(arena, Items.ITEM_FRAME, 0);
        var frame = arena.around(ItemFrame.class).getFirst();
        var sword = new ItemStack(Items.IRON_SWORD);
        sword.setDamageValue(7);
        author.setItemInHand(InteractionHand.MAIN_HAND, sword.copy());
        author.interactOn(frame, InteractionHand.MAIN_HAND);
        helper.assertTrue(author.getMainHandItem().isEmpty() && ItemStack.matches(frame.getItem(), sword), "In the frame hangs " + frame.getItem());
        var pig = arena.being(EntityType.PIG, -3);
        arena.write(pig, TwohRealmFormsGameTests.into(TargetMode.CROSSHAIR, FormKind.ENTITY, "item_frame", true));
        ((ItemFrame) arena.realm.getEntity(arena.form(pig.getUUID()).site().entity())).setItem(new ItemStack(Items.DIAMOND));

        arena.closed(() -> {
            helper.assertTrue(hasAtHome(arena, Items.ITEM_FRAME) == 1 && hasAtHome(arena, Items.IRON_SWORD) == 1 && hasAtHome(arena, Items.DIAMOND) == 1
                            && hasAtHome(arena, Items.PAINTING) == 1 && atHome(arena).stream().anyMatch(drop -> ItemStack.matches(drop.getItem(), sword)),
                    "At home he has " + author.getInventory().items + ", and there lies " + atHome(arena));
            helper.assertTrue(frame.isRemoved() && painting.isRemoved(), "What he hung up is still in the arena");
            helper.assertTrue(arena.form(pig.getUUID()) != null, "The pig that he made a frame is lost");
        }).thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "_shot")
    public static void whatHeThrewAndShotComesHomeIfItMayBePickedUp(GameTestHelper helper) throws IOException {
        var arena = new Arena(helper);
        var author = arena.author();
        var bag = author.getInventory();
        var endless = new ItemStack(Items.BOW);
        endless.enchant(arena.realm.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.INFINITY), 1);
        bag.add(new ItemStack(Items.ARROW, 2));
        author.setXRot(25);
        var clackers = ModItems.CLACKERS.get();
        for (var weapon : List.of(new ItemStack(Items.TRIDENT), new ItemStack(Items.BOW), endless, new ItemStack(clackers))) {
            // Another way than the arrows, which can hit them.
            if (weapon.is(clackers)) author.setYRot(author.getYRot() + 60);
            author.setItemInHand(InteractionHand.MAIN_HAND, weapon);
            weapon.getItem().releaseUsing(weapon, arena.realm, author, weapon.getUseDuration(author) - 20);
        }
        var thrown = arena.around(ThrownTrident.class).getFirst();
        var pair = arena.around(ClackersEntity.class).getFirst();
        helper.assertTrue(arena.around(AbstractArrow.class).size() == 3 && bag.countItem(Items.TRIDENT) == 0 && bag.countItem(Items.ARROW) == 1
                && bag.countItem(clackers) == 0, "There fly " + arena.around(AbstractArrow.class) + ", and he has " + bag.items);

        arena.closed(() -> {
            helper.assertTrue(hasAtHome(arena, Items.TRIDENT) == 1 && hasAtHome(arena, Items.ARROW) == 2 && hasAtHome(arena, clackers) == 1
                            && atHome(arena).stream().anyMatch(drop -> ItemStack.matches(drop.getItem(), thrown.getPickupItem())),
                    "At home he has " + bag.items + ", and there lies " + atHome(arena));
            helper.assertTrue(thrown.isRemoved() && pair.isRemoved(), "What he threw is still in the arena");
        }).thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "_mended")
    public static void whatHeMendsCostsATenthWhereverItLiesAndStaysMended(GameTestHelper helper) throws IOException {
        var arena = new Arena(helper);
        var author = arena.author();
        var worn = new ItemStack(Items.DIAMOND_SWORD);
        worn.setDamageValue(1000);
        worn.enchant(arena.realm.registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                .getHolderOrThrow(Enchantments.VANISHING_CURSE), 1);
        var repair = held("item_repair", 0, "");
        var uncurse = held("item_uncurse", 0, "");

        author.setItemInHand(InteractionHand.MAIN_HAND, worn.copy());
        long mended = unasked(arena, HAND, repair);
        long lifted = unasked(arena, HAND, uncurse);
        var lying = new ItemEntity(arena.realm, author.getX() + 2, author.getY(), author.getZ() + 1, worn.copy(), 0, 0, 0);
        lying.setNoGravity(true);
        helper.assertTrue(arena.realm.addFreshEntity(lying), "Could not drop the sword");
        var chest = place(arena, 2, 0);
        arena.realm.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
        var box = (Container) arena.realm.getBlockEntity(chest);
        box.setItem(0, worn.copy());
        for (var target : List.of(arena.lockOn(lying), cell(arena, on(arena, chest, TargetKind.CROSSHAIR), Part.STORE, 0))) {
            helper.assertValueEqual(unasked(arena, target, TwohAuthorScene.order("item_repair")), mended, "What he paid at " + target.kind());
        }
        helper.assertFalse(lying.getItem().isDamaged() || box.getItem(0).isDamaged(),
                "There is still " + lying.getItem().getComponentsPatch() + " and " + box.getItem(0).getComponentsPatch());
        box.clearContent();
        lying.discard();

        arena.closed(() -> {
            helper.assertTrue(ItemStack.matches(author.getMainHandItem(), new ItemStack(Items.DIAMOND_SWORD)),
                    "At home the sword is " + author.getMainHandItem().getComponentsPatch());
            author.setItemInHand(InteractionHand.MAIN_HAND, worn.copy());
            assertTenth(arena, mended, HAND, repair);
            assertTenth(arena, lifted, HAND, uncurse);
        }).thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "_cells")
    public static void aGuestGoesHomeWithWhatHeWoreUnlessItWasTakenToLast(GameTestHelper helper) throws IOException {
        var arena = new Arena(helper);
        var author = arena.author();
        var bag = author.getInventory();
        var zombie = arena.being(EntityType.ZOMBIE, 3);
        zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        zombie.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.LEATHER_BOOTS));
        helper.assertTrue(OverwriteMarks.contact(author, zombie), "Could not mark the zombie");
        write(arena, cell(arena, zombie, EquipmentSlot.HEAD), TwohAuthorScene.order("cell_take"));
        write(arena, cell(arena, zombie, EquipmentSlot.FEET), TwohAuthorScene.order("cell_take").withPermanent(true));
        author.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        write(arena, cell(arena, zombie, EquipmentSlot.MAINHAND), TwohAuthorScene.order("cell_put"));
        helper.assertTrue(bag.countItem(Items.IRON_HELMET) == 1 && bag.countItem(Items.LEATHER_BOOTS) == 1
                && zombie.getMainHandItem().is(Items.IRON_SWORD), "Not all of it has gone over: " + bag.items);

        arena.closed(() -> {
            arena.assertBack(zombie);
            var home = (LivingEntity) arena.loaded(zombie.getUUID());
            helper.assertTrue(home.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET)
                            && home.getItemBySlot(EquipmentSlot.FEET).isEmpty() && home.getMainHandItem().isEmpty(),
                    "At home the zombie has " + List.of(home.getItemBySlot(EquipmentSlot.HEAD), home.getItemBySlot(EquipmentSlot.FEET),
                            home.getMainHandItem()));
            helper.assertTrue(bag.countItem(Items.IRON_HELMET) == 0 && bag.countItem(Items.LEATHER_BOOTS) == 1
                    && bag.countItem(Items.IRON_SWORD) == 1, "At home he has " + bag.items);
        }).thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "_blocks")
    public static void aBlockThatEndsWithTheArenaGivesNothingWhenHeMinesIt(GameTestHelper helper) throws IOException {
        var arena = new Arena(helper);
        var author = arena.author();
        for (var item : List.of(Items.LAPIS_ORE, Items.CHEST, Items.COBBLESTONE)) TwohOwnedItems.add(author, item);
        author.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
        for (boolean lasting : List.of(false, true)) {
            var cell = place(arena, 2, lasting ? 2 : -2);
            write(arena, on(arena, cell, TargetKind.CROSSHAIR), into("lapis_ore", lasting));
            mine(arena, cell);
            helper.assertTrue(lying(arena).isEmpty() && arena.around(ExperienceOrb.class).isEmpty(), "Of the ore that he wrote for "
                    + (lasting ? "the full price" : "a tenth") + " there is " + lying(arena) + " and " + arena.around(ExperienceOrb.class));
        }

        var crop = place(arena, 3, 0);
        arena.realm.setBlockAndUpdate(crop.below(), Blocks.FARMLAND.defaultBlockState());
        arena.realm.setBlockAndUpdate(crop, Blocks.WHEAT.defaultBlockState());
        write(arena, on(arena, crop, TargetKind.CROSSHAIR), new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("block_ripe"),
                TargetMode.CROSSHAIR, 0, "", "ripe", false, null));
        mine(arena, crop);
        helper.assertTrue(lying(arena).size() == 1 && lying(arena).getFirst().is(Items.WHEAT_SEEDS), "What was sown gives " + lying(arena));
        clear(arena);

        var chest = place(arena, 2, 0);
        write(arena, on(arena, chest, TargetKind.CROSSHAIR), into("chest", false));
        ((Container) arena.realm.getBlockEntity(chest)).setItem(0, new ItemStack(Items.COAL, 5));
        mine(arena, chest);
        helper.assertTrue(lying(arena).size() == 1 && ItemStack.matches(lying(arena).getFirst(), new ItemStack(Items.COAL, 5)),
                "Of the chest with his coal there is " + lying(arena));
        clear(arena);

        outOfNothing(arena, "gold_block", false);
        var gold = author.getInventory().items.stream().filter(stack -> stack.is(Items.GOLD_BLOCK)).findFirst().orElseThrow();
        author.setItemInHand(InteractionHand.OFF_HAND, gold.split(1));
        var ground = place(arena, 2, 0);
        helper.assertTrue(author.gameMode.useItemOn(author, arena.realm, author.getOffhandItem(), InteractionHand.OFF_HAND,
                new BlockHitResult(Vec3.atCenterOf(ground).add(0, 0.5, 0), Direction.UP, ground, false)).consumesAction()
                && arena.realm.getBlockState(ground.above()).is(Blocks.GOLD_BLOCK), "He could not place the gold he had made");
        mine(arena, ground.above());
        helper.assertTrue(lying(arena).isEmpty(), "Of the gold that was made in there is " + lying(arena));
        var paid = new LinkedHashMap<TwohOverwriteOrder, Long>();
        var filling = TwohRealmFormsGameTests.into(TargetMode.CROSSHAIR_FRONT, FormKind.BLOCK, "gold_block", true);
        paid.put(filling, write(arena, on(arena, ground, TargetKind.CROSSHAIR_FRONT), filling));
        mine(arena, ground.above());
        helper.assertTrue(lying(arena).isEmpty(), "Of the gold that he put into an empty place there is " + lying(arena));

        for (var whole : List.of(TwohAuthorScene.order("block_harden").withPermanent(true), new TwohOverwriteOrder(
                TheWorldOverHeavenAddon.id("form"), TargetMode.CROSSHAIR, 0, "", "", true, null, new TwohOverwriteOrder.ResultSelection(
                FormKind.BLOCK, ResourceLocation.withDefaultNamespace("gold_block"), 1, new FormAnswers(0, false, true, false))))) {
            paid.put(whole, write(arena, on(arena, ground, TargetKind.CROSSHAIR), whole));
        }
        write(arena, on(arena, place(arena, -2, -2), TargetKind.CROSSHAIR), TwohAuthorScene.order("block_harden"));
        write(arena, on(arena, place(arena, -2, 2), TargetKind.CROSSHAIR), into("cobblestone", false));
        paid.put(into("cobblestone", true), write(arena, on(arena, place(arena, -3, 0), TargetKind.CROSSHAIR), into("cobblestone", true)));
        arena.closed(() -> {
            helper.assertTrue(TwohOverwriteView.authored(author).isEmpty() && BlockOverwrites.list(arena.realm, author.getUUID(), null).isEmpty(),
                    "On his list is left " + TwohOwnWritesGameTests.operations(TwohOverwriteView.authored(author)));
            var stone = OverwriteTargetLock.on(arena.level, helper.absolutePos(new BlockPos(3, 1, 3)), Direction.UP, arena.stand());
            paid.forEach((order, souls) -> helper.assertValueEqual(arena.price(Bound.object(order == filling ? TargetKind.CROSSHAIR_FRONT
                    : TargetKind.CROSSHAIR, stone), order), souls, "At home " + order.id() + " costs"));
        }).thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "_set")
    public static void whatHeBroughtAndSetInTheArenaIsHisAgain(GameTestHelper helper) throws IOException {
        var arena = new Arena(helper);
        var author = arena.author();
        var bag = author.getInventory();
        var chest = set(arena, new ItemStack(Items.CHEST), 2, -3);
        ((Container) arena.realm.getBlockEntity(chest)).setItem(0, new ItemStack(Items.COAL, 5));
        set(arena, new ItemStack(Items.GLASS), 4, -3);
        set(arena, new ItemStack(Items.GRASS_BLOCK), 5, -3);
        var slabs = set(arena, new ItemStack(Items.OAK_SLAB), 2, -1);
        use(arena, new ItemStack(Items.OAK_SLAB), slabs);
        var log = set(arena, new ItemStack(Items.OAK_LOG), 4, -1);
        use(arena, new ItemStack(Items.IRON_AXE), log);
        helper.assertTrue(arena.realm.getBlockState(slabs).getValue(SlabBlock.TYPE) == SlabType.DOUBLE
                && arena.realm.getBlockState(log).is(Blocks.STRIPPED_OAK_LOG), "There stand " + arena.realm.getBlockState(slabs) + " and "
                + arena.realm.getBlockState(log));
        var filled = new ItemStack(Items.SHULKER_BOX);
        filled.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.APPLE, 3))));
        var box = (Container) arena.realm.getBlockEntity(set(arena, filled, 2, 1));
        box.removeItem(0, 1);
        box.setItem(1, new ItemStack(Items.DIAMOND, 2));
        var named = new ItemStack(Items.STONE);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Hers"));
        write(arena, on(arena, set(arena, named.copy(), 4, 1), TargetKind.CROSSHAIR),
                TwohRealmFormsGameTests.into(TargetMode.CROSSHAIR, FormKind.ENTITY, "cow", false));

        var recovery = RealmRecovery.get(arena.server);
        var id = recovery.arenas().stream().filter(open -> open.caster().equals(author.getUUID())).findFirst().orElseThrow().id();
        var registries = arena.realm.registryAccess();
        var kept = recovery.setBlocks(id);
        var read = RealmRecovery.load(recovery.save(new CompoundTag(), registries), registries).setBlocks(id);
        helper.assertTrue(kept.size() == 7 && read.size() == 7 && kept.stream().allMatch(block -> read.stream().anyMatch(other ->
                other.cell().equals(block.cell()) && other.setter().equals(author.getUUID()) && ItemStack.listMatches(other.from(), block.from()))),
                "Of " + kept + " a save keeps " + read);

        var iron = set(arena, new ItemStack(Items.IRON_BLOCK), 2, 3);
        var under = set(arena, new ItemStack(Items.STONE), 3, 2);
        write(arena, on(arena, under, TargetKind.CROSSHAIR), into("gold_block", false));
        var sand = List.of(set(arena, new ItemStack(Items.COBBLESTONE), -2, -1).above(), set(arena, new ItemStack(Items.COBBLESTONE), -2, 1).above());
        sand.forEach(cell -> use(arena, new ItemStack(Items.SAND), cell.below()));
        author.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
        mine(arena, iron);
        mine(arena, under);
        mine(arena, sand.getFirst().below());
        for (int slot = 0; slot < bag.items.size(); slot++) {
            if (slot > 2 && bag.getItem(slot).isEmpty()) bag.setItem(slot, new ItemStack(Items.DIRT, 64));
        }

        Runnable falling = () -> {
            mine(arena, sand.getLast().below());
            arena.realm.getBlockState(sand.getLast()).tick(arena.realm, sand.getLast(), arena.realm.random);
            helper.assertValueEqual(arena.around(FallingBlockEntity.class).size(), 1, "How much sand is in the air");
        };
        Runnable closed = () -> {
            helper.assertTrue(bag.getFreeSlot() < 0 && !atHome(arena).isEmpty(), "He has " + bag.items + ", and there lies " + atHome(arena));
            for (var item : List.of(Items.CHEST, Items.GLASS, Items.GRASS_BLOCK, Items.OAK_LOG, Items.SHULKER_BOX, Items.IRON_BLOCK)) {
                helper.assertValueEqual(hasAtHome(arena, item), 1, "How many " + item + " he has at home");
            }
            for (var item : List.of(Items.OAK_SLAB, Items.STONE, Items.SAND)) {
                helper.assertValueEqual(hasAtHome(arena, item), 2, "How many " + item + " he has at home");
            }
            helper.assertValueEqual(hasAtHome(arena, Items.COAL), 5, "How much coal he has at home");
            for (var item : List.of(Items.GOLD_BLOCK, Items.STRIPPED_OAK_LOG, Items.APPLE, Items.DIAMOND)) {
                helper.assertValueEqual(hasAtHome(arena, item), 0, "How many loose " + item + " he has at home");
            }
            var full = new ItemStack(Items.SHULKER_BOX);
            full.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.APPLE, 2), new ItemStack(Items.DIAMOND, 2))));
            for (var own : List.of(full, named)) {
                helper.assertTrue(Stream.concat(bag.items.stream(), atHome(arena).stream().map(ItemEntity::getItem))
                        .anyMatch(stack -> ItemStack.matches(stack, own)), "He has not got " + own + " with " + own.getComponentsPatch());
            }
        };
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(arena.realm.getBlockState(sand.getFirst().below()).is(Blocks.SAND),
                        "The sand has not come down: " + arena.realm.getBlockState(sand.getFirst()) + ", in the air for "
                                + arena.around(FallingBlockEntity.class).stream().map(airborne -> airborne.time).toList()
                                + " ticks, entities tick there: " + arena.realm.isPositionEntityTicking(sand.getFirst())))
                .thenExecute(() -> arena.closed(falling, closed).thenSucceed());
    }

    @GameTest(template = "empty", batch = BATCH + "_dead")
    public static void whatHeHadSetLiesAtHisEntranceWhenHeDiesInTheArena(GameTestHelper helper) throws IOException {
        var arena = new Arena(helper);
        var author = arena.author();
        set(arena, new ItemStack(Items.GLASS), 2, 0);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(arena.realm.areEntitiesLoaded(author.chunkPosition().toLong()), "The arena is still loading"))
                .thenExecute(() -> {
                    author.setHealth(0);
                    author.die(author.damageSources().genericKill());
                })
                .thenWaitUntil(() -> helper.assertTrue(arena.items().stream().anyMatch(drop -> drop.getItem().is(Items.GLASS)),
                        "At his entrance lies " + arena.items()))
                .thenSucceed();
    }

    /**
     * Written once, for the price that was asked: a tenth of all of it, unless he turned that off.
     *
     * @return what he paid
     */
    private static long write(Arena arena, Bound target, TwohOverwriteOrder order) {
        var asked = asked(arena, target, order);
        long ends = arena.price(target, asked.withPermanent(false));
        long lasts = arena.price(target, asked.withPermanent(true));
        arena.helper.assertTrue(lasts > 0 && ends == (lasts + 9) / 10, order.id() + " costs " + ends + " instead of a tenth of " + lasts);
        long souls = TwohSoulEnergy.get(arena.author());
        arena.write(target, order);
        long paid = souls - TwohSoulEnergy.get(arena.author());
        arena.helper.assertValueEqual(paid, order.permanent() ? lasts : ends, "What he paid for " + order.id());
        return paid;
    }

    /**
     * Written once, for the price that was asked, which is the same whatever he answers.
     *
     * @return what he paid
     */
    private static long unasked(Arena arena, Bound target, TwohOverwriteOrder order) {
        var asked = asked(arena, target, order);
        long price = arena.price(target, asked.withPermanent(false));
        arena.helper.assertValueEqual(arena.price(target, asked.withPermanent(true)), price, "The price of " + order.id() + " that is to last");
        long souls = TwohSoulEnergy.get(arena.author());
        arena.write(target, order);
        arena.helper.assertValueEqual(souls - TwohSoulEnergy.get(arena.author()), price, "What he paid for " + order.id());
        return price;
    }

    /** At home the same costs ten times what he paid in the arena. */
    private static void assertTenth(Arena arena, long paid, Bound target, TwohOverwriteOrder order) {
        long whole = arena.price(target, asked(arena, target, order));
        arena.helper.assertTrue(whole > paid && paid == (whole + 9) / 10, order.id() + " cost " + paid + " instead of a tenth of " + whole);
    }

    /** The order as its price is asked: it names a stack as that is now. */
    private static TwohOverwriteOrder asked(Arena arena, Bound target, TwohOverwriteOrder order) {
        var drop = target.identity() == null ? null : arena.realm.getEntity(target.identity());
        return order.withItemTarget(TwohItemWriteTarget.capture(arena.author(), target.kind(), drop));
    }

    private static TwohOverwriteOrder held(String operation, double magnitude, String option) {
        return new TwohOverwriteOrder(TheWorldOverHeavenAddon.id(operation), TargetMode.HELD_MAIN, magnitude, "", option, false, null);
    }

    private static TwohOverwriteOrder into(String block, boolean lasting) {
        return TwohRealmFormsGameTests.into(TargetMode.CROSSHAIR, FormKind.BLOCK, block, lasting);
    }

    /** A cell of what this body wears or holds, as the page names it. */
    private static Bound cell(Arena arena, LivingEntity body, EquipmentSlot slot) {
        return cell(arena, new Bound(TargetKind.MARK, body.getUUID(), false), Part.WORN, slot.ordinal());
    }

    private static Bound cell(Arena arena, Bound holder, Part part, int slot) {
        var cell = TwohCells.holder(arena.author(), arena.stand(), holder).found().cells().stream()
                .filter(each -> each.ref().part() == part && each.ref().slot() == slot).findFirst().orElseThrow();
        return Bound.cell(new TwohCells.Lock(0, holder, List.of(new TwohCells.Shown(cell.ref(), cell.stack().copy())), false));
    }

    /** A cart that was there before, so far from him. */
    private static Entity cart(Arena arena, int x) {
        var cart = EntityType.MINECART.create(arena.realm);
        cart.setNoGravity(true);
        cart.setPos(arena.author().position().add(x, 0, 0));
        arena.helper.assertTrue(arena.realm.addFreshEntity(cart), "Could not spawn the cart");
        return cart;
    }

    /** It lies so far from him. */
    private static ItemEntity drop(Arena arena, ItemStack stack, int x) {
        var author = arena.author();
        var drop = new ItemEntity(arena.realm, author.getX() + x, author.getY(), author.getZ(), stack, 0, 0, 0);
        drop.setNoGravity(true);
        arena.helper.assertTrue(arena.realm.addFreshEntity(drop), "Could not drop " + stack);
        return drop;
    }

    /** The first cell of a chest beside him, with this in it. */
    private static Bound chest(Arena arena, ItemStack stack) {
        var chest = place(arena, 2, -2);
        arena.realm.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
        ((Container) arena.realm.getBlockEntity(chest)).setItem(0, stack);
        return cell(arena, on(arena, chest, TargetKind.CROSSHAIR), Part.STORE, 0);
    }

    /** Stone at his feet's height, so far from him. */
    private static BlockPos place(Arena arena, int x, int z) {
        var cell = arena.author().blockPosition().offset(x, 0, z);
        arena.realm.setBlockAndUpdate(cell, Blocks.STONE.defaultBlockState());
        return cell;
    }

    /** He sets one of these by hand on the ground so far from him. */
    private static BlockPos set(Arena arena, ItemStack stack, int x, int z) {
        var cell = arena.author().blockPosition().offset(x, 0, z);
        var item = stack.getItem();
        use(arena, stack, cell.below());
        arena.helper.assertTrue(arena.realm.getBlockState(cell).is(Block.byItem(item)) && arena.author().getMainHandItem().isEmpty(),
                "Of the " + item + " there stands " + arena.realm.getBlockState(cell));
        return cell;
    }

    /** With this in his hand he clicks the top of a block. */
    private static void use(Arena arena, ItemStack stack, BlockPos cell) {
        var author = arena.author();
        author.setItemInHand(InteractionHand.MAIN_HAND, stack);
        author.gameMode.useItemOn(author, arena.realm, stack, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(cell).add(0, 0.5, 0), Direction.UP, cell, false));
    }

    /** By hand on the west side of a stone beside him. */
    private static void hang(Arena arena, Item item, int z) {
        var author = arena.author();
        var wall = place(arena, 2, z);
        author.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
        author.gameMode.useItemOn(author, arena.realm, author.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(wall).add(-0.5, 0, 0), Direction.WEST, wall, false));
    }

    private static Bound on(Arena arena, BlockPos cell, TargetKind kind) {
        return Bound.object(kind, OverwriteTargetLock.on(arena.realm, cell, Direction.UP, arena.stand()));
    }

    /** Makes one of these above a stone and picks it up. */
    private static void outOfNothing(Arena arena, String item, boolean lasting) {
        write(arena, on(arena, place(arena, -2, 0), TargetKind.CROSSHAIR_FRONT),
                TwohRealmFormsGameTests.into(TargetMode.CROSSHAIR_FRONT, FormKind.ITEM, item, lasting));
        pickUp(arena, arena.around(ItemEntity.class).getFirst());
    }

    /** One of these out of his bag. */
    private static ItemStack taken(Arena arena, Item item) {
        return arena.author().getInventory().items.stream().filter(stack -> stack.is(item)).findFirst().orElseThrow().split(1);
    }

    /** He lays these into the grid from its first cell on and takes all that comes of them with one click. */
    private static void craft(Arena arena, AbstractContainerMenu menu, ItemStack... parts) {
        for (int cell = 0; cell < parts.length; cell++) menu.getSlot(1 + cell).set(parts[cell]);
        menu.clicked(0, 0, ClickType.QUICK_MOVE, arena.author());
    }

    /** At this station beside him he lays these into the slots from the first one on. */
    private static AbstractContainerMenu station(Arena arena, Block block, ItemStack... parts) {
        var cell = place(arena, 2, 2).above();
        arena.realm.setBlockAndUpdate(cell, block.defaultBlockState());
        var menu = open(arena, cell);
        for (int slot = 0; slot < parts.length; slot++) menu.getSlot(slot).set(parts[slot]);
        return menu;
    }

    private static AbstractContainerMenu open(Arena arena, BlockPos cell) {
        var author = arena.author();
        author.gameMode.useItemOn(author, arena.realm, author.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(cell), Direction.UP, cell, false));
        arena.helper.assertTrue(author.containerMenu != author.inventoryMenu, "He could not open the " + arena.realm.getBlockState(cell));
        return author.containerMenu;
    }

    private static void shiftClick(Arena arena, AbstractContainerMenu menu, int slot) {
        menu.clicked(slot, 0, ClickType.QUICK_MOVE, arena.author());
    }

    private static void pickUp(Arena arena, ItemEntity drop) {
        drop.setNoPickUpDelay();
        drop.playerTouch(arena.author());
        arena.helper.assertTrue(drop.isRemoved(), "He has not picked up the " + drop.getItem());
    }

    private static void mine(Arena arena, BlockPos cell) {
        arena.helper.assertTrue(arena.author().gameMode.destroyBlock(cell) && arena.realm.isEmptyBlock(cell),
                "He could not mine " + arena.realm.getBlockState(cell));
    }

    private static List<ItemStack> lying(Arena arena) {
        return arena.around(ItemEntity.class).stream().map(ItemEntity::getItem).toList();
    }

    private static void clear(Arena arena) {
        arena.around(ItemEntity.class).forEach(Entity::discard);
        arena.around(ExperienceOrb.class).forEach(Entity::discard);
    }

    private static List<ItemEntity> atHome(Arena arena) {
        return arena.level.getEntitiesOfClass(ItemEntity.class, new AABB(arena.author().blockPosition()).inflate(6), Entity::isAlive);
    }

    /** In his bag and on the ground around him. */
    private static int hasAtHome(Arena arena, Item item) {
        return arena.author().getInventory().countItem(item)
                + atHome(arena).stream().map(ItemEntity::getItem).filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
    }
}
