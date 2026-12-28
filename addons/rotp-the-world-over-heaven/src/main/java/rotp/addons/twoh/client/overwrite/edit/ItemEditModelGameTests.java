package rotp.addons.twoh.client.overwrite.edit;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.OwItems.Effect;
import rotp.addons.twoh.client.overwrite.OwItems.Grant;
import rotp.addons.twoh.client.overwrite.OwItems.Held;
import rotp.addons.twoh.client.overwrite.OwItems.Props;
import rotp.addons.twoh.client.overwrite.OwItems.Rule;
import rotp.addons.twoh.client.overwrite.OwItems.Rules;
import rotp.addons.twoh.client.overwrite.edit.ItemEditModel.Limits;
import rotp.addons.twoh.client.overwrite.edit.ItemEditModel.Mode;

/** What the item editor shows before a press, after its answer, and when the item under it changes. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ItemEditModelGameTests {
    private static final String BATCH = "twoh_item_edit_model";
    private static final ResourceLocation PICKAXE = ResourceLocation.withDefaultNamespace("iron_pickaxe");
    private static final ResourceLocation SPEED = ResourceLocation.withDefaultNamespace("speed");
    private static final ResourceLocation HASTE = ResourceLocation.withDefaultNamespace("haste");
    private static final ResourceLocation LUCK = ResourceLocation.withDefaultNamespace("luck");
    private static final List<Rule> EFFECTS = List.of(new Rule(SPEED, 5, 1), new Rule(HASTE, 5, 1), new Rule(LUCK, 2, 1));
    private static final Rules RULES = new Rules(EFFECTS, EFFECTS, 600, 3, 4, 10);
    private static final ItemEditModel.Prices PRICES = new ItemEditModel.Prices() {
        @Override
        public long effects(double[] weights, int[] levels, int ticks, int count, int maxSeconds, double permanentFactor) {
            return weights.length;
        }

        @Override
        public long durability(long unbreakablePrice, int extra, int originalMax, int factor) {
            return extra;
        }
    };

    private ItemEditModelGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void afterTheAnswerTheEditorShowsTheItemAndHasNothingLeftToWrite(GameTestHelper helper) {
        var model = editor(stack(null, 0));
        helper.assertFalse(model.changed(), "The editor opened with something to write");
        model.choose(0, SPEED);
        model.setExtra(50);
        var sent = model.request();
        helper.assertTrue(sent.effects().equals(List.of(new Effect(SPEED, 1))) && sent.extraDurability() == 50,
                "The press must carry both changes: " + sent);
        model.press(sent);
        model.rebase(stack(null, 0));
        helper.assertValueEqual(model.request(), sent, "The choices after a page update that came before the answer");

        model.written();
        model.rebase(stack(new Grant(List.of(new Effect(SPEED, 1)), 1_200, 1_180), 50));
        helper.assertTrue(!model.changed() && model.hasGrant() && model.extra() == 50,
                "The changes were written, but the editor still has them to write: " + model.request());
        model.setUnbreakable(true);
        var next = model.request();
        helper.assertTrue(model.changed() && next.unbreakable() && next.effects().isEmpty() && !next.removeGrant(),
                "The next press must carry only what is newly ticked: " + next);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aChoiceMadeWhileTheAnswerIsOnItsWayIsKept(GameTestHelper helper) {
        var model = editor(stack(null, 0));
        model.choose(0, SPEED);
        model.setExtra(50);
        model.press(model.request());
        model.setExtra(75);
        model.written();
        model.rebase(stack(new Grant(List.of(new Effect(SPEED, 1)), 1_200, 1_200), 50));
        var next = model.request();
        helper.assertTrue(model.changed() && next.extraDurability() == 75 && next.effects().isEmpty(),
                "The later choice is the one thing left to write: " + next);
        helper.succeed();
    }

    /** A refused press leaves everything ticked, and the item as it was. */
    @GameTest(template = "empty", batch = BATCH)
    public static void aRefusedPressLeavesTheChoicesTicked(GameTestHelper helper) {
        var model = editor(stack(null, 0));
        model.choose(0, SPEED);
        model.setUnbreakable(true);
        var sent = model.request();
        model.press(sent);
        model.rebase(stack(null, 0));
        helper.assertTrue(model.changed() && model.request().equals(sent), "A refusal took the choices away: " + model.request());
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takingTheGrantOffKeepsTheOtherChoices(GameTestHelper helper) {
        var grant = new Grant(List.of(new Effect(SPEED, 2)), 1_200, 900);
        var model = editor(stack(grant, 0));
        model.setExtra(25);
        var removal = model.removal();
        helper.assertTrue(removal.removeGrant() && removal.effects().isEmpty() && removal.extraDurability() == 0,
                "Taking the grant off must write nothing else: " + removal);
        model.press(removal);
        model.written();
        model.rebase(stack(null, 0));
        helper.assertTrue(model.rows().isEmpty() && !model.hasGrant() && model.extra() == 25 && model.changed(),
                "The rows must be empty and the durability still to be written: " + model.request());

        var emptied = editor(stack(grant, 0));
        emptied.remove(0);
        helper.assertTrue(emptied.changed() && emptied.request().removeGrant(),
                "No effect left must take the item's own off: " + emptied.request());
        helper.succeed();
    }

    /** 61.5 seconds is on no step of the slider: untouched, it is neither a change nor rounded in a new write. */
    @GameTest(template = "empty", batch = BATCH)
    public static void aGrantsOwnTimeStaysExactUntilTheSliderMoves(GameTestHelper helper) {
        var model = editor(stack(new Grant(List.of(new Effect(SPEED, 1)), 1_230, 1_000), 0));
        helper.assertFalse(model.changed(), "Opening the editor changed the grant's time: " + model.request());
        model.step(0, 1);
        helper.assertValueEqual(model.request().ticks(), 1_230, "The time of a grant that only got a higher level");
        model.setStep(model.stepIndex());
        helper.assertValueEqual(model.request().ticks(), 1_200, "The time after the slider was moved");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void noChoiceGoesPastWhatHisPartsAllow(GameTestHelper helper) {
        var model = editor(stack(null, 0));
        model.choose(0, SPEED);
        model.step(0, 2);
        model.choose(1, HASTE);
        model.remove(1);
        model.setExtra(2_500);
        helper.assertTrue(model.rows().getFirst().level() == 3 && model.extra() == 2_500, "Without limits nothing is held back");
        model.limit(new Limits(1, 1, 100));
        helper.assertTrue(model.rows().getFirst().level() == 1 && model.extra() == 250,
                "What is ticked must be what can be written: " + model.request());
        model.step(0, 1);
        helper.assertTrue(model.rows().getFirst().level() == 1 && model.levelHeldBack(SPEED) && !model.choose(1, HASTE)
                        && model.effectsHeldBack() && model.maxEffects() == 1 && model.extraHeldBack(),
                "A part is missing for a higher level, a second effect and more durability");

        var stronger = editor(stack(new Grant(List.of(new Effect(SPEED, 3), new Effect(HASTE, 3)), 1_200, 1_200), 500));
        stronger.limit(new Limits(1, 1, 100));
        helper.assertTrue(!stronger.changed() && stronger.rows().getFirst().level() == 3 && stronger.extra() == 500,
                "An item written with more parts must stay as it is");
        stronger.setPermanent(true);
        helper.assertTrue(stronger.rows().stream().allMatch(row -> row.level() == 1),
                "Written anew, its effects are held to the parts of now");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void anotherItemInTheHandStartsOver(GameTestHelper helper) {
        var model = editor(stack(null, 0));
        model.choose(0, SPEED);
        model.setExtra(50);
        model.rebase(new Held(Component.empty(), ResourceLocation.withDefaultNamespace("apple"), 3, 0, 0, "common",
                List.of(), 1, null, Props.NONE, ItemStack.EMPTY));
        helper.assertTrue(!model.changed() && model.rows().isEmpty() && model.mode() == Mode.EATEN,
                "The choices for the pickaxe were carried to the apples: " + model.request());
        helper.succeed();
    }

    private static ItemEditModel editor(Held held) {
        return new ItemEditModel(held, RULES, PRICES);
    }

    private static Held stack(@Nullable Grant aura, int extra) {
        return new Held(Component.empty(), PICKAXE, 1, 0, 250 + extra, "common", List.of(), 1, null,
                new Props(aura, null, 0, 250, extra, false, 40, false, List.of(), -1), ItemStack.EMPTY);
    }
}
