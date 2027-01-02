package rotp.addons.twoh.client.overwrite.race;

import java.util.List;
import java.util.Map;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.race.RaceChoices.Choice;
import rotp.addons.twoh.client.overwrite.race.RaceChoices.Section;
import rotp.addons.twoh.client.overwrite.race.RaceModel.Details;
import rotp.addons.twoh.client.overwrite.race.RaceModel.Field;
import rotp.addons.twoh.client.overwrite.race.RaceModel.Operation;
import rotp.addons.twoh.client.overwrite.race.RaceModel.Train;

/** What the page offers somebody with several powers, and what it sends for it. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RaceChoicesGameTests {
    private static final ResourceLocation SPIN = ResourceLocation.parse("rotp_spin:spin");
    private static final ResourceLocation SPEEDWAGON = ResourceLocation.parse("rotp_sp:speedwagon");

    private RaceChoicesGameTests() {}

    @GameTest(template = "empty")
    public static void everyPowerHeldHasItsRowAndItsTraining(GameTestHelper helper) {
        var hamon = Map.of(Field.STRENGTH, 60.0, Field.CONTROL, 60.0, Field.BREATHING, 100.0);
        var held = List.of(RaceModel.ULTIMATE, RaceModel.HAMON, SPIN, SPEEDWAGON);
        var details = new Details(RaceModel.ULTIMATE, held, List.of(RaceModel.HUMAN, RaceModel.VAMPIRE), List.of(), List.of(), List.of(),
                Map.of(RaceModel.HAMON, hamon, SPIN, Map.of(Field.LESSON, 2.0)), Map.of(RaceModel.ULTIMATE, List.of(RaceModel.HAMON)), List.of());
        helper.assertValueEqual(RaceChoices.sections(details, false), List.of(Section.TRAINING, Section.RACE), "The sections");
        helper.assertValueEqual(details.trained(), List.of(RaceModel.HAMON, SPIN), "The powers with a training");
        helper.assertValueEqual(RaceChoices.races(details), List.of(new Choice(RaceModel.ULTIMATE, true), new Choice(RaceModel.HAMON, true),
                new Choice(SPIN, true), new Choice(SPEEDWAGON, true), new Choice(RaceModel.HUMAN, false), new Choice(RaceModel.VAMPIRE, false)),
                "The rows of the race section");
        for (var race : List.of(RaceModel.HUMAN, RaceModel.VAMPIRE)) {
            helper.assertValueEqual(RaceChoices.going(details, new Choice(race, false)), List.of(RaceModel.ULTIMATE), "What goes for " + race);
        }
        helper.assertValueEqual(RaceChoices.going(details, new Choice(SPIN, true)), List.of(SPIN), "What goes with the cross of Spin");
        helper.assertValueEqual(RaceChoices.after(details, new Choice(RaceModel.HUMAN, false)), List.of(SPIN, SPEEDWAGON),
                "What is left of an Ultimate Lifeform whose Hamon is lent, as a human");
        helper.assertValueEqual(RaceChoices.after(details, new Choice(RaceModel.VAMPIRE, false)), List.of(SPIN, SPEEDWAGON, RaceModel.VAMPIRE),
                "What the same one holds as a vampire");
        helper.assertValueEqual(RaceChoices.after(details, new Choice(SPIN, true)), List.of(RaceModel.ULTIMATE, RaceModel.HAMON, SPEEDWAGON),
                "What is left without Spin");

        helper.assertValueEqual(RaceModel.trainingOrder(details, SPIN, Map.of(Field.LESSON, 3.0)),
                new Train(Operation.SPIN, SPIN, 0, "", Map.of(Field.LESSON, 3.0)), "The third lesson of somebody whose main power is another");
        helper.assertTrue(RaceModel.trainingOrder(details, RaceModel.HAMON, Map.of()) == null, "Nothing was changed on Hamon");
        var taking = RaceModel.taking(SPIN, true);
        helper.assertTrue(taking.alone() && SPIN.equals(taking.expected()) && taking.destination() == null && taking.permanent(),
                "What the page sends to take Spin: " + taking);
        helper.succeed();
    }
}
