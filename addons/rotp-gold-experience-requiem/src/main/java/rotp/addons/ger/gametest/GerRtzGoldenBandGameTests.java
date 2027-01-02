package rotp.addons.ger.gametest;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.client.GerRtzGoldenBand;

/** The numbers the golden band runs by; how it looks is an in-game check. */
@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerRtzGoldenBandGameTests {
    private GerRtzGoldenBandGameTests() {}

    @GameTest(template = "empty", batch = "ger_rtz_golden_band")
    public static void theBandRunsFromTheFeetAndHandsOverToTheFog(GameTestHelper helper) {
        List<String> wrong = new ArrayList<>();
        float end = GerRtzGoldenBand.RUN_TICKS;
        if (Math.abs(GerRtzGoldenBand.radiusBlocks(0.0F) - GerRtzGoldenBand.FIRST_BLOCKS) > 1.0E-4F
                || Math.abs(GerRtzGoldenBand.radiusBlocks(end) - GerRtzGoldenBand.LAST_BLOCKS) > 0.01F
                || Math.abs(GerRtzGoldenBand.radiusBlocks(end * 10.0F) - GerRtzGoldenBand.LAST_BLOCKS) > 0.01F) {
            wrong.add("it does not run from the feet to the haze at the horizon");
        }
        float lastGrowth = Float.MAX_VALUE;
        for (float age = 1.0F; age <= end; age++) {
            float growth = GerRtzGoldenBand.radiusBlocks(age) / GerRtzGoldenBand.radiusBlocks(age - 1.0F);
            if (!(growth > 1.0F) || growth >= lastGrowth
                    || GerRtzGoldenBand.arrived(age) < GerRtzGoldenBand.arrived(age - 1.0F)) {
                wrong.add("it stands still, turns back or gains speed at tick " + age);
            }
            lastGrowth = growth;
        }
        if (GerRtzGoldenBand.light(0.0F) != 0.0F || GerRtzGoldenBand.light(end / 2.0F) != 1.0F
                || GerRtzGoldenBand.light(end) != 0.0F || GerRtzGoldenBand.light(end * 10.0F) != 0.0F) {
            wrong.add("its light does not come and go with the run");
        }
        if (GerRtzGoldenBand.arrived(0.0F) != 0.0F || GerRtzGoldenBand.arrived(end) != 1.0F) {
            wrong.add("the fog is there before the band, or not whole when it has arrived");
        }
        helper.assertTrue(wrong.isEmpty(), "rtz/golden-band: " + String.join("; ", wrong));
        helper.succeed();
    }
}
