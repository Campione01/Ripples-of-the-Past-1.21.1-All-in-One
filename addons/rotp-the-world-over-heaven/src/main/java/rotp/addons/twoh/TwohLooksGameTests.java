package rotp.addons.twoh;

import static rotp.addons.twoh.TwohPageAnswersGameTests.CROSSHAIR;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TwohPageAnswersGameTests.Scene;
import rotp.addons.twoh.net.OverwriteClientPayloads.Arm;
import rotp.addons.twoh.net.OverwriteClientPayloads.EndProcess;
import rotp.addons.twoh.net.OverwritePagePayload;
import rotp.addons.twoh.net.OverwriteQuotes;
import rotp.addons.twoh.net.OverwriteWire.FormKind;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.ResultRef;
import rotp.addons.twoh.net.OverwriteWire.StateRow;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.ItemLook;
import rotp.addons.twoh.overwrite.Looks;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.conversion.FormAnswers;
import rotp.addons.twoh.overwrite.conversion.body.WalkingForms;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.selfoverwrite.SelfOverwriteAct;
import rotp.core.api.entity.PlayerForms;

/** Only the picture of a being or a stack is changed, from the page's own order to its end: all else stays what it was. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohLooksGameTests {
    private static final String BATCH = "twoh_looks";
    private static final TargetRef HIMSELF = new TargetRef(TargetKind.SELF, -1);

    private TwohLooksGameTests() {}

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
    public static void whoIsOnlySeenAsABlockStaysHimself(GameTestHelper helper) {
        var scene = new Scene(helper);
        var him = scene.player;
        var body = him.getDimensions(him.getPose());
        scene.dispatch(new Arm(scene.open().nonce(), HIMSELF,
                look(scene, TargetMode.SELF, FormKind.BLOCK, BuiltInRegistries.BLOCK.getId(Blocks.BEDROCK), 0), -1));
        helper.runAfterDelay(SelfOverwriteAct.LONG.chargeTicks() + 1, () -> {
            isSeenAs(helper, him, ConversionResult.block(Blocks.BEDROCK.defaultBlockState()));
            helper.assertTrue(WalkingForms.of(him) == null && PlayerForms.form(him).isEmpty()
                    && body.equals(him.getDimensions(him.getPose())) && ConversionService.recordsFor(him).isEmpty(), "He has become it");
            var page = scene.open();
            takeBack(scene, page, HIMSELF, page.self().snapshot().states());
            helper.runAfterDelay(SelfOverwriteAct.LONG.chargeTicks() + 1, () -> {
                helper.assertTrue(Looks.of(him) == null, "He is still seen as " + Looks.of(him));
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = BATCH + "_player", timeoutTicks = 200)
    public static void aPlayersLookLiesUnderARealChangeAndOutlivesHisDeath(GameTestHelper helper) {
        var scene = new TwohAuthorScene(helper);
        var other = scene.victim(TwohAuthorScene.TARGET);
        other.player().getInventory().add(new ItemStack(Items.BREAD, 3));
        var cow = EntityType.getKey(EntityType.COW);
        helper.startSequence()
                .thenExecute(() -> {
                    scene.write(other.player(), new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("form"), TargetMode.CROSSHAIR, 0, "", "",
                            false, null, new TwohOverwriteOrder.ResultSelection(FormKind.ENTITY, cow, 1, looksOnly(0))));
                    isSeenAsACow(helper, other.player());
                    helper.assertTrue(scene.form(other.id()) == null && PlayerForms.form(other.player()).isEmpty()
                                    && other.player().gameMode.getGameModeForPlayer() == GameType.SURVIVAL
                                    && other.player().getInventory().countItem(Items.BREAD) == 3, "He has become the cow");
                })
                .thenExecuteAfter(1, () -> scene.write(other.player(),
                        TwohAuthorScene.form(FormKind.ENTITY, EntityType.getKey(EntityType.PIG))))
                .thenWaitUntil(() -> helper.assertTrue(PlayerForms.form(other.player()).isPresent()
                        && Looks.of(other.player()) == null, "He is a pig and is seen as " + Looks.of(other.player())))
                .thenExecute(() -> helper.assertTrue(ConversionService.restore(scene.author(), scene.form(other.id()).id(),
                        () -> true).success(), "The pig was not undone"))
                .thenWaitUntil(() -> isSeenAsACow(helper, other.player()))
                .thenExecute(() -> {
                    other.player().kill();
                    other.respawn();
                })
                .thenExecuteAfter(1, () -> isSeenAsACow(helper, other.player()))
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
    public static void aStackWithAnotherPictureStaysTheItemItIs(GameTestHelper helper) {
        var scene = new Scene(helper);
        var him = scene.player;
        var sticks = new ItemStack(Items.STICK, 5);
        var carried = drop(scene, sticks);
        paint(scene, carried, 0);
        var page = scene.open();
        takeBack(scene, page, CROSSHAIR, page.crosshair().snapshot().states());
        helper.assertTrue(ItemStack.matches(carried.getItem(), sticks), "Taken back on its page it is " + described(carried.getItem()));

        paint(scene, carried, 0);
        carried.setNoPickUpDelay();
        carried.playerTouch(him);
        var bag = him.getInventory();
        int slot = bag.findSlotMatchingItem(carried.getItem());
        helper.assertTrue(slot >= 0 && bag.countItem(Items.STICK) == 5, "He does not have the five sticks: " + bag.items);
        bag.setItem(20, bag.getItem(slot).split(2));
        var rows = TwohOverwriteView.authored(him);
        helper.assertValueEqual(TwohOwnWritesGameTests.operations(rows), List.of("form"), "His list with the two halves in his bag");
        scene.dispatch(new EndProcess(rows.getFirst().id()));
        helper.assertTrue(ItemStack.matches(bag.getItem(slot), sticks.copyWithCount(3))
                && ItemStack.matches(bag.getItem(20), sticks.copyWithCount(2)), "Taken back from his list they are "
                + described(bag.getItem(slot)) + " and " + described(bag.getItem(20)));

        var timed = drop(scene, sticks);
        paint(scene, timed, 1);
        // The second, and the next look at it.
        helper.runAfterDelay(TwohTimedFormsGameTests.A_SECOND + 20, () -> {
            helper.assertTrue(ItemStack.matches(timed.getItem(), sticks), "After its time it is " + described(timed.getItem()));
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH + "_prices")
    public static void itCostsTheSameWhateverItShows(GameTestHelper helper) {
        var scene = new Scene(helper);
        var server = scene.level.getServer();
        boolean pvp = server.isPvpAllowed();
        scene.onEnd(() -> server.setPvpAllowed(pvp));
        server.setPvpAllowed(true);
        drop(scene, new ItemStack(Items.STICK, 5));
        scene.clearAfterwards(scene.player.position().add(0, 0, 3));
        scene.mark(EntityType.ZOMBIE);
        scene.mark(EntityType.WITHER);
        var other = new TwohMockPlayer(helper);
        other.setPos(scene.player.position().add(0, 0, 3));
        helper.assertTrue(scene.level.addFreshEntity(other) && OverwriteMarks.contact(scene.player, other), "Could not mark the player");
        var page = scene.open();
        var zombie = row(page, EntityType.ZOMBIE);
        var wither = row(page, EntityType.WITHER);
        var player = row(page, EntityType.PLAYER);

        var dragon = look(scene, TargetMode.SELF, FormKind.ENTITY, BuiltInRegistries.ENTITY_TYPE.getId(EntityType.ENDER_DRAGON), 0);
        var dirt = look(scene, TargetMode.SELF, FormKind.BLOCK, BuiltInRegistries.BLOCK.getId(Blocks.DIRT), 0);
        var pig = look(scene, TargetMode.CROSSHAIR, FormKind.ENTITY, BuiltInRegistries.ENTITY_TYPE.getId(EntityType.PIG), 0);
        if (TwohCorpseLimits.restrictionsEnabled()) {
            carries(scene);
            refused(scene, page, player, pig, Code.CORPSE_PART_REQUIRED);
            carries(scene, "spine");
            refused(scene, page, wither, pig, Code.CORPSE_SPINE_AND_THREE_REQUIRED);
        }
        carries(scene, "spine");
        costs(scene, page, HIMSELF, dragon, 4);
        costs(scene, page, HIMSELF, dirt, 4);
        costs(scene, page, HIMSELF, TwohTimedFormsGameTests.seconds(dirt, 60), 1);
        costs(scene, page, CROSSHAIR, item(scene, Items.NETHER_STAR, 0), 4);
        costs(scene, page, zombie, pig, 6);
        costs(scene, page, zombie, TwohTimedFormsGameTests.seconds(pig, 60), 3);
        costs(scene, page, player, pig, 16);
        carries(scene, "spine", "head", "heart");
        costs(scene, page, wither, pig, 64);
        helper.succeed();
    }

    // ---------------------------------------------------------------------------------------------- orders
    private static FormAnswers looksOnly(int seconds) {
        return new FormAnswers(seconds, false, true, false);
    }

    private static Operation look(Scene scene, TargetMode mode, FormKind kind, int raw, int seconds) {
        var form = scene.form(mode, kind, raw, 1);
        return new Operation(form.operationIndex(), mode, 0, form.shapeIndex(), -1, false, new ResultRef(kind, raw, 1, looksOnly(seconds)), -1);
    }

    private static Operation item(Scene scene, Item shown, int seconds) {
        return look(scene, TargetMode.CROSSHAIR, FormKind.ITEM, BuiltInRegistries.ITEM.getId(shown), seconds);
    }

    /** Five sticks in front of his Stand. */
    private static ItemEntity drop(Scene scene, ItemStack stack) {
        var drop = new ItemEntity(scene.level, 0, 0, 0, stack.copy());
        drop.setNoGravity(true);
        drop.setNeverPickUp();
        drop.setPos(Vec3.atBottomCenterOf(scene.cell));
        scene.helper.assertTrue(scene.level.addFreshEntity(drop), "Could not drop " + stack);
        scene.onEnd(drop::discard);
        return drop;
    }

    /** Gives what lies there the picture of an apple. */
    private static void paint(Scene scene, ItemEntity drop, int seconds) {
        var before = drop.getItem().copy();
        var end = scene.press(scene.open(), CROSSHAIR, item(scene, Items.APPLE, seconds));
        var now = drop.getItem();
        scene.helper.assertTrue(end.results().getFirst().code() == ResultCode.SUCCESS && now.is(before.getItem())
                        && now.getCount() == before.getCount() && now.getHoverName().equals(before.getHoverName())
                        && ItemLook.shown(now, scene.level.getGameTime()).filter(Items.APPLE::equals).isPresent(),
                "Answered with " + end + ", it is " + described(now));
    }

    /** Takes the only thing back that the page shows on this target. */
    private static void takeBack(Scene scene, OverwritePagePayload page, TargetRef target, List<StateRow> written) {
        scene.helper.assertTrue(written.size() == 1 && written.getFirst().restorePrice() == 0, "The page shows " + written);
        scene.dispatch(new Arm(page.nonce(), target, TwohBlockUndoGameTests.operation("restore_truth", written.getFirst().index()), -1));
    }

    // ---------------------------------------------------------------------------------------------- checks
    private static void isSeenAsACow(GameTestHelper helper, Entity being) {
        isSeenAs(helper, being, new ConversionResult(ConversionResult.Kind.CREATURE, EntityType.getKey(EntityType.COW)));
    }

    private static void isSeenAs(GameTestHelper helper, Entity being, ConversionResult look) {
        helper.assertTrue(look.equals(Looks.of(being)), being.getScoreboardName() + " is seen as " + Looks.of(being) + ", not as " + look);
    }

    private static TargetRef row(OverwritePagePayload page, EntityType<?> type) {
        ResourceLocation id = EntityType.getKey(type);
        return page.marks().stream().filter(mark -> mark.snapshot().type().equals(id))
                .map(mark -> new TargetRef(TargetKind.MARK, mark.row())).findFirst().orElseThrow();
    }

    private static void costs(Scene scene, OverwritePagePayload page, TargetRef target, Operation look, long souls) {
        var quote = quote(scene, page, target, look);
        scene.helper.assertTrue(quote.status() == Code.OK && quote.souls() == souls,
                look.result() + " on " + target + " is quoted at " + quote + ", not " + souls);
    }

    private static void refused(Scene scene, OverwritePagePayload page, TargetRef target, Operation look, Code code) {
        scene.helper.assertValueEqual(quote(scene, page, target, look).status(), code, look.result() + " on " + target);
    }

    private static OverwriteQuotes.Quote quote(Scene scene, OverwritePagePayload page, TargetRef target, Operation look) {
        return scene.quotes(page, List.of(new OverwriteQuotes.Selection(target, look))).getFirst();
    }

    private static void carries(Scene scene, String... parts) {
        TwohBodyScaleGameTests.hold(scene.player, Arrays.stream(parts).map(TwohCorpseLimits::part).collect(Collectors.toSet()));
    }

    private static String described(ItemStack stack) {
        return stack + " " + stack.getComponentsPatch();
    }
}
