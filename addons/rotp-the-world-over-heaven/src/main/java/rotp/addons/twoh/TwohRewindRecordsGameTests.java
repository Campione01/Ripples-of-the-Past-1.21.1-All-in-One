package rotp.addons.twoh;

import static rotp.addons.twoh.TwohAuthorScene.OTHER;
import static rotp.addons.twoh.TwohAuthorScene.TARGET;
import static rotp.addons.twoh.TwohAuthorScene.form;
import static rotp.addons.twoh.TwohAuthorScene.order;

import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.net.OverwriteWire.FormKind;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.DisplacedPlayers;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.conversion.ConversionService.RecordView;
import rotp.addons.twoh.overwrite.revive.ReviveRecords;
import rotp.addons.twoh.overwrite.revive.ReviveService;
import rotp.addons.twoh.overwrite.stand.StandOverwrites;
import rotp.core.api.entity.PlayerVessels;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.RewindTransaction;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.customobjects.entity_projectile.KnifeEntity;
import rotp.core.init.ModItems;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;

/** Bites the Dust, and any other rewind of the world, neither loses nor doubles what was overwritten since its mark. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohRewindRecordsGameTests {
    /** A rewind takes the whole server back, so no other test may run beside one. */
    private static final String BATCH = "twoh_rewind_records_";
    private static final RewindRequest LOOP = RewindRequest.EVERYTHING.respectingTimeImmunities();

    private TwohRewindRecordsGameTests() {}

    @GameTest(template = "empty", batch = BATCH + "erased", timeoutTicks = 200)
    public static void aCreatureErasedAfterTheMarkCanStillBeBroughtBack(GameTestHelper helper) {
        var scene = new Scene(helper);
        var cow = scene.cow(TARGET);
        scene.rewound(LOOP, () -> scene.write(cow, order("erase")))
                .thenExecute(() -> {
                    helper.assertTrue(scene.loaded(cow.getUUID()) == null, "The rewind must not take the erasure back");
                    helper.assertValueEqual(DisplacedPlayers.rows(scene.author()).size(), 1, "Erased beings on their author's list");
                    scene.undoErasure();
                    scene.assertBack(cow);
                    helper.assertTrue(DisplacedPlayers.rows(scene.author()).isEmpty(), "Undoing the erasure must end it");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "unerased", timeoutTicks = 200)
    public static void aCreatureBroughtBackAfterTheMarkIsNoLongerErased(GameTestHelper helper) {
        var scene = new Scene(helper);
        var cow = scene.cow(TARGET);
        scene.write(cow, order("erase"));
        scene.rewound(LOOP, scene::undoErasure)
                .thenExecute(() -> {
                    scene.assertBack(cow);
                    helper.assertTrue(DisplacedPlayers.rows(scene.author()).isEmpty(),
                            "A creature that is back must not stand on the list as erased, it could be brought back twice");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "form", timeoutTicks = 200)
    public static void aCreatureChangedAfterTheMarkCanStillBeBroughtBack(GameTestHelper helper) {
        var scene = new Scene(helper);
        var made = scene.cow(TARGET);
        var turned = scene.cow(OTHER);
        scene.rewound(LOOP, () -> {
                    scene.write(made, form(FormKind.ITEM, ResourceLocation.withDefaultNamespace("stick")));
                    scene.write(turned, form(FormKind.ENTITY, EntityType.getKey(EntityType.PIG)));
                })
                .thenExecute(() -> {
                    var item = scene.form(made.getUUID());
                    var pig = scene.form(turned.getUUID());
                    helper.assertTrue(item != null && scene.loaded(item.site().entity()) != null && scene.loaded(made.getUUID()) == null,
                            "The creature must stay the item it became, and on its author's list: " + item);
                    helper.assertTrue(pig != null && scene.loaded(pig.site().entity()) != null && scene.loaded(turned.getUUID()) == null,
                            "The creature must stay the pig it became, and on its author's list: " + pig);
                    scene.undoThing();
                    scene.undoBody(pig);
                    scene.assertBack(made);
                    scene.assertBack(turned);
                    helper.assertTrue(scene.loaded(item.site().entity()) == null && scene.loaded(pig.site().entity()) == null
                                    && ConversionService.recordsFor(scene.author()).isEmpty(),
                            "Undoing the forms must use them up");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "unform", timeoutTicks = 200)
    public static void aFormUndoneAfterTheMarkIsNotMadeAgain(GameTestHelper helper) {
        var scene = new Scene(helper);
        var made = scene.cow(TARGET);
        var turned = scene.cow(OTHER);
        scene.write(made, form(FormKind.ENTITY, EntityType.getKey(EntityType.BOAT)));
        scene.write(turned, form(FormKind.ENTITY, EntityType.getKey(EntityType.PIG)));
        var boat = scene.form(made.getUUID());
        var pig = scene.form(turned.getUUID());
        scene.rewound(LOOP, () -> {
                    scene.undoThing();
                    scene.undoBody(pig);
                })
                .thenExecute(() -> {
                    scene.assertBack(made);
                    scene.assertBack(turned);
                    helper.assertTrue(scene.loaded(boat.site().entity()) == null && scene.loaded(pig.site().entity()) == null,
                            "The creatures are back, so the boat and the pig they were must not come back beside them");
                    helper.assertTrue(ConversionService.recordsFor(scene.author()).isEmpty(),
                            "The undone forms must not return to the list: " + ConversionService.recordsFor(scene.author()));
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "blockform", timeoutTicks = 200)
    public static void aBlockSomebodyWasIsNotMadeAgain(GameTestHelper helper) {
        var scene = new Scene(helper);
        var cow = scene.cow(TARGET);
        var later = scene.cow(OTHER);
        var untouched = scene.cow(new BlockPos(2, 2, 5));
        TwohOwnedItems.add(scene.author(), Items.GOLD_BLOCK);
        TwohOwnedItems.add(scene.author(), Items.OAK_DOOR);
        var gold = form(FormKind.BLOCK, ResourceLocation.withDefaultNamespace("gold_block"));
        scene.write(cow, gold);
        scene.write(untouched, form(FormKind.BLOCK, ResourceLocation.withDefaultNamespace("oak_door")));
        var undone = BlockPos.containing(scene.form(cow.getUUID()).site().position());
        var door = BlockPos.containing(scene.form(untouched.getUUID()).site().position());
        scene.rewound(LOOP, () -> {
                    scene.undoThing();
                    scene.write(later, gold);
                })
                .thenExecute(() -> {
                    scene.assertBack(cow);
                    helper.assertTrue(!scene.level.getBlockState(undone).is(Blocks.GOLD_BLOCK),
                            "The creature is back, so the block it was must not come back beside it");
                    var kept = scene.form(later.getUUID());
                    helper.assertTrue(kept != null && scene.level.getBlockState(BlockPos.containing(kept.site().position())).is(Blocks.GOLD_BLOCK)
                                    && ConversionService.recordsFor(scene.author()).size() == 2,
                            "The creature that became a block after the mark must stay it, and on the list: " + kept);
                    helper.assertTrue(scene.level.getBlockState(door).is(Blocks.OAK_DOOR), "The door that was there at the mark is lost");
                    scene.undoThing();
                    scene.undoThing();
                    scene.assertBack(later);
                    scene.assertBack(untouched);
                    helper.assertTrue(scene.level.getBlockState(door).isAir() && scene.level.getBlockState(door.above()).isAir(),
                            "The door that was there at the mark must go whole with its undo");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "reshaped", timeoutTicks = 200)
    public static void aThingReshapedAfterTheMarkIsNotThereTwice(GameTestHelper helper) {
        var scene = new Scene(helper);
        var reshaped = scene.cow(TARGET);
        var steppedBack = scene.cow(OTHER);
        TwohOwnedItems.add(scene.author(), Items.GOLD_BLOCK);
        var gold = form(FormKind.BLOCK, ResourceLocation.withDefaultNamespace("gold_block"));
        var stick = form(FormKind.ITEM, ResourceLocation.withDefaultNamespace("stick"));
        scene.write(reshaped, gold);
        scene.write(steppedBack, gold);
        scene.overwriteThing(steppedBack, stick);
        var goldAtTheMark = BlockPos.containing(scene.form(reshaped.getUUID()).site().position());
        var stickAtTheMark = scene.form(steppedBack.getUUID());
        scene.rewound(LOOP, () -> {
                    scene.overwriteThing(reshaped, stick);
                    helper.assertTrue(ConversionService.restore(scene.author(), stickAtTheMark.id(), () -> true).success(),
                            "The stick did not become the gold block again");
                })
                .thenExecute(() -> {
                    var isStick = scene.form(reshaped.getUUID());
                    helper.assertTrue(scene.level.isEmptyBlock(goldAtTheMark) && scene.loaded(isStick.site().entity()) instanceof ItemEntity drop
                            && drop.getItem().is(Items.STICK), "What became a stick after the mark must be that alone: " + isStick);
                    var isGold = scene.form(steppedBack.getUUID());
                    helper.assertTrue(scene.loaded(stickAtTheMark.site().entity()) == null
                                    && scene.level.getBlockState(BlockPos.containing(isGold.site().position())).is(Blocks.GOLD_BLOCK),
                            "What became the gold block again after the mark must be that alone: " + isGold);
                    var backToGold = ConversionService.restore(scene.author(), isStick.id(), () -> true);
                    for (UUID last : List.of(backToGold.recordId(), isGold.id())) ConversionService.restore(scene.author(), last, () -> true);
                    scene.assertBack(reshaped);
                    scene.assertBack(steppedBack);
                    helper.assertTrue(ConversionService.recordsFor(scene.author()).isEmpty(), "Undoing every step must end the forms");
                })
                .thenSucceed();
    }

    /** The undo laid it down, and the rewind takes away what lies there since the mark. */
    @GameTest(template = "empty", batch = BATCH + "contents", timeoutTicks = 200)
    public static void whatWasInAThingUndoneAfterTheMarkIsNotLost(GameTestHelper helper) {
        var scene = new Scene(helper);
        var chest = scene.cow(TARGET);
        var pig = scene.cow(OTHER);
        var box = scene.cow(new BlockPos(2, 2, 5));
        TwohOwnedItems.add(scene.author(), Items.CHEST);
        TwohOwnedItems.add(scene.author(), Items.SHULKER_BOX);
        scene.write(chest, form(FormKind.BLOCK, ResourceLocation.withDefaultNamespace("chest")));
        scene.write(pig, form(FormKind.ENTITY, EntityType.getKey(EntityType.PIG)));
        scene.write(box, form(FormKind.ITEM, ResourceLocation.withDefaultNamespace("shulker_box")));
        var place = BlockPos.containing(scene.form(chest.getUUID()).site().position());
        var body = scene.form(pig.getUUID());
        var item = scene.form(box.getUUID()).site().entity();
        ((Container) scene.level.getBlockEntity(place)).setItem(0, new ItemStack(Items.DIAMOND, 3));
        ((Pig) scene.loaded(body.site().entity())).equipSaddle(new ItemStack(Items.SADDLE), null);
        ((ItemEntity) scene.loaded(item)).getItem().set(DataComponents.CONTAINER,
                ItemContainerContents.fromItems(List.of(new ItemStack(Items.EMERALD, 4))));
        scene.rewound(LOOP, () -> {
                    ((Container) scene.level.getBlockEntity(place)).setItem(1, new ItemStack(Items.DIAMOND, 2));
                    scene.undoThing();
                    scene.undoThing();
                    scene.undoBody(body);
                    helper.assertValueEqual(scene.lying(Items.DIAMOND), 5, "Diamonds the undo laid down");
                })
                .thenExecute(() -> {
                    for (Cow creature : List.of(chest, pig, box)) scene.assertBack(creature);
                    helper.assertTrue(!scene.level.getBlockState(place).is(Blocks.CHEST), "The creature is back, so the chest it was may not be");
                    helper.assertTrue(scene.loaded(body.site().entity()) == null, "The creature is back, so the pig it was may not be");
                    helper.assertTrue(scene.loaded(item) == null, "The creature is back, so the shulker box it was may not be");
                    helper.assertTrue(ConversionService.recordsFor(scene.author()).isEmpty(), "No creature may still be on the list as a thing");
                    helper.assertValueEqual(scene.lying(Items.DIAMOND), 3, "Diamonds that were in the chest at the mark");
                    helper.assertValueEqual(scene.lying(Items.SADDLE), 1, "Saddles the pig wore at the mark");
                    helper.assertValueEqual(scene.lying(Items.EMERALD), 4, "Emeralds that were in the shulker box at the mark");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "sameplace", timeoutTicks = 200)
    public static void aChestMadeWhereAnUndoneOneStoodStays(GameTestHelper helper) {
        var scene = new Scene(helper);
        var first = scene.cow(TARGET);
        var second = scene.cow(OTHER);
        var chest = form(FormKind.BLOCK, ResourceLocation.withDefaultNamespace("chest"));
        TwohOwnedItems.add(scene.author(), Items.CHEST);
        scene.write(first, chest);
        var place = BlockPos.containing(scene.form(first.getUUID()).site().position());
        scene.rewound(LOOP, () -> {
                    scene.undoThing();
                    scene.write((LivingEntity) scene.loaded(first.getUUID()), form(FormKind.ITEM, ResourceLocation.withDefaultNamespace("stick")));
                    second.setPos(Vec3.atBottomCenterOf(place));
                    scene.write(second, chest);
                    helper.assertValueEqual(BlockPos.containing(scene.form(second.getUUID()).site().position()), place, "Place of the second chest");
                })
                .thenExecute(() -> {
                    helper.assertTrue(scene.level.getBlockState(place).is(Blocks.CHEST) && scene.form(second.getUUID()) != null,
                            "The chest belongs to the second creature now, so it must not go with the first one's");
                    scene.undoThing();
                    scene.undoThing();
                    scene.assertBack(first);
                    scene.assertBack(second);
                    helper.assertTrue(!scene.level.getBlockState(place).is(Blocks.CHEST), "Both creatures are back, so no chest may be left");
                })
                .thenSucceed();
    }

    /** What the world did to a thing goes back with the world, and the being in it with the thing. */
    @GameTest(template = "empty", batch = BATCH + "burnt", timeoutTicks = 200)
    public static void aThingTheWorldDestroyedAfterTheMarkIsBackWithItsBeing(GameTestHelper helper) {
        var scene = new Scene(helper);
        var cow = scene.cow(TARGET);
        var victim = scene.victim(OTHER);
        var stick = form(FormKind.ITEM, ResourceLocation.withDefaultNamespace("stick"));
        scene.write(cow, stick);
        scene.write(victim.player(), stick);
        var things = List.of(scene.form(cow.getUUID()).site().entity(), scene.form(victim.id()).site().entity());
        scene.rewound(LOOP, () -> {
                    for (UUID thing : things) scene.loaded(thing).hurt(scene.level.damageSources().lava(), 100);
                    helper.assertTrue(victim.player().isDeadOrDying(), "Burning the thing must kill the player in it");
                })
                .thenExecute(() -> {
                    helper.assertTrue(scene.loaded(things.getFirst()) != null && scene.loaded(things.getLast()) != null,
                            "The rewind must bring the burnt things back");
                    for (int tick = 0; tick < 5; tick++) victim.tick();
                    helper.assertTrue(victim.player().isAlive() && victim.player().isSpectator() && PlayerVessels.isBound(victim.player()),
                            "The player must be in his thing again");
                    var before = scene.form(cow.getUUID());
                    helper.assertTrue(before != null && before.active() && scene.form(victim.id()).active(), "Both forms must go on");
                    scene.undoThing();
                    scene.undoThing();
                    scene.assertBack(cow);
                    scene.assertFree(victim);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "erasedplayer", timeoutTicks = 200)
    public static void aPlayerErasedAfterTheMarkIsNotStranded(GameTestHelper helper) {
        var scene = new Scene(helper);
        var victim = scene.victim(TARGET);
        scene.rewound(LOOP, () -> scene.write(victim.player(), order("erase")))
                .thenExecute(() -> {
                    victim.tick();
                    helper.assertTrue(victim.player().isSpectator(), "The rewind must not take the erasure back");
                    helper.assertValueEqual(DisplacedPlayers.rows(scene.author()).size(), 1, "Erased beings on their author's list");
                    scene.undoErasure();
                    scene.assertFree(victim);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "unerasedplayer", timeoutTicks = 200)
    public static void aPlayerBroughtBackAfterTheMarkStaysFree(GameTestHelper helper) {
        var scene = new Scene(helper);
        var victim = scene.victim(TARGET);
        scene.write(victim.player(), order("erase"));
        scene.rewound(LOOP, scene::undoErasure)
                .thenExecute(() -> {
                    helper.assertTrue(DisplacedPlayers.rows(scene.author()).isEmpty(), "A player who is back must not stand on the list as erased");
                    scene.assertFree(victim);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "boundplayer", timeoutTicks = 200)
    public static void aPlayerChangedAfterTheMarkIsNotStranded(GameTestHelper helper) {
        var scene = new Scene(helper);
        var victim = scene.victim(TARGET);
        scene.rewound(LOOP, () -> scene.write(victim.player(), form(FormKind.ITEM, ResourceLocation.withDefaultNamespace("stick"))))
                .thenExecute(() -> {
                    victim.tick();
                    var form = scene.form(victim.id());
                    helper.assertTrue(form != null && form.active() && scene.loaded(form.site().entity()) != null
                                    && PlayerVessels.isBound(victim.player()) && victim.player().isSpectator(),
                            "The player must stay in the thing he became, and on its author's list: " + form);
                    scene.undoThing();
                    helper.assertTrue(scene.loaded(form.site().entity()) == null, "The undone thing must be used up");
                    scene.assertFree(victim);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "unboundplayer", timeoutTicks = 200)
    public static void aPlayerFreedAfterTheMarkStaysFree(GameTestHelper helper) {
        var scene = new Scene(helper);
        var victim = scene.victim(TARGET);
        scene.write(victim.player(), form(FormKind.ITEM, ResourceLocation.withDefaultNamespace("stick")));
        var thing = scene.form(victim.id()).site().entity();
        scene.rewound(LOOP, scene::undoThing)
                .thenExecute(() -> {
                    helper.assertTrue(scene.loaded(thing) == null && ConversionService.recordsFor(scene.author()).isEmpty(),
                            "The player is back, so neither the thing he was nor its record may return");
                    scene.assertFree(victim);
                })
                .thenSucceed();
    }

    /** Nobody asks for such a rewind today. Whoever does later must not leave spectators behind. */
    @GameTest(template = "empty", batch = BATCH + "everybody", timeoutTicks = 200)
    public static void aRewindThatSparesNobodyStrandsNobody(GameTestHelper helper) {
        var scene = new Scene(helper);
        var erased = scene.victim(TARGET);
        var changed = scene.victim(OTHER);
        scene.rewound(RewindRequest.EVERYTHING, () -> {
                    scene.write(erased.player(), order("erase"));
                    scene.write(changed.player(), form(FormKind.ITEM, ResourceLocation.withDefaultNamespace("stick")));
                })
                .thenExecute(() -> {
                    helper.assertTrue(ConversionService.recordsFor(scene.author()).isEmpty(), "The rewind took the thing back, so its record ends");
                    scene.assertFree(changed);
                    helper.assertValueEqual(DisplacedPlayers.rows(scene.author()).size(), 1, "Erased beings on their author's list");
                    scene.undoErasure();
                    scene.assertFree(erased);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "stand", timeoutTicks = 200)
    public static void aStandErasedAfterTheMarkCanStillBeGivenBack(GameTestHelper helper) {
        var scene = new Scene(helper);
        var victim = scene.victim(TARGET);
        scene.giveStand(victim.player());
        scene.rewound(LOOP, () -> scene.eraseStand(victim.player())).thenExecute(() -> scene.assertStandComesBack(victim)).thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "standleft", timeoutTicks = 200)
    public static void theErasedStandOfAPlayerTheRewindLeavesOutIsNotLost(GameTestHelper helper) {
        var scene = new Scene(helper);
        var victim = scene.victim(TARGET);
        scene.giveStand(victim.player());
        scene.rewound(LOOP.leaving(victim.id()), () -> scene.eraseStand(victim.player()))
                .thenExecute(() -> scene.assertStandComesBack(victim)).thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "standback", timeoutTicks = 200)
    public static void aStandGivenBackAfterTheMarkIsNotErasedAgain(GameTestHelper helper) {
        var scene = new Scene(helper);
        var victim = scene.victim(TARGET);
        scene.giveStand(victim.player());
        scene.eraseStand(victim.player());
        scene.rewound(LOOP, () -> helper.assertTrue(StandOverwrites.restore(scene.author(),
                        StandOverwrites.records(victim.player()).getFirst().id()), "Could not give the Stand back"))
                .thenExecute(() -> helper.assertTrue(StandPower.get(victim.player()).hasPower()
                                && StandOverwrites.records(victim.player()).isEmpty()
                                && StandOverwrites.authored(scene.author()).isEmpty(),
                        "The Stand is back, so it must not count as erased"))
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "states", timeoutTicks = 200)
    public static void aLastingWriteAfterTheMarkStaysOnItsAuthorsList(GameTestHelper helper) {
        var scene = new Scene(helper);
        var written = scene.cow(TARGET);
        var undone = scene.cow(OTHER);
        var health = new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("attr/max_health"), TargetMode.CROSSHAIR, 50, "", "", false, null);
        scene.write(undone, health);
        scene.rewound(LOOP, () -> {
                    scene.write(undone, restore(OverwriteStates.records(undone).getFirst().id()));
                    scene.write(written, health);
                })
                .thenExecute(() -> {
                    var kept = OverwriteStates.records(scene.loaded(written.getUUID()));
                    helper.assertTrue(kept.size() == 1 && OverwriteStates.records(scene.loaded(undone.getUUID())).isEmpty(),
                            "The rewind must leave both creatures as they were written: " + kept);
                    helper.assertValueEqual(OverwriteStates.authored(scene.author()).stream().map(row -> row.id()).toList(),
                            List.of(kept.getFirst().id()), "Writes on their author's list");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "attribute", timeoutTicks = 200)
    public static void whatIsWrittenOnAPlayersSpeedStillHoldsAfterTheRewind(GameTestHelper helper) {
        var scene = new Scene(helper);
        var victim = scene.victim(TARGET);
        var before = victim.player();
        double plain = before.getAttributeValue(Attributes.MOVEMENT_SPEED);
        scene.write(before, order("attr/movement_speed", 40));
        double written = before.getAttributeValue(Attributes.MOVEMENT_SPEED);
        helper.assertTrue(written > plain * 1.3, "The write did nothing: " + written + " after " + plain);
        scene.rewound(LOOP, () -> before.giveExperienceLevels(5))
                .thenExecute(() -> {
                    var player = victim.player();
                    helper.assertTrue(player != before && player.experienceLevel == 0, "The player has no new body");
                    var records = OverwriteStates.records(player);
                    helper.assertValueEqual(records.size(), 1, "Writes on the player");
                    helper.assertTrue(Math.abs(player.getAttributeValue(Attributes.MOVEMENT_SPEED) - written) < 1.0E-6,
                            "The record is there but his speed is " + player.getAttributeValue(Attributes.MOVEMENT_SPEED)
                                    + " instead of " + written);
                    helper.assertTrue(OverwriteStates.restore(player, records.getFirst().id())
                                    && Math.abs(player.getAttributeValue(Attributes.MOVEMENT_SPEED) - plain) < 1.0E-6,
                            "Undone, the write leaves him at " + player.getAttributeValue(Attributes.MOVEMENT_SPEED));
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "stasis", timeoutTicks = 200)
    public static void aProjectileHeldAfterTheMarkStaysHeld(GameTestHelper helper) {
        var scene = new Scene(helper);
        var held = scene.arrow(TARGET);
        var released = scene.arrow(OTHER);
        scene.hold(released);
        scene.rewound(LOOP, () -> {
                    helper.assertTrue(TwohProjectileStasis.restore(released, TwohProjectileStasis.state(released).id()), "Could not let the arrow go");
                    scene.hold(held);
                })
                .thenExecute(() -> {
                    helper.assertTrue(scene.loaded(held.getUUID()) instanceof Arrow arrow && TwohProjectileStasis.state(arrow) != null,
                            "The rewind must not take the hold on the arrow back");
                    helper.assertTrue(scene.loaded(released.getUUID()) instanceof Arrow arrow && TwohProjectileStasis.state(arrow) == null,
                            "The released arrow must not be held again");
                    helper.assertValueEqual(TwohProjectileStasis.authored(scene.author()).stream().map(row -> row.target()).toList(),
                            List.of(held.getUUID()), "Held projectiles on their author's list");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "blocks", timeoutTicks = 200)
    public static void aBlockHardenedAfterTheMarkStaysHard(GameTestHelper helper) {
        var scene = new Scene(helper);
        var hard = scene.block(TARGET);
        var soft = scene.block(OTHER);
        scene.harden(soft);
        scene.rewound(LOOP, () -> {
                    helper.assertTrue(BlockOverwrites.restore(scene.author(), soft, scene.hardened().getFirst().id()), "Could not undo the hardening");
                    scene.harden(hard);
                })
                .thenExecute(() -> {
                    helper.assertTrue(BlockOverwrites.unbreakable(scene.level, hard), "The rewind must not take the hardening back");
                    helper.assertTrue(!BlockOverwrites.unbreakable(scene.level, soft), "The undone hardening must not return");
                    helper.assertValueEqual(scene.hardened().stream().map(BlockOverwrites.ListedWrite::position).toList(), List.of(hard),
                            "Hardened blocks on their author's list");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "looks", timeoutTicks = 200)
    public static void aBlockGivenALookAfterTheMarkKeepsIt(GameTestHelper helper) {
        var scene = new Scene(helper);
        var given = scene.block(TARGET);
        var takenBack = scene.block(OTHER);
        scene.look(takenBack);
        scene.rewound(LOOP, () -> {
                    helper.assertTrue(BlockOverwrites.restore(scene.author(), takenBack, scene.hardened().getFirst().id()), "Could not take the look back");
                    scene.look(given);
                })
                .thenExecute(() -> {
                    helper.assertTrue(TwohBlockLooksGameTests.shown(scene.level.getChunkAt(given), given) == Blocks.GLASS.defaultBlockState(),
                            "The rewind must not take the look back");
                    helper.assertTrue(TwohBlockLooksGameTests.shown(scene.level.getChunkAt(takenBack), takenBack) == null,
                            "The look that was taken back must not return");
                    helper.assertValueEqual(scene.hardened().stream().map(BlockOverwrites.ListedWrite::position).toList(), List.of(given),
                            "Looks on their author's list");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "revived", timeoutTicks = 200)
    public static void aCreatureRevivedAfterTheMarkCannotBeRevivedAgain(GameTestHelper helper) {
        var scene = new Scene(helper);
        var cow = scene.cow(TARGET);
        helper.assertTrue(OverwriteMarks.contact(scene.author(), cow)
                && ReviveService.registerRevive(scene.author(), cow) == ReviveService.Check.OK, "Could not register the creature");
        cow.kill();
        cow.discard();
        scene.rewound(LOOP, () -> {
                    var dead = scene.dead().getFirst();
                    var revive = new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("revive"), TargetMode.LATEST_DEAD, 0, "", "", false, null);
                    scene.write(new TwohOverwriteRuntime.Bound(TargetKind.DEAD, dead.id(), false), revive);
                    scene.assertBack(cow);
                })
                .thenExecute(() -> {
                    scene.assertBack(cow);
                    helper.assertTrue(scene.dead().isEmpty(), "The creature lives, so it must not stand among the dead: " + scene.dead());
                    helper.assertTrue(ReviveRecords.get(scene.server).isBack(cow.getUUID()), "It must still count as brought back");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "marks", timeoutTicks = 200)
    public static void whatAWriterMarkedBeforeHeLeftIsStillMarkedWhenHeComesBack(GameTestHelper helper) {
        var scene = new Scene(helper);
        var cow = scene.cow(TARGET);
        scene.rewound(LOOP, () -> {
                    helper.assertTrue(OverwriteMarks.contact(scene.author(), cow), "Could not mark the creature");
                    scene.owner.logout();
                })
                .thenExecute(() -> helper.assertValueEqual(
                        OverwriteMarks.marks(scene.owner.login()).stream().map(OverwriteMarks.Mark::targetId).toList(),
                        List.of(cow.getUUID()), "What he has marked"))
                .thenSucceed();
    }

    /** Nobody else's time reaches a user of this Stand, whether they are there or not, nor the knife they have thrown. */
    @GameTest(template = "empty", batch = BATCH + "users", timeoutTicks = 200)
    public static void aUserWhoHasLeftAndAKnifeInTheAirStayAsTheyAre(GameTestHelper helper) {
        var scene = new Scene(helper);
        var away = scene.victim(OTHER);
        PowerClass.STAND.attachGet(away.player()).setStand(TheWorldOverHeavenAddon.TWOH.get());
        var knife = new KnifeEntity(scene.level, scene.author(), new ItemStack(ModItems.KNIFE.get()));
        knife.setPos(helper.absoluteVec(Vec3.atCenterOf(TARGET)));
        knife.setNoGravity(true);
        scene.onEnd(knife::discard);
        scene.rewound(LOOP, () -> {
                    helper.assertTrue(scene.level.addFreshEntity(knife), "Nobody has thrown a knife");
                    away.player().getInventory().add(new ItemStack(Items.EMERALD));
                    away.logout();
                })
                .thenExecute(() -> {
                    helper.assertTrue(scene.loaded(knife.getUUID()) == knife, "The knife is gone");
                    helper.assertValueEqual(away.login().getInventory().countItem(Items.EMERALD), 1, "What they had come by before they left");
                })
                .thenSucceed();
    }

    private static TwohOverwriteOrder restore(@Nullable UUID record) {
        return new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("restore_truth"), TargetMode.CROSSHAIR, 0, "", "", false, record);
    }

    /** Beside what the author writes on stands one creature nobody writes on: it shows the rewind. */
    private static final class Scene extends TwohAuthorScene {
        private static final float AT_THE_MARK = 4;
        private static final float LATER = 9;

        private final Cow control;
        private @Nullable WholeWorldSession history;
        private @Nullable RewindTransaction rewind;

        Scene(GameTestHelper helper) {
            super(helper);
            control = cow(new BlockPos(6, 2, 6));
            control.setHealth(AT_THE_MARK);
        }

        /** Gives this block the picture of glass, as its author does it. */
        void look(BlockPos block) {
            TwohBlockUndoGameTests.faceBlock(helper, author(), block);
            press(page(), new TargetRef(TargetKind.CROSSHAIR, -1), TwohBlockLooksGameTests.look(Blocks.GLASS, "", 0));
        }

        int lying(Item kind) {
            return items().stream().map(ItemEntity::getItem).filter(stack -> stack.is(kind)).mapToInt(ItemStack::getCount).sum();
        }

        /** The mark, then what happens after it, then the rewind. */
        GameTestSequence rewound(RewindRequest request, Runnable afterwards) {
            return helper.startSequence()
                    .thenIdle(2)
                    .thenExecute(() -> {
                        var opened = WorldHistory.openWholeWorld(server,
                                WholeWorldRequest.of(TheWorldOverHeavenAddon.id("gametest_rewind_records"), null));
                        helper.assertTrue(opened.opened(), "The world's history did not open: " + opened.refusal());
                        history = opened.session();
                    })
                    .thenIdle(2)
                    .thenExecute(() -> {
                        helper.assertTrue(history.state() == HistorySession.State.OPEN && level.getGameTime() > history.markGameTime(),
                                "The mark must lie before what follows");
                        control.setHealth(LATER);
                        afterwards.run();
                    })
                    .thenIdle(2)
                    .thenExecute(() -> helper.assertTrue(WorldHistory.runAtSafePoint(server, () -> {
                        rewind = history.prepareRewind(request);
                        rewind.run();
                    }), "The rewind was not taken"))
                    .thenIdle(2)
                    .thenExecute(() -> {
                        helper.assertTrue(rewind != null && rewind.committed(),
                                "The rewind did not happen: " + (rewind == null ? "never ran" : rewind.status() + " " + rewind.refusal()));
                        helper.assertTrue(loaded(control.getUUID()) instanceof Cow cow && cow.getHealth() == AT_THE_MARK,
                                "The rewind must take back what nobody wrote");
                    });
        }

        /** Each of these uses the first such row of his page, as its author does it. */
        void undoErasure() {
            var page = page();
            var row = page.marks().stream().filter(mark -> mark.kind().equals("ERASED")).findFirst().orElse(null);
            helper.assertTrue(row != null, "The page does not show the erased being");
            int before = DisplacedPlayers.rows(author()).size();
            press(page, new TargetRef(TargetKind.MARK, row.row()), restore(null));
            helper.assertValueEqual(DisplacedPlayers.rows(author()).size(), before - 1, "Erased beings left after the undo");
        }

        void undoThing() {
            var page = page();
            helper.assertTrue(!page.restorable().isEmpty(), "The page does not show the being that became a thing");
            int before = ConversionService.recordsFor(author()).size();
            var order = new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("restore_truth"), TargetMode.LATEST_DEAD, 0, "", "", false, null);
            press(page, new TargetRef(TargetKind.DEAD, page.restorable().getFirst().row()), order);
            helper.assertValueEqual(ConversionService.recordsFor(author()).size(), before - 1, "Forms left after the undo");
        }

        /** Once more on what this creature has become. */
        void overwriteThing(LivingEntity creature, TwohOverwriteOrder order) {
            TwohBlockUndoGameTests.faceBlock(helper, author(), BlockPos.containing(form(creature.getUUID()).site().position()));
            press(page(), new TargetRef(TargetKind.CROSSHAIR, -1), order);
            helper.assertValueEqual(form(creature.getUUID()).result().id(), order.result().id(), "What the creature is by now");
        }

        void undoBody(RecordView form) {
            write((LivingEntity) loaded(form.site().entity()), restore(form.id()));
        }

        List<ReviveRecords.DeadRecord> dead() {
            return ReviveRecords.get(server).deadFor(owner.id());
        }

        void assertStandComesBack(TwohOnlinePlayer victim) {
            var user = victim.player();
            helper.assertTrue(!StandPower.get(user).hasPower(), "The rewind must not take the erasure of the Stand back");
            var rows = StandOverwrites.records(user);
            helper.assertTrue(rows.size() == 1 && StandOverwrites.authored(author()).equals(rows), "The erased Stand is lost, its record is gone: " + rows);
            helper.assertTrue(StandOverwrites.restore(author(), rows.getFirst().id()) && StandPower.get(user).hasPower(),
                    "The Stand must come back by its undo");
        }

        @Override void close() {
            if (history != null) history.close();
            super.close();
        }
    }
}
