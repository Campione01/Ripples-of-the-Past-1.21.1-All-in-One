package rotp.addons.ger.client;

import java.util.function.BooleanSupplier;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.common.ModConfigSpec;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.client.GerRtzVfxSettings.Mode;
import rotp.core.api.client.render.AbilityHotbarVisibility;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.AbilityId;

@EventBusSubscriber(modid = GoldExperienceRequiemAddon.MOD_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class GerClientConfig {
    public static final ModConfigSpec SPEC;
    static final ModConfigSpec.EnumValue<Mode> NORMAL_LOOK;
    static final ModConfigSpec.EnumValue<Mode> TIME_ERASE_LOOK;

    public static final ModConfigSpec.BooleanValue SHOW_EJECT_ARROW_ABILITY;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.comment("How Return to Zero looks on this client.")
                .push("returnToZeroLook");
        NORMAL_LOOK = builder
                .comment("An ordinary Return to Zero: NORMAL, TIME_ERASE or OFF.")
                .defineEnum("normalLook", Mode.NORMAL);
        TIME_ERASE_LOOK = builder
                .comment("Return to Zero against a time erase: NORMAL, TIME_ERASE or OFF.")
                .defineEnum("timeEraseLook", Mode.TIME_ERASE);
        builder.pop();
        SHOW_EJECT_ARROW_ABILITY = builder
                .comment("Show Eject the Arrow on the skill bar and ability wheel. Its key still works when hidden.")
                .define("showEjectArrowAbility", true);
        SPEC = builder.build();
    }

    private GerClientConfig() {}

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        registerHotbarVisibility(SHOW_EJECT_ARROW_ABILITY);
    }

    public static void registerHotbarVisibility(BooleanSupplier shown) {
        AbilityId eject = new AbilityId(PowerClass.STAND, GoldExperienceRequiemAddon.GER_STAND.getId(),
                GoldExperienceRequiemAddon.GER_EJECT_ARROW_NAME);
        AbilityHotbarVisibility.register(eject, shown);
    }
}
