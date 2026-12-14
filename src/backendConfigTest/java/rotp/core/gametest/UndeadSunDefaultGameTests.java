package rotp.core.gametest;

import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.JojoModConfig;
import rotp.core.core.JojoMod;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class UndeadSunDefaultGameTests {
    private UndeadSunDefaultGameTests() {}

    @GameTest(template = "empty")
    public static void undeadMobsTakeSunDamageByDefault(GameTestHelper helper) {
        ModConfigSpec.ConfigValue<Boolean> setting = JojoModConfig.COMMON_SPEC.getValues()
                .get(List.of("Stand settings", "undeadMobsSunDamage"));
        helper.assertTrue(setting.getDefault(), "Non-player undead should take sunlight damage by default");
        helper.succeed();
    }
}
