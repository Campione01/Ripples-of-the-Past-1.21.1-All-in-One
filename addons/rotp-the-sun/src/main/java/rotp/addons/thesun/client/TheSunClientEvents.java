package rotp.addons.thesun.client;

import rotp.core.api.client.render.ClientSkyPresentationProviders;

import rotp.addons.thesun.TheSunAddon;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.FogType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ViewportEvent;

@EventBusSubscriber(
        modid = TheSunAddon.MOD_ID,
        value = Dist.CLIENT)
public final class TheSunClientEvents {
    static {
        ClientSkyPresentationProviders.register(
                ResourceLocation.fromNamespaceAndPath(
                        TheSunAddon.MOD_ID, "day_sky"),
                TheSunDaylightController::presentation);
    }

    private TheSunClientEvents() {}

    @SubscribeEvent
    public static void onFogColor(
            ViewportEvent.ComputeFogColor event) {
        if (!TheSunDaylightController.isActive()) {
            return;
        }
        // Vanilla has already applied fluid colours, status effects and void darkening.
        Camera camera = event.getCamera();
        if (camera.getFluidInCamera() != FogType.NONE) {
            return;
        }
        if (camera.getEntity() instanceof LivingEntity living
                && (living.hasEffect(MobEffects.BLINDNESS) || living.hasEffect(MobEffects.DARKNESS))) {
            return;
        }
        ClientLevel level = Minecraft.getInstance().level;
        if (level != null && ((float) camera.getPosition().y - level.getMinBuildHeight())
                * level.getLevelData().getClearColorScale() < 1.0F) {
            return;
        }
        event.setRed(TheSunDaylightController.skyRed(
                event.getRed()));
        event.setGreen(TheSunDaylightController.skyGreen(
                event.getGreen()));
        event.setBlue(TheSunDaylightController.skyBlue(
                event.getBlue()));
    }

}
