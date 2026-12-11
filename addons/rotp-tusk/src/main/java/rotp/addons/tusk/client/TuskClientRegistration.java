package rotp.addons.tusk.client;

import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.resources.PlayerSkin;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.client.act1.TuskNailLayer;
import rotp.addons.tusk.client.particle.GoldImpactParticle;
import rotp.addons.tusk.client.particle.GoldenNailRingParticle;
import rotp.addons.tusk.client.particle.HoleVortexParticle;
import rotp.addons.tusk.client.particle.NailHoleParticle;
import rotp.addons.tusk.client.particle.SteelSpinTrailParticle;
import rotp.addons.tusk.client.render.TuskRenderer;
import rotp.addons.tusk.client.render.nail.HoleBodyRenderer;
import rotp.addons.tusk.client.render.nail.NailAirBladeRenderer;
import rotp.addons.tusk.client.render.nail.NailHoleRenderer;
import rotp.addons.tusk.client.render.nail.NailRenderer;

/** Renderers, the player nail layer and the particle providers (0.8.0 ClientInit). */
@EventBusSubscriber(modid = TuskAddon.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class TuskClientRegistration {
    private TuskClientRegistration() {}

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(TuskAddon.TUSK_ENTITY.get(), TuskRenderer::new);
        event.registerEntityRenderer(TuskAddon.NAIL_ENTITY.get(), NailRenderer::new);
        event.registerEntityRenderer(TuskAddon.NAIL_HOLE_ENTITY.get(), NailHoleRenderer::new);
        event.registerEntityRenderer(TuskAddon.HOLE_BODY_ENTITY.get(), HoleBodyRenderer::new);
        event.registerEntityRenderer(TuskAddon.NAIL_AIR_BLADE_ENTITY.get(), NailAirBladeRenderer::new);
    }

    @SubscribeEvent
    public static void addLayers(EntityRenderersEvent.AddLayers event) {
        for (PlayerSkin.Model model : event.getSkins()) {
            if (event.getSkin(model) instanceof PlayerRenderer renderer) {
                renderer.addLayer(new TuskNailLayer(renderer));
            }
        }
    }

    @SubscribeEvent
    public static void registerParticles(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(TuskAddon.STEEL_SPIN_TRAIL.get(), SteelSpinTrailParticle.Provider::new);
        event.registerSpriteSet(TuskAddon.GOLDEN_NAIL_RING.get(),
                sprites -> new GoldenNailRingParticle.Provider(sprites, true, false));
        event.registerSpriteSet(TuskAddon.EXECUTION_EXIT_RING.get(),
                sprites -> new GoldenNailRingParticle.Provider(sprites, true, true));
        event.registerSpriteSet(TuskAddon.BLUE_NAIL_RING.get(),
                sprites -> new GoldenNailRingParticle.Provider(sprites, false, false));
        event.registerSpriteSet(TuskAddon.HOLE_VORTEX.get(), HoleVortexParticle.Provider::new);
        event.registerSpriteSet(TuskAddon.GOLD_IMPACT_A.get(), GoldImpactParticle.Provider::new);
        event.registerSpriteSet(TuskAddon.GOLD_IMPACT_B.get(), GoldImpactParticle.Provider::new);
        event.registerSpriteSet(TuskAddon.GOLD_IMPACT_C.get(), GoldImpactParticle.Provider::new);
        event.registerSpriteSet(TuskAddon.NAIL_HOLE.get(), NailHoleParticle.Provider::new);
    }
}
