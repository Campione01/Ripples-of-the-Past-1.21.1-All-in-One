package rotp.addons.oasis.client;

import java.util.OptionalInt;
import java.util.Set;

import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.resources.PlayerSkin;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.ability.SoftenGroundAbility;
import rotp.addons.oasis.entity.OasisControllerEntity;
import rotp.core.api.client.animation.AddonPlayerAnimations;
import rotp.core.api.client.render.AbilitySelectionVisualPolicies;
import rotp.core.api.client.render.ClothesLookPolicies;
import rotp.core.api.client.render.PlayerBaseModelVisibilityPolicies;
import rotp.core.api.client.render.ScopedPlayerModelVisibility.Part;
import rotp.core.client.ClientGlobals;
import rotp.core.client.entityrender.entities.BlockShardRenderer;
import rotp.core.client.entityrender.entities.NoopEntityRenderer;

@EventBusSubscriber(modid = OasisAddon.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class OasisClient {
    private static final Set<Part> OUTER_SKIN = Set.of(
            Part.HAT, Part.JACKET, Part.LEFT_SLEEVE, Part.RIGHT_SLEEVE, Part.LEFT_PANTS, Part.RIGHT_PANTS);
    /** As White Album shows a switch that is on. */
    private static final int SWITCHED_ON = 0xFF00FF00;

    private OasisClient() {}

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> AddonPlayerAnimations.register(OasisAddon.id("wearer"), WearerPoses::of));
        if (ModList.get().isLoaded("epicfight")) {
            event.enqueueWork(OasisEpicFightCompat::register);
        }
    }

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(OasisAddon.CONTROLLER.get(), NoopEntityRenderer::new);
        event.registerEntityRenderer(OasisAddon.SPAT_STONE.get(), BlockShardRenderer::new);
        event.registerEntityRenderer(OasisAddon.STONE_SPIKE.get(), StoneSpikeRenderer::new);
        AbilitySelectionVisualPolicies.register(OasisAddon.id("soft_ground_on"), query -> {
            OasisControllerEntity stand = query.power() != null && query.ability() instanceof SoftenGroundAbility
                    ? OasisAddon.controller(query.power().getUser()) : null;
            return stand != null && stand.isGroundSoft() ? OptionalInt.of(SWITCHED_ON) : OptionalInt.empty();
        });
        PlayerBaseModelVisibilityPolicies.register(OasisAddon.id("outer_skin"),
                query -> ClientGlobals.canSeeStands && OasisAddon.controller(query.player()) != null ? OUTER_SKIN : Set.of());
        ClothesLookPolicies.registerCover(OasisAddon.id("suit"), OasisSuitLayer::coveredClothes);
    }

    @SubscribeEvent
    public static void registerLayers(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(OasisSuitModel.WIDE, () -> OasisSuitModel.create(false, false));
        event.registerLayerDefinition(OasisSuitModel.SLIM, () -> OasisSuitModel.create(true, false));
        event.registerLayerDefinition(OasisSuitModel.WIDE_UNDER_LEGGINGS, () -> OasisSuitModel.create(false, true));
        event.registerLayerDefinition(OasisSuitModel.SLIM_UNDER_LEGGINGS, () -> OasisSuitModel.create(true, true));
        event.registerLayerDefinition(OasisSuitModel.WIDE_LAYERED, () -> OasisSuitModel.createLayered(false));
        event.registerLayerDefinition(OasisSuitModel.SLIM_LAYERED, () -> OasisSuitModel.createLayered(true));
        event.registerLayerDefinition(OasisSuitModel.WIDE_MUD, () -> OasisSuitModel.createMud(false));
        event.registerLayerDefinition(OasisSuitModel.SLIM_MUD, () -> OasisSuitModel.createMud(true));
    }

    @SubscribeEvent
    public static void addLayers(EntityRenderersEvent.AddLayers event) {
        for (PlayerSkin.Model skin : event.getSkins()) {
            if (event.getSkin(skin) instanceof PlayerRenderer renderer) {
                renderer.addLayer(new OasisSuitLayer(renderer, event.getEntityModels(), skin == PlayerSkin.Model.SLIM));
            }
        }
    }
}
