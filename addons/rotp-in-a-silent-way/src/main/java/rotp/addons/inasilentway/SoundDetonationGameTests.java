package rotp.addons.inasilentway;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(InASilentWayAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SoundDetonationGameTests {
    private SoundDetonationGameTests() {}

    @GameTest(template = "empty", setupTicks = 1)
    public static void onlyAReachableMarkCanLackATarget(GameTestHelper helper) {
        try (var scene = new SoundPaymentGameTests.Scene(helper)) {
            scene.prepare(helper, SoundKind.CUT);
            scene.warnings.clear();
            helper.assertTrue(!scene.press("detonate", null) && scene.warnings.isEmpty(),
                    "Detonating with no marks gave a warning");
            helper.assertTrue(SoundTraps.onBlock(scene.user, helper.absolutePos(new BlockPos(9, 1, 9))),
                    "Could not stamp the floor");
            var mark = SoundTraps.loaded(scene.user).getFirst();
            float stamina = scene.power.getStamina();
            scene.warnings.clear();
            var warning = Component.translatableWithFallback("rotp_inasilentway.message.no_target", "No target");
            helper.assertTrue(!scene.press("detonate", null) && scene.warnings.equals(List.of(warning))
                    && mark.isAlive() && SoundTraps.active(scene.user, mark) && scene.power.getStamina() == stamina
                    && scene.power.getAbilityCooldown("detonate") == 0 && scene.stand.getCurStandAction() == null,
                    "A mark without a target should report it once and stay available at no cost");
        }
        helper.succeed();
    }
}
