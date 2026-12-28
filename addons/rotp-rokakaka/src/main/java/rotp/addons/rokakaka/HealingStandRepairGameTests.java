package rotp.addons.rokakaka;

import java.util.Arrays;

import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.healing.CrazyDiamondRestoreExtensions;
import rotp.core.api.healing.GoldExperienceHealKind;
import rotp.core.api.healing.GoldExperienceLivingHealContext;
import rotp.core.api.healing.GoldExperienceLivingHealExtensions;
import rotp.core.api.healing.LivingRestoreContext;
import rotp.core.api.healing.RestoreAugmentation;

@GameTestHolder(RokakakaAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HealingStandRepairGameTests {
    private HealingStandRepairGameTests() {}

    private static RestoreAugmentation restore(LivingEntity patient, LivingEntity healer) {
        return CrazyDiamondRestoreExtensions.afterLivingRestoreAttempt(
                new LivingRestoreContext(patient, healer, null, false, false, 0));
    }

    private static void heal(LivingEntity patient, LivingEntity healer, GoldExperienceHealKind kind) {
        GoldExperienceLivingHealExtensions.afterLivingHeal(new GoldExperienceLivingHealContext(patient, healer, kind));
    }

    private static boolean offered(LivingEntity patient, LivingEntity healer) {
        return GoldExperienceLivingHealExtensions.hasHealableCondition(patient, healer);
    }

    @GameTest(template = "empty")
    public static void cdCannotRepairOwnStone(GameTestHelper helper) {
        try (var user = new PenaltyTestPlayer(helper)) {
            var state = RokakakaState.get(user);
            state.zoneSeverities[6] = 2;
            for (int tick = 0; tick < 10; ++tick) {
                helper.assertTrue(!restore(user, user).healingActive(), "Self restore was offered");
            }
            helper.assertTrue(state.zoneSeverities[6] == 2 && state.restoreTicks == 0, "Self restore accumulated progress");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void cdRepairsOneStepEveryTenTicks(GameTestHelper helper) {
        try (var target = new PenaltyTestPlayer(helper); var healer = new PenaltyTestPlayer(helper)) {
            var state = RokakakaState.get(target);
            Arrays.fill(state.zoneSeverities, (byte) 2);
            state.tempLimbZone = 0;
            state.tempLimbRemainingOnlineTicks = 300;
            state.neuroPetrification = 2;
            helper.assertTrue(target.getHealth() == target.getMaxHealth(), "Patient must start healthy");
            for (int zone : new int[] {6, 5, 4, 0, 1, 2, 3}) {
                for (int severity = 2; severity > 0; --severity) {
                    for (int tick = 0; tick < 10; ++tick) {
                        helper.assertTrue(state.zoneSeverities[zone] == severity, "Wrong priority or early repair");
                        var result = restore(target, healer);
                        helper.assertTrue(result.healingActive() && result.barrageVisuals(), "Barrage stopped at full HP");
                    }
                    helper.assertTrue(state.zoneSeverities[zone] == severity - 1
                            && state.tempLimbZone == 0 && state.neuroPetrification == 2, "Repair skipped a step");
                }
            }
            for (int i = 0; i < 10; ++i) restore(target, healer);
            helper.assertTrue(state.tempLimbZone == -1 && state.tempLimbRemainingOnlineTicks == 0
                    && state.neuroPetrification == 2, "Temporary stone must precede brain stacks");
            for (int i = 0; i < 20; ++i) {
                restore(target, healer);
                helper.assertTrue(state.neuroPetrification == 2 - (i + 1) / 10, "Wrong neurological repair rate");
            }
            helper.assertTrue(!restore(target, healer).healingActive(), "Barrage continued past the last repair");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void healingStandsIgnoreRockDisease(GameTestHelper helper) {
        try (var target = new PenaltyTestPlayer(helper); var healer = new PenaltyTestPlayer(helper)) {
            var state = RokakakaState.get(target);
            state.disease(3);
            state.rockDiseaseOnlineTicks = 567;
            state.zoneSeverities[5] = 2;
            for (int tick = 0; tick < 10; ++tick) restore(target, healer);
            heal(target, healer, GoldExperienceHealKind.OTHER);
            helper.assertTrue(state.zoneSeverities[5] == 0 && state.rockDiseaseStage == 3
                    && state.rockDiseaseOnlineTicks == 567, "Stone repair altered the disease or its timer");
            helper.assertTrue(!offered(target, healer) && !restore(target, healer).healingActive(),
                    "Disease alone triggered a repair");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void geRepairsAtFullHealth(GameTestHelper helper) {
        try (var target = new PenaltyTestPlayer(helper); var healer = new PenaltyTestPlayer(helper)) {
            var state = RokakakaState.get(target);
            state.zoneSeverities[6] = 2;
            state.zoneSeverities[0] = 2;
            state.tempLimbZone = 0;
            state.tempLimbRemainingOnlineTicks = 219;
            state.neuroPetrification = 5;
            helper.assertTrue(target.getHealth() == target.getMaxHealth() && offered(target, target) && offered(target, healer),
                    "Both full-health targets must be offered");
            heal(target, target, GoldExperienceHealKind.BODY_TISSUE);
            helper.assertTrue(state.zoneSeverities[6] == 2, "Tissue repaired the heart");
            heal(target, target, GoldExperienceHealKind.SELF);
            helper.assertTrue(state.zoneSeverities[6] == 0 && state.zoneSeverities[0] == 2, "Expected one entire heart");
            heal(target, healer, GoldExperienceHealKind.OTHER);
            helper.assertTrue(state.zoneSeverities[0] == 0 && state.effective(0) == 1, "Temporary stone vanished early");
            heal(target, healer, GoldExperienceHealKind.OTHER);
            helper.assertTrue(state.tempLimbZone == -1 && state.tempLimbRemainingOnlineTicks == 0
                    && state.neuroPetrification == 5 && offered(target, healer), "Expected only neurological damage");
            heal(target, target, GoldExperienceHealKind.SELF);
            helper.assertTrue(state.neuroPetrification == 0 && !offered(target, target), "Stacks did not clear together");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void geRepairsTempStoneAtFullHealth(GameTestHelper helper) {
        try (var target = new PenaltyTestPlayer(helper); var copy = new PenaltyTestPlayer(helper)) {
            var state = RokakakaState.get(target);
            state.tempLimbZone = 3;
            state.tempLimbRemainingOnlineTicks = 233;
            mirror(target, copy);
            helper.assertTrue(copy.getHealth() == copy.getMaxHealth() && offered(copy, copy)
                    && RokakakaState.get(copy).effective(3) == 1, "Client copy lost the temporary stone");
            heal(target, target, GoldExperienceHealKind.SELF);
            mirror(target, copy);
            helper.assertTrue(state.tempLimbZone == -1 && state.tempLimbRemainingOnlineTicks == 0
                    && !offered(copy, copy), "The temporary-only heal did not clear both copies");
        }
        helper.succeed();
    }

    private static void mirror(LivingEntity source, LivingEntity copy) {
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), source.level().registryAccess());
        try {
            RokakakaStateSyncPayload.CODEC.encode(buf, RokakakaStateSyncPayload.of(source));
            RokakakaStateSyncPayload.CODEC.decode(buf).applyTo(copy);
        } finally {
            buf.release();
        }
    }
}
