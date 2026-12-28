package rotp.addons.rokakaka;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.rokakaka.ExchangeEdgeGameTests.Scene;
import rotp.core.api.healing.CrazyDiamondRestoreExtensions;
import rotp.core.api.healing.GoldExperienceHealKind;
import rotp.core.api.healing.GoldExperienceLivingHealContext;
import rotp.core.api.healing.GoldExperienceLivingHealExtensions;
import rotp.core.api.healing.LivingRestoreContext;

@GameTestHolder(RokakakaAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RecoveryGameTests {
    private RecoveryGameTests() {}

    private static boolean earned(ServerPlayer player, String route) {
        var id = RokakakaAddon.id("recovery_" + route);
        var advancement = player.server.getAdvancements().get(id);
        if (advancement == null) throw new AssertionError("Missing advancement " + id);
        return player.getAdvancements().getOrStartProgress(advancement).isDone();
    }

    private static void heal(ServerPlayer patient, ServerPlayer healer) {
        GoldExperienceLivingHealExtensions.afterLivingHeal(
                new GoldExperienceLivingHealContext(patient, healer, GoldExperienceHealKind.OTHER));
    }

    @GameTest(template = "empty")
    public static void recoveryOnFirstSevereRepairStep(GameTestHelper test) {
        try (var patient = new PenaltyTestPlayer(test); var healer = new PenaltyTestPlayer(test)) {
            var state = RokakakaState.get(patient);
            state.zoneSeverities[0] = 2;
            var context = new LivingRestoreContext(patient, healer, null, false, false, 0);
            for (int i = 0; i < 9; ++i) CrazyDiamondRestoreExtensions.afterLivingRestoreAttempt(context);
            test.assertTrue(!earned(patient, "stand") && patient.totalExperience == 0, "Barrage paid before a repair");
            CrazyDiamondRestoreExtensions.afterLivingRestoreAttempt(context);
            test.assertTrue(state.zoneSeverities[0] == 1 && earned(patient, "stand") && patient.totalExperience == 30,
                    "Lifting stage two should reward the patient immediately");
            state.zoneSeverities[6] = 2;
            heal(patient, healer);
            test.assertTrue(state.zoneSeverities[6] == 0 && patient.totalExperience == 30
                    && !earned(healer, "stand") && healer.totalExperience == 0,
                    "A second Stand paid again or credited the healer");
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void recoveryRequiresActualPermanentRepair(GameTestHelper test) {
        try (var patient = new PenaltyTestPlayer(test); var healer = new PenaltyTestPlayer(test)) {
            var state = RokakakaState.get(patient);
            state.neuroPetrification = 5;
            state.tempLimbZone = 0;
            state.tempLimbRemainingOnlineTicks = 100;
            heal(patient, healer);
            heal(patient, healer);
            state.disease(2);
            state.zoneSeverities[6] = 1;
            state.zoneSeverities[5] = 2;
            heal(patient, healer);
            test.assertTrue(!earned(patient, "stand") && patient.totalExperience == 0
                    && state.zoneSeverities[6] == 0 && state.zoneSeverities[5] == 2,
                    "Temporary stone, brain damage or a mild repair qualified");
            heal(patient, healer);
            test.assertTrue(earned(patient, "stand") && patient.totalExperience == 30
                    && state.zoneSeverities[5] == 0 && state.rockDiseaseStage == 2,
                    "Gold Experience should qualify for removing permanent stage two");
        }
        test.succeed();
    }

    private static void addRecipient(Scene scene) {
        var cow = scene.mob(EntityType.COW, 1);
        cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(150);
        cow.setHealth(150);
    }

    @GameTest(template = "empty")
    public static void recoveryOnNewFruitDiseaseTransfer(GameTestHelper test) {
        try (var scene = new Scene(test)) {
            var player = scene.user;
            var state = RokakakaState.get(player);
            state.zoneSeverities[0] = 1;
            state.neuroPetrification = 5;
            addRecipient(scene);
            scene.use("new_rokakaka_fruit");
            test.assertTrue(state.neuroPetrification == 0 && state.zoneSeverities[0] == 0
                    && !earned(player, "exchange") && player.totalExperience == 0,
                    "An exchange of mild stone and brain damage qualified");
            state.exchangeCooldownDeadlineGameTime = 0;
            state.disease(1);
            scene.use("new_rokakaka_fruit");
            test.assertTrue(state.rockDiseaseStage == 0 && earned(player, "exchange") && player.totalExperience == 30,
                    "Curing even latent rock disease should qualify");
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void recoverySapAndFruitShareOneReward(GameTestHelper test) {
        try (var scene = new Scene(test)) {
            var player = scene.user;
            var state = RokakakaState.get(player);
            state.zoneSeverities[0] = state.zoneSeverities[1] = 2;
            addRecipient(scene);
            test.assertTrue(scene.use("mutated_rokakaka_branch").is(Items.STICK)
                    && state.zoneSeverities[1] == 0 && state.zoneSeverities[0] == 2
                    && earned(player, "exchange") && player.totalExperience == 30,
                    "Sap must qualify after curing one severe zone");
            state.exchangeCooldownDeadlineGameTime = 0;
            scene.use("new_rokakaka_fruit");
            test.assertTrue(state.zoneSeverities[0] == 0 && player.totalExperience == 30,
                    "The New Rokakaka paid again after sap");
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void recoveryFusionRewardsOnlySurvivor(GameTestHelper test) {
        try (var scene = new FusionScene(test)) {
            var survivor = scene.player(0, 1);
            var donor = scene.player(1, 1);
            var state = RokakakaState.get(survivor);
            state.zoneSeverities[4] = 2;
            RokakakaState.get(donor).disease(2);
            scene.open(survivor);
            test.assertTrue(!earned(survivor, "exchange"), "An open pairing paid before fusion");
            state.pairingDeadlineGameTime = scene.level.getGameTime();
            scene.eat(donor);
            scene.matched(survivor, donor);
            test.assertTrue(state.zoneSeverities[4] == 0 && earned(survivor, "exchange")
                    && survivor.totalExperience == 30 && !earned(donor, "exchange"),
                    "Only the cured survivor should earn the exchange reward");
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void recoveryShrineWaitsForConsent(GameTestHelper test) {
        try (var scene = new Scene(test)) {
            var patient = scene.user;
            var volunteer = scene.player(1);
            var state = RokakakaState.get(patient);
            var stone = patient.blockPosition().below();
            var previous = scene.level.getBlockState(stone);
            var data = RokakakaWorldData.get(scene.level.getServer());
            scene.level.setBlockAndUpdate(stone, Content.block(PlantBlock.SHRINE).defaultBlockState());
            try {
                state.disease(1);
                Shrine.use(patient, stone);
                test.assertTrue(!earned(patient, "shrine") && patient.totalExperience == 0,
                        "An unanswered invitation paid out");
                Shrine.use(volunteer, stone);
                test.assertTrue(state.rockDiseaseStage == 0 && earned(patient, "shrine")
                        && patient.totalExperience == 30 && !earned(volunteer, "shrine")
                        && volunteer.totalExperience == 0, "Only the cured patient should earn the shrine reward");
                state.zoneSeverities[2] = 2;
                heal(patient, volunteer);
                test.assertTrue(earned(patient, "stand") && !earned(patient, "exchange")
                        && patient.totalExperience == 60, "Separate recovery routes must pay independently");
            } finally {
                if (data.shrines.remove(stone.asLong()) != null) data.setDirty();
                scene.level.setBlockAndUpdate(stone, previous);
            }
        }
        test.succeed();
    }
}
