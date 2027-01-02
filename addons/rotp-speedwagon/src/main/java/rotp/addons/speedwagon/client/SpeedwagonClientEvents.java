package rotp.addons.speedwagon.client;

import rotp.addons.speedwagon.SpeedwagonAddon;
import rotp.core.client.ui.hud_layout.HudAnchor;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_layout.HudSpec;
import rotp.core.client.ui.hud_layout.HudStack;
import rotp.core.client.ui.hud_layout.HudTier;
import rotp.core.client.ui.hud_power.PowerHud;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

@EventBusSubscriber(
        modid = SpeedwagonAddon.MOD_ID,
        value = Dist.CLIENT,
        bus = EventBusSubscriber.Bus.MOD)
public final class SpeedwagonClientEvents {
    private static final ResourceLocation HENCHMAN_TEXTURE =
            SpeedwagonAddon.id(
                    "textures/entity/biped/henchman.png");
    private static final ResourceLocation HENCHMAN2_TEXTURE =
            SpeedwagonAddon.id(
                    "textures/entity/biped/henchman2.png");
    private static final ResourceLocation INSTRUCTOR_TEXTURE =
            SpeedwagonAddon.id(
                    "textures/entity/biped/instructor.png");

    private SpeedwagonClientEvents() {}

    public static void registerConfigScreen(ModContainer modContainer) {
        modContainer.registerExtensionPoint(
                IConfigScreenFactory.class, ConfigurationScreen::new);
    }

    @SubscribeEvent
    public static void registerRenderers(
            EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(
                SpeedwagonAddon.HENCHMAN.get(),
                context -> new SpeedwagonNpcRenderer<>(
                        context, HENCHMAN_TEXTURE));
        event.registerEntityRenderer(
                SpeedwagonAddon.HENCHMAN2.get(),
                context -> new SpeedwagonNpcRenderer<>(
                        context, HENCHMAN2_TEXTURE));
        event.registerEntityRenderer(
                SpeedwagonAddon.INSTRUCTOR.get(),
                context -> new SpeedwagonNpcRenderer<>(
                        context, INSTRUCTOR_TEXTURE));
    }

    @SubscribeEvent
    public static void registerHud(
            RegisterGuiLayersEvent event) {
        event.registerAboveAll(
                SpeedwagonAddon.id("speedwagon_energy"),
                new SpeedwagonEnergyHud());
        HudLayout.register(HudSpec.builder(SpeedwagonEnergyHud.ID, SpeedwagonAddon.MOD_ID)
                .anchor(HudAnchor.TOP_LEFT).stack(HudStack.TOP_LEFT, HudTier.PERSISTENT).tags("power:speedwagon")
                .box(frame -> SpeedwagonEnergyHud.box(
                        SpeedwagonEnergyHud.numberWidth(frame.textWidth(SpeedwagonEnergyHud.NUMBER_SAMPLE)), frame.width()))
                .visible(SpeedwagonEnergyHud::shown).relevant(SpeedwagonEnergyHud::shown)
                .preview((graphics, frame, box) -> SpeedwagonEnergyHud.preview(graphics)).build());
    }

    // last: the core makes its HUD in this same event
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void registerHeldEnergy(
            RegisterGuiLayersEvent event) {
        PowerHud.abilityHUDInstance.addHeldEnergy(SpeedwagonEnergyHud.held());
    }
}
