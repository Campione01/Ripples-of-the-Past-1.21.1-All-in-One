package rotp.addons.chocolatedisco;

import static rotp.addons.chocolatedisco.ChocolateDiscoAddon.MOD_ID;
import static rotp.addons.chocolatedisco.OverwriteTest.id;

import java.util.Map;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.overwrite.OverwriteProviders;
import rotp.core.api.overwrite.SubjectRef.Kind;
import rotp.core.api.overwrite.WriteRequest;

@GameTestHolder(MOD_ID)
@PrefixGameTestTemplate(false)
public final class OverwriteRegistrationGameTests {
    private OverwriteRegistrationGameTests() {}

    @GameTest(template = "empty", templateNamespace = MOD_ID)
    public static void registeredOverwritesAcceptTheirInputs(GameTestHelper test) {
        var point = new WriteRequest.Related(OverwriteTest.point(test.getLevel(), test.absolutePos(
                new net.minecraft.core.BlockPos(6, 1, 5))));
        var target = test.spawnWithNoFreeWill(net.minecraft.world.entity.EntityType.PIG, 3, 2, 3);
        var mob = new WriteRequest.Related(OverwriteTest.subject(Kind.MOB, target));
        Map<String, WriteRequest.Input> destination = Map.of("destination", point);
        accepts(test, "grid", "choco_grid_expand", Kind.SELF, "expand", 0, Map.of());
        accepts(test, "grid", "choco_grid_expand", Kind.SELF, "economy", 0, Map.of());
        accepts(test, "grid", "choco_grid_expand", Kind.SELF, "transfer", 0, Map.of("mob", mob, "destination", point));
        accepts(test, "grid", "choco_grid_scramble", Kind.PLAYER, "scramble", 0, Map.of());
        accepts(test, "grid", "choco_grid_scramble", Kind.PLAYER, "lock", 0, Map.of());
        accepts(test, "grid", "spatial_grid_override", Kind.AREA, "suppress", 0, Map.of());
        accepts(test, "grid", "spatial_grid_override", Kind.AREA, "redirect", 0, destination);
        accepts(test, "grid", "dump_destination", Kind.AREA, "", 0, destination);
        accepts(test, "cell_pin", "mob_cell_pin", Kind.MOB, "pin", 0, Map.of());
        accepts(test, "cell_pin", "mob_cell_pin", Kind.MOB, "shots", 0, Map.of());
        accepts(test, "hazard", "nail_spread", Kind.SELF, "", 0.35, Map.of());
        accepts(test, "hazard", "held_hazard_seal", Kind.PLAYER, "", 0, Map.of());
        accepts(test, "hazard", "held_hazard_seal", Kind.MOB, "", 0, Map.of());
        accepts(test, "hazard", "volley_direction", Kind.PROJECTILE, "", 0, destination);
        accepts(test, "hazard", "exit_suppression", Kind.AREA, "", 0, Map.of());
        test.succeed();
    }

    private static void accepts(GameTestHelper test, String handler, String operation, Kind kind, String option,
            double amount, Map<String, WriteRequest.Input> inputs) {
        var registration = OverwriteProviders.find(id(handler)).orElseThrow();
        var schema = registration.schemas().get(id("sbr/" + operation));
        test.assertTrue(registration.owner().equals(MOD_ID) && schema != null && schema.receiptVersion() == 1
                && schema.accepts(kind, new WriteRequest.Parameters(amount, option, "", false, inputs)),
                "Registration or example mismatch for " + operation + " " + option);
    }
}
