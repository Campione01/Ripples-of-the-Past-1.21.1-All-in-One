package rotp.addons.mandom;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.config.editor.AddonConfigCatalog;

/**
 * The owner: how often something is found can be set. The find comes out of the real chest, with every chance roll held at
 * one number: just under the chance it is there, just over it is not.
 */
@GameTestHolder(MandomAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MandomLootGameTests {
    private MandomLootGameTests() {}

    @GameTest(template = "empty", templateNamespace = MandomAddon.MOD_ID, timeoutTicks = 20)
    public static void theClocksChanceInOutpostsIsASetting(GameTestHelper helper) {
        check(helper, "outpostClockChance", 30, BuiltInLootTables.PILLAGER_OUTPOST);
        helper.succeed();
    }

    @SuppressWarnings("unchecked")
    private static void check(GameTestHelper helper, String key, double today, ResourceKey<LootTable> chest) {
        var row = AddonConfigCatalog.server().get(MandomAddon.MOD_ID + "/" + key);
        helper.assertTrue(row != null, "The settings screen has no row " + key);
        var setting = (ModConfigSpec.ConfigValue<Double>) row.value();
        helper.assertTrue(setting.getDefault() == today && setting.get() == today, key + " is not today's " + today);
        helper.assertTrue(setting.getSpec().restartType() == ModConfigSpec.RestartType.NONE, key + " waits for a restart");
        try {
            for (double percent : new double[] {today, today / 4, 60, 0, 100}) {
                setting.set(percent);
                float chance = (float) (percent / 100);
                helper.assertTrue(chance <= 0 || finds(helper, chest, Math.min(chance * 0.999F, Math.nextDown(1.0F))) == 1,
                        key + " at " + percent + " %: nothing just under the chance");
                helper.assertTrue(chance >= 1 || finds(helper, chest, chance * 1.001F) == 0,
                        key + " at " + percent + " %: a find just over the chance");
            }
        }
        finally {
            // memory only: the config file is never saved here
            setting.set(today);
        }
    }

    private static long finds(GameTestHelper helper, ResourceKey<LootTable> chest, float roll) {
        var params = new LootParams.Builder(helper.getLevel()).withParameter(LootContextParams.ORIGIN, Vec3.ZERO)
                .create(LootContextParamSets.CHEST);
        return helper.getLevel().getServer().reloadableRegistries().getLootTable(chest)
                .getRandomItems(params, new LegacyRandomSource(1L) {
                    @Override public float nextFloat() { return roll; }
                }).stream().filter(stack -> stack.is(MandomAddon.RINGO_CLOCK.get())).count();
    }
}
