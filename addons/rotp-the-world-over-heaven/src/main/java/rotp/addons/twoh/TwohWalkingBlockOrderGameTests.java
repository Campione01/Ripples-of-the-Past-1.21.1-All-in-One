package rotp.addons.twoh;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TwohPageAnswersGameTests.Scene;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteClientPayloads.Arm;
import rotp.addons.twoh.net.OverwriteWire.ChargePhase;
import rotp.addons.twoh.net.OverwriteWire.FormKind;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.ResultRef;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.conversion.FormAnswers;
import rotp.addons.twoh.overwrite.conversion.FormTable;
import rotp.addons.twoh.overwrite.conversion.FormTable.Into;
import rotp.addons.twoh.overwrite.conversion.FormTable.Source;
import rotp.addons.twoh.overwrite.conversion.body.WalkingForms;
import rotp.addons.twoh.selfoverwrite.SelfOverwriteAct;

import static rotp.addons.twoh.TheWorldOverHeavenAddon.id;

/** From the page's own packets to a being that walks about as a block or stands still as a portal, and back. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohWalkingBlockOrderGameTests {
    private static final String BATCH = "twoh_walking_block_orders";

    private TwohWalkingBlockOrderGameTests() {}

    /** By nature: nothing is switched on. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
    public static void oneselfIntoABlockWalksAboutAsIt(GameTestHelper helper) {
        var scene = new Scene(helper);
        TwohOwnedItems.add(scene.player, Blocks.DIRT.asItem());
        TwohBodyScaleGameTests.hold(scene.player, CorpsePower.allPartIds());
        long souls = TwohSoulEnergy.get(scene.player);
        press(scene, new TargetRef(TargetKind.SELF, -1), TargetMode.SELF, Blocks.DIRT, FormTable.natural(Source.SELF, Into.BLOCK));
        helper.runAfterDelay(SelfOverwriteAct.LONG.chargeTicks() + 1, () -> {
            isBlock(scene, scene.player, Blocks.DIRT);
            helper.assertTrue(TwohSoulEnergy.get(scene.player) < souls, "It cost nothing");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void anotherWalksAboutAsABlockWhenHeSwitchesThatOn(GameTestHelper helper) {
        var scene = new Scene(helper);
        TwohBodyScaleGameTests.hold(scene.player, CorpsePower.allPartIds());
        var page = scene.openOnMark(EntityType.ZOMBIE);
        var zombie = (LivingEntity) scene.level.getEntity(page.marks().getFirst().entityId());
        press(scene, new TargetRef(TargetKind.MARK, page.marks().getFirst().row()), TargetMode.CROSSHAIR, Blocks.FIRE,
                new FormAnswers(0, true, false, false));
        isBlock(scene, zombie, Blocks.FIRE);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void anotherStandsStillAsAPortalWhenHeSwitchesThatOnAndHeHimselfNever(GameTestHelper helper) {
        var scene = new Scene(helper);
        TwohBodyScaleGameTests.hold(scene.player, CorpsePower.allPartIds());
        var still = new FormAnswers(0, false, false, true);
        var page = scene.openOnMark(EntityType.ZOMBIE);
        var zombie = (LivingEntity) scene.level.getEntity(page.marks().getFirst().entityId());
        BlockPos feet = zombie.blockPosition();
        press(scene, new TargetRef(TargetKind.MARK, page.marks().getFirst().row()), TargetMode.CROSSHAIR, Blocks.NETHER_PORTAL, still);
        isAnswered(scene);
        helper.assertTrue(zombie.isRemoved() && scene.level.getBlockState(feet).is(Blocks.NETHER_PORTAL)
                && scene.level.getBlockState(feet.above(2)).is(Blocks.NETHER_PORTAL), "There stands " + scene.level.getBlockState(feet));
        undo(scene, zombie);
        helper.assertTrue(scene.level.getBlockState(feet).isAir() && scene.level.getEntity(zombie.getUUID()) != null, "It was not undone");
        helper.assertValueEqual(scene.refused(scene.open(), new TargetRef(TargetKind.SELF, -1),
                order(TargetMode.SELF, Blocks.NETHER_PORTAL, still)).code(), ResultCode.WRONG_TARGET, "He himself as a still portal");
        helper.succeed();
    }

    private static void press(Scene scene, TargetRef target, TargetMode mode, Block block, FormAnswers answers) {
        var page = scene.open();
        scene.dispatch(new Arm(page.nonce(), target, order(mode, block, answers), -1));
    }

    private static Operation order(TargetMode mode, Block block, FormAnswers answers) {
        int form = OverwriteDefinitions.current().indexOf(id("form"));
        return new Operation(form, mode, 0, 0, -1, false, new ResultRef(FormKind.BLOCK, BuiltInRegistries.BLOCK.getId(block), 1, answers), -1);
    }

    private static void isAnswered(Scene scene) {
        var end = scene.last(OverwriteChargeV2Payload.class);
        scene.helper.assertTrue(end != null && end.phase() == ChargePhase.END && end.results().size() == 1
                && end.results().getFirst().code() == ResultCode.SUCCESS, "Answered with " + end);
    }

    private static void isBlock(Scene scene, LivingEntity being, Block block) {
        isAnswered(scene);
        var form = WalkingForms.of(being);
        scene.helper.assertTrue(being.isAlive() && form != null && form.block().is(block), "He is " + form);
        undo(scene, being);
        scene.helper.assertTrue(WalkingForms.of(being) == null, "It was not undone");
    }

    private static void undo(Scene scene, LivingEntity being) {
        var record = ConversionService.recordsFor(scene.player).stream().filter(row -> row.subject().equals(being.getUUID()))
                .findFirst().orElseThrow();
        scene.helper.assertTrue(ConversionService.restore(scene.player, record.id(), () -> true).success(), "The undo was refused");
    }
}
