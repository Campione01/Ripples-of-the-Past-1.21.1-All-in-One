package rotp.addons.ger.client;

import java.util.Set;

import rotp.core.api.client.render.AbilitySelectionVisualPolicies;
import rotp.core.api.client.render.ClientSkyRenderers;
import rotp.core.api.client.render.ObserverWorldRenderPolicies;
import rotp.core.api.client.render.ObserverWorldRenderPolicyProvider.Pass;
import rotp.core.api.client.render.TimeStopBackgroundOverrides;
import rotp.core.init.ModEntityTypes;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.client.GerRtzVfxSettings.Mode;
import rotp.addons.ger.client.evolution.EvolutionPicture;
import rotp.addons.ger.client.evolution.GerEvolutionClientSetup;
import rotp.addons.ger.client.evolution.GerEvolutionCrackLayer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;

@EventBusSubscriber(
        modid = GoldExperienceRequiemAddon.MOD_ID,
        bus = EventBusSubscriber.Bus.MOD,
        value = Dist.CLIENT)
public final class GoldExperienceRequiemClientEvents {
    private static final GerRtzCosmicSkyRenderer RTZ_COSMIC_SKY =
            new GerRtzCosmicSkyRenderer();
    private static boolean policiesRegistered;

    private GoldExperienceRequiemClientEvents() {}

    @SubscribeEvent
    public static void registerRenderers(
            EntityRenderersEvent.RegisterRenderers event) {
        registerClientPolicies();
        event.registerEntityRenderer(
                GoldExperienceRequiemAddon.GER_STAND_ENTITY.get(),
                GerStandRenderer::new);
        event.registerEntityRenderer(
                GoldExperienceRequiemAddon.BEAM_ENTITY.get(),
                GerBeamRenderer::new);
        event.registerEntityRenderer(
                GoldExperienceRequiemAddon.FIELD_ENTITY.get(),
                GerFieldRenderer::new);
    }

    /**
     * The evolution's cracks and the poses its effects read, on the core Gold Experience renderer (the arrow GE stabs
     * itself with is the real item in its hand, drawn by the core).
     */
    @SubscribeEvent
    @SuppressWarnings({"rawtypes", "unchecked"})
    public static void addLayers(
            EntityRenderersEvent.AddLayers event) {
        // Gold Experience uses the shared humanoid by default. Its dedicated entity can also be selected.
        for (var type : Set.of(ModEntityTypes.HUMANOID_STAND.get(), ModEntityTypes.GOLD_EXPERIENCE_STAND.get())) {
            EntityRenderer<?> renderer = event.getRenderer(type);
            if (renderer instanceof LivingEntityRenderer livingRenderer) {
                livingRenderer.addLayer(new GerEvolutionCrackLayer(livingRenderer));
            }
        }
        EntityRenderer<?> requiem = event.getRenderer(GoldExperienceRequiemAddon.GER_STAND_ENTITY.get());
        EvolutionPicture.useRequiemRenderer(requiem instanceof GerStandRenderer own ? own : null);
    }

    @SubscribeEvent
    public static void registerShaders(
            RegisterShadersEvent event) {
        GerRtzCosmicSkyRenderer.onRegisterShaders(event);
        GerRtzVoidShell.onRegisterShaders(event);
        GerEvolutionClientSetup.registerShaders(event);
    }

    @SubscribeEvent
    public static void registerGuiLayers(
            RegisterGuiLayersEvent event) {
        event.registerBelowAll(
                GoldExperienceRequiemAddon.id(
                        "rtz_golden_fog_shader_pack"),
                new GerRtzGoldenFogShaderPackLayer());
    }

    private static void registerClientPolicies() {
        if (policiesRegistered) {
            return;
        }
        policiesRegistered = true;
        GerEvolutionClientSetup.registerClientPolicies();
        AbilitySelectionVisualPolicies.register(
                GoldExperienceRequiemAddon.id("life_shot_selection"),
                GoldExperienceRequiemAddon::lifeShotSelectionTint);
        // The one background that outranks King Crimson's erase: the owner's rule.
        ClientSkyRenderers.register(
                GoldExperienceRequiemAddon.id(
                        "rtz_cosmic_sky"),
                ClientSkyRenderers.HIGHEST_PRIORITY,
                query -> GerRtzClientState.activeMode()
                                == Mode.TIME_ERASE
                        ? RTZ_COSMIC_SKY
                        : null);
        ObserverWorldRenderPolicies.register(
                GoldExperienceRequiemAddon.id(
                        "rtz_cosmic_sky_terrain"),
                context -> GerRtzClientState.hidesTerrain()
                        ? Set.of(Pass.TERRAIN)
                        : Set.of());
        // The owner, R773: an invasion's cosmos is the stop's background in place of its own, never an absolute stop's.
        TimeStopBackgroundOverrides.register(
                GoldExperienceRequiemAddon.id(
                        "invasion_cosmos"),
                GerInvasionClientState::replacesStopBackground);
    }
}
