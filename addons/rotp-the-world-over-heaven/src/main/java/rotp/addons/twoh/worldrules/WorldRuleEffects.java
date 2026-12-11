package rotp.addons.twoh.worldrules;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Handler;
import rotp.core.api.time.LevelTimeRates;

public final class WorldRuleEffects {
    private static final ResourceLocation GROWTH = ResourceLocation.fromNamespaceAndPath("rotp_twoh", "world_rule_growth");
    private WorldRuleEffects() {}

    @EventBusSubscriber(modid = "rotp_twoh", bus = EventBusSubscriber.Bus.MOD)
    public static final class Setup {
        private Setup() {}

        @SubscribeEvent
        public static void registerRates(FMLCommonSetupEvent event) {
            event.enqueueWork(() -> LevelTimeRates.register(GROWTH, (level, channel) ->
                    channel == LevelTimeRates.Channel.RANDOM_TICKS && level instanceof ServerLevel server
                            && TwohWorldRules.enforcing(server) && TwohWorldRules.newest(server, Handler.TICK_RATE) != null
                            ? 3 : LevelTimeRates.NO_RATE));
        }
    }
}