package rotp.addons.twoh;

import static rotp.addons.twoh.TwohPageAnswersGameTests.CROSSHAIR;

import java.util.Arrays;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import rotp.addons.twoh.net.OverwriteWire.FormKind;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.ResultRef;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.undo.UndoFixtures;

import rotp.core.api.entity.PlayerForms;
import rotp.core.api.entity.PlayerVessels;

/** A change of form with a time, from his order to its end: an undo that nobody has to ask for. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohTimedFormsGameTests {
    private static final String BATCH = "twoh_timed_forms";
    /** A second is over, and the tick after it in which that is seen. */
    static final int A_SECOND = 22;
    /** The things of a player are looked through once a second. */
    static final int LOOKED_THROUGH = 21;
    private static final TargetRef HIMSELF = new TargetRef(TargetKind.SELF, -1);

    private TwohTimedFormsGameTests() {}

    @GameTest(template = "empty", batch = BATCH + "_plain", timeoutTicks = 300)
    public static void aPlainBlockIsBackWhereverItsThingWent(GameTestHelper helper) {
        var scene = new TwohAuthorScene(helper);
        var author = scene.author();
        TwohOwnedItems.add(author, Items.GLASS);
        var cell = scene.block(TwohAuthorScene.TARGET);
        var second = scene.block(TwohAuthorScene.OTHER);
        helper.setBlock(new BlockPos(1, 2, 5), Blocks.CHEST);
        ChestBlockEntity chest = helper.getBlockEntity(new BlockPos(1, 2, 5));
        helper.startSequence()
                .thenExecute(() -> {
                    change(scene, cell, TwohAuthorScene.form(FormKind.BLOCK, BuiltInRegistries.BLOCK.getKey(Blocks.GLASS), 1));
                    helper.assertTrue(scene.level.getBlockState(cell).is(Blocks.GLASS), "The dirt did not become glass");
                    UndoFixtures.restart(scene.level);
                })
                .thenExecuteAfter(A_SECOND, () -> {
                    assertBack(scene, cell);
                    change(scene, cell, TwohAuthorScene.form(FormKind.ENTITY, EntityType.getKey(EntityType.PIG), 1));
                    helper.assertTrue(pigs(scene, cell) == 1 && scene.level.isEmptyBlock(cell), "The dirt did not become a pig");
                })
                .thenExecuteAfter(A_SECOND, () -> {
                    assertBack(scene, cell);
                    helper.assertTrue(pigs(scene, cell) == 0, "The pig must be gone when the dirt is back");
                    for (var block : new BlockPos[] {cell, second}) {
                        change(scene, block, TwohAuthorScene.form(FormKind.ITEM, BuiltInRegistries.ITEM.getKey(Items.STICK), 1));
                        var stick = scene.items().getFirst();
                        stick.setNoPickUpDelay();
                        stick.playerTouch(author);
                    }
                    helper.assertValueEqual(author.getInventory().countItem(Items.STICK), 2, "Sticks in his bag");
                    chest.setItem(0, takeStick(author));
                    helper.assertTrue(!chest.isEmpty() && author.getInventory().countItem(Items.STICK) == 1,
                            "One stick must be in the chest and one in his bag");
                })
                .thenIdle(A_SECOND)
                .thenExecuteFor(LOOKED_THROUGH, scene.owner::tick)
                .thenExecute(() -> {
                    assertBack(scene, cell);
                    assertBack(scene, second);
                    helper.assertValueEqual(author.getInventory().countItem(Items.STICK), 0, "Sticks in his bag after their time");
                    helper.assertTrue(OwnWrites.rows(author).isEmpty(), "Still on his list: " + OwnWrites.rows(author));
                    author.openMenu(new SimpleMenuProvider((id, inventory, player) ->
                            ChestMenu.threeRows(id, inventory, chest), Component.empty()));
                })
                .thenExecuteFor(LOOKED_THROUGH, scene.owner::tick)
                .thenExecute(() -> helper.assertTrue(chest.isEmpty(), "The stick must be gone from the chest that is open now"))
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "_away", timeoutTicks = 300)
    public static void whoIsAwayAtTheEndReturnsAsHimself(GameTestHelper helper) {
        var scene = new TwohAuthorScene(helper);
        var stick = scene.victim(TwohAuthorScene.TARGET);
        var pig = scene.victim(TwohAuthorScene.OTHER);
        helper.setBlock(new BlockPos(1, 2, 5), Blocks.CHEST);
        ChestBlockEntity chest = helper.getBlockEntity(new BlockPos(1, 2, 5));
        scene.write(stick.player(), TwohAuthorScene.form(FormKind.ITEM, BuiltInRegistries.ITEM.getKey(Items.STICK), 1));
        // Nothing was asked for the pig, but nobody stays under what another wrote longer than the server says.
        TwohConfig.PLAYER_STATE_AUTO_END_SECONDS.set(1);
        scene.write(pig.player(), TwohAuthorScene.form(FormKind.ENTITY, EntityType.getKey(EntityType.PIG)));
        var author = scene.author();
        var thing = scene.items().getFirst();
        thing.setNoPickUpDelay();
        thing.playerTouch(author);
        author.openMenu(new SimpleMenuProvider((id, inventory, player) ->
                ChestMenu.threeRows(id, inventory, chest), Component.empty()));
        chest.setItem(0, takeStick(author));
        author.closeContainer();
        helper.assertTrue(PlayerVessels.isBound(stick.player()) && PlayerForms.form(pig.player()).isPresent() && !chest.isEmpty(),
                "One must be a stick in the chest and the other a pig");
        stick.logout();
        pig.logout();
        helper.startSequence()
                .thenIdle(A_SECOND)
                .thenExecute(() -> {
                    pig.login();
                    stick.login();
                    helper.assertTrue(chest.isEmpty(), "The stick he was must be gone from the chest that nobody opened");
                    helper.assertTrue(PlayerForms.form(pig.player()).isEmpty(), "He must not come back as a pig");
                    scene.assertFree(pig);
                    scene.assertFree(stick);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "_prices")
    public static void hePaysForTheTimeThatHisPartsAllow(GameTestHelper helper) {
        var scene = new TwohPageAnswersGameTests.Scene(helper);
        // Half his own life is 45 and goes with the time, the dirt is 1 and does not.
        if (TwohCorpseLimits.restrictionsEnabled()) {
            carries(scene);
            helper.assertValueEqual(scene.refused(scene.open(), HIMSELF, asDirt(scene, 0)).code(), ResultCode.NOT_OWNED, "Dirt he never had");
            TwohOwnedItems.add(scene.player, Items.DIRT);
            costs(scene, asDirt(scene, 0), 13);
            carries(scene, "spine");
            costs(scene, asDirt(scene, 0), 35);
            costs(scene, asDirt(scene, 300), 24);
        }
        TwohOwnedItems.add(scene.player, Items.DIRT);
        carries(scene, "spine", "head", "heart");
        costs(scene, asDirt(scene, 0), 46);
        TwohBodyScaleGameTests.hold(scene.player, CorpsePower.allPartIds());
        var cow = scene.form(TargetMode.SELF, FormKind.ENTITY, BuiltInRegistries.ENTITY_TYPE.getId(EntityType.COW), 1);
        costs(scene, cow, 200);
        costs(scene, seconds(cow, 60), 50);

        int longest = TwohConfig.value(TwohConfig.FORM_MAX_SECONDS);
        scene.onEnd(() -> TwohConfig.FORM_MAX_SECONDS.set(longest));
        TwohConfig.FORM_MAX_SECONDS.set(120);
        var page = scene.openOnMark(EntityType.ZOMBIE);
        var row = new TargetRef(TargetKind.MARK, page.marks().getFirst().row());
        var dirt = seconds(scene.form(TargetMode.CROSSHAIR, FormKind.BLOCK, BuiltInRegistries.BLOCK.getId(Blocks.DIRT), 1), 300);
        // The whole of another's life, and half of it again by the time, for another never below the half.
        var quote = scene.quote(page, row, dirt);
        helper.assertTrue(quote.status() == Code.OK && quote.souls() == 58, "Five minutes of a zombie as dirt: " + quote);
        scene.followed(page, row, dirt);
        var form = ConversionService.recordsFor(scene.player).getFirst();
        helper.assertValueEqual(form.expires() - form.created(), 20L * 120, "Ticks it lasts where the server allows two minutes");
        helper.assertTrue(ConversionService.restore(scene.player, form.id(), () -> true).success(), "The zombie did not come back");
        helper.succeed();
    }

    private static void costs(TwohPageAnswersGameTests.Scene scene, Operation form, long souls) {
        var quote = scene.quote(scene.open(), HIMSELF, form);
        scene.helper.assertTrue(quote.status() == Code.OK && quote.souls() == souls,
                "Himself as " + form.result() + " is quoted at " + quote + ", not " + souls);
    }

    private static Operation asDirt(TwohPageAnswersGameTests.Scene scene, int seconds) {
        return seconds(scene.form(TargetMode.SELF, FormKind.ITEM, BuiltInRegistries.ITEM.getId(Items.DIRT), 1), seconds);
    }

    static Operation seconds(Operation form, int seconds) {
        var result = form.result();
        return new Operation(form.operationIndex(), form.targetMode(), form.magnitude(), form.shapeIndex(), form.optionIndex(),
                form.permanent(), new ResultRef(result.kind(), result.registryIndex(), result.count(), result.answers().withSeconds(seconds)),
                form.recordIndex());
    }

    private static void carries(TwohPageAnswersGameTests.Scene scene, String... parts) {
        TwohBodyScaleGameTests.hold(scene.player, Arrays.stream(parts).map(TwohCorpseLimits::part).collect(Collectors.toSet()));
    }

    /** One of the sticks in his bag, whatever is written on it. */
    private static ItemStack takeStick(ServerPlayer player) {
        var bag = player.getInventory();
        return IntStream.range(0, bag.getContainerSize()).filter(slot -> bag.getItem(slot).is(Items.STICK))
                .mapToObj(slot -> bag.removeItem(slot, 1)).findFirst().orElse(ItemStack.EMPTY);
    }

    private static void change(TwohAuthorScene scene, BlockPos block, TwohOverwriteOrder order) {
        TwohBlockUndoGameTests.faceBlock(scene.helper, scene.author(), block);
        scene.press(scene.page(), CROSSHAIR, order);
    }

    private static void assertBack(TwohAuthorScene scene, BlockPos cell) {
        scene.helper.assertTrue(scene.level.getBlockState(cell).is(Blocks.DIRT), "The dirt must be back: " + scene.level.getBlockState(cell));
    }

    private static int pigs(TwohAuthorScene scene, BlockPos cell) {
        return scene.level.getEntitiesOfClass(Pig.class, new AABB(cell).inflate(3)).size();
    }
}
