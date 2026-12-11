package rotp.addons.twoh;

import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingBreatheEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.JojoModConfig;
import rotp.core.api.stand.StandOxygenTanks;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohOxygenTankGameTests {
    private TwohOxygenTankGameTests() {}

    @GameTest(template = "empty", batch = "twoh_oxygen")
    public static void a42SummonedTwohUsesLemonGoldOxygenTank(GameTestHelper helper) {
        var type = TheWorldOverHeavenAddon.TWOH.get();
        helper.assertValueEqual(StandOxygenTanks.bubbleColor(type.getId()).orElse(-1), 0xF3DB35,
                "TWOH's registered oxygen bubble color");

        ModConfigSpec.ConfigValue<Integer> setting = JojoModConfig.COMMON_SPEC.getValues()
                .get(List.of("Stand settings", "standOxygenTankTicks"));
        int previous = setting.get();
        int capacity = setting.getDefault();
        try {
            setting.set(capacity);
            var player = new TwohMockPlayer(helper);
            var power = PowerClass.STAND.attachGet(player);
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).applied()
                    && type.summon(player, power), "TWOH fixture failed");
            player.setAirSupply(player.getMaxAirSupply());
            NeoForge.EVENT_BUS.post(new LivingBreatheEvent(player, true, 0, 4));

            var tank = power.getStandOxygenTank();
            helper.assertTrue(tank.isActive() && tank.max() == capacity && tank.air() == capacity,
                    "Summoned TWOH must start with a full oxygen tank");
            helper.assertValueEqual(tank.color(), 0xF3DB35, "Summoned TWOH's oxygen bubble color");
        } finally {
            setting.set(previous);
        }
        helper.succeed();
    }
}
