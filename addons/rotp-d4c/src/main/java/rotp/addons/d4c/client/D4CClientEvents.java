package rotp.addons.d4c.client;

import java.util.OptionalInt;

import rotp.core.api.client.render.AbilityHotbarVisibility;
import rotp.core.api.client.render.AbilitySelectionVisualPolicies;
import rotp.core.api.power.NightVisionAbility;
import rotp.core.api.stand.StandUserSize;
import rotp.core.client.input.InputHandler;
import rotp.core.client.input.controlscheme.VariationKey;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.subsystems.target.ActionTargetRange;

import rotp.addons.d4c.D4CAddon;
import rotp.addons.d4c.D4CParallelItemService;
import rotp.addons.d4c.D4CPhase2BSpec;
import rotp.addons.d4c.D4CRuntimeRules;
import rotp.addons.d4c.D4CSelectionPredicates;
import rotp.addons.d4c.D4CSaintCorpse;
import rotp.addons.d4c.entity.D4CMinionEntity;
import rotp.addons.d4c.item.D4CColtItem;
import rotp.addons.d4c.item.SaintCorpseReplicaItem;
import rotp.addons.d4c.network.CorpseLightUsePayload;
import rotp.addons.d4c.network.D4CPayloads;
import rotp.addons.d4c.travel.D4CParallelLevels;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = D4CAddon.MOD_ID, value = Dist.CLIENT)
public final class D4CClientEvents {
    // 1.16 onFogColors: pink fog in the parallel world
    static final float PARALLEL_FOG_RED = 1.0F;
    static final float PARALLEL_FOG_GREEN = 0.7F;
    static final float PARALLEL_FOG_BLUE = 0.9F;

    private D4CClientEvents() {}

    @SubscribeEvent
    public static void tintParallelWorldFog(
            ViewportEvent.ComputeFogColor event) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != null && D4CParallelLevels.isParallel(
                level.dimension().location())) {
            event.setRed(PARALLEL_FOG_RED);
            event.setGreen(PARALLEL_FOG_GREEN);
            event.setBlue(PARALLEL_FOG_BLUE);
        }
    }

    @SubscribeEvent
    public static void clientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            ItemProperties.register(
                    D4CAddon.COLT_CUSTOM.get(),
                    D4CAddon.id("reloading"),
                    (stack, level, entity, seed) ->
                            D4CColtItem.reloadProgress(stack));
            ItemProperties.register(
                    D4CAddon.COLT_CUSTOM.get(),
                    D4CAddon.id("shooting"),
                    (stack, level, entity, seed) ->
                            D4CColtItem.shootingProgress(stack));
            // a replica shows the part it imitates
            ItemProperties.register(
                    D4CAddon.SAINT_CORPSE_REPLICA.get(),
                    D4CAddon.id("replica_part"),
                    (stack, level, entity, seed) ->
                            SaintCorpseReplicaItem.partIndex(stack));
            for (var portal : new net.minecraft.world.level.block.Block[] {
                    D4CAddon.PARALLEL_WORLD_PORTAL.get(),
                    D4CAddon.NETHER_PORTAL.get(),
                    D4CAddon.END_PORTAL.get(),
                    D4CAddon.OVERWORLD_PORTAL.get(),
                    D4CAddon.ATUM_PORTAL.get(),
                    D4CAddon.DEEP_DARK_PORTAL.get(),
                    D4CAddon.LOST_CITY_PORTAL.get(),
                    D4CAddon.SKYLIGHT_FOREST_PORTAL.get(),
                    D4CAddon.TWILIGHT_FOREST_PORTAL.get()}) {
                ItemBlockRenderTypes.setRenderLayer(
                        portal, RenderType.translucent());
            }
        });
        // the sight is Love Train's, and so is its switch beside Light Wall
        AbilityHotbarVisibility.register(new AbilityId(PowerClass.STAND, D4CAddon.D4C.getId(), NightVisionAbility.NAME), () -> {
            var player = Minecraft.getInstance().player;
            return player != null && player.hasEffect(D4CAddon.LOVE_TRAIN);
        });
    }

    @SubscribeEvent
    public static void registerRenderers(
            EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(
                D4CAddon.D4C_ENTITY.get(),
                D4CStandRenderer::new);
        event.registerEntityRenderer(
                D4CAddon.SUMMONED_PLAYER.get(),
                D4CMinionRenderer::new);
        event.registerEntityRenderer(
                D4CAddon.ANNIHILATION_CLONE.get(),
                D4CCloneRenderer::new);
        event.registerEntityRenderer(
                D4CAddon.ANNIHILATION_PLAYER_CLONE.get(),
                D4CCloneRenderer::new);
        event.registerEntityRenderer(
                D4CAddon.COLT_BULLET.get(),
                D4CColtBulletRenderer::new);
        event.registerEntityRenderer(
                D4CAddon.FLAG.get(),
                D4CFlagRenderer::new);
        event.registerEntityRenderer(
                D4CAddon.SUMMON_KICK_ENTITY.get(),
                D4CSummonKickRenderer::new);
        event.registerEntityRenderer(
                D4CAddon.SUMMON_KICK_FLAG.get(),
                D4CFlagRenderer::new);
        event.registerEntityRenderer(
                D4CAddon.CORPSE_REMAINS.get(),
                D4CCorpseRemainsRenderer::new);
        D4CPayloads.installClientOpenHandler(
                D4CClientPayloads::openDimensionSelector);
        D4CPayloads.installClientMinionAiSelectorHandler(
                D4CClientPayloads::openMinionAiSelector);
        D4CPayloads.installClientChargeSnapshotHandler(D4CLoveTrainClientPresentation::acceptChargeSnapshot);
        D4CPayloads.installClientLoveTrainHandler(
                D4CLoveTrainClientPresentation::accept);
        D4CPayloads.installClientDevilPalmMarkerHandler(
                D4CSaintCorpseClient::acceptDevilPalmMarker);
    }

    @SubscribeEvent
    public static void registerLayerDefinitions(
            EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(
                D4CFlagModel.LAYER,
                D4CFlagModel::createBodyLayer);
    }

    @SubscribeEvent
    public static void registerGuiLayers(
            RegisterGuiLayersEvent event) {
        AbilitySelectionVisualPolicies.register(
                D4CAddon.id("phase2b_selection"),
                query -> {
                    String abilityName = query.ability().getAbilityId().nameInMoveset();
                    LivingEntity user = query.power() != null
                            ? query.power().getUser()
                            : null;
                    int ownedMinions = "summon_player_minion".equals(abilityName) && user != null
                            ? countOwnedMinions(user)
                            : 0;
                    boolean aimedOwnedMinion = "swap_with_minion".equals(abilityName) && user != null
                            && hasAimedOwnedMinion(user);
                    return D4CSelectionPredicates.donorGreenSelection(
                                    abilityName,
                                    ownedMinions,
                                    aimedOwnedMinion,
                                    query.conditionCheck()
                                            .isPositive())
                            ? OptionalInt.of(0xFF00FF00)
                            : OptionalInt.empty();
                });
        event.registerAboveAll(
                D4CAddon.id("sandstorm"),
                new D4CSandstormOverlay());
    }

    @SubscribeEvent
    public static void useCorpseLight(PlayerInteractEvent.RightClickEmpty event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (event.getEntity() == minecraft.player && event.getHand() == InteractionHand.MAIN_HAND
                && event.getEntity().getMainHandItem().isEmpty() && event.getEntity().getOffhandItem().isEmpty()
                && corpseLightAvailable(minecraft)
                && InputHandler.getInstance().isVariationKeyHeld()) {
            PacketDistributor.sendToServer(CorpseLightUsePayload.INSTANCE);
        }
    }

    @SubscribeEvent
    public static void showCorpseLightControl(ItemTooltipEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (D4CSaintCorpse.isCorpse(event.getItemStack()) && corpseLightAvailable(minecraft)) {
            event.getToolTip().add(Component.translatable("item.rotp_d4c.saint_corpse.light_hint",
                    VariationKey.displayName(), minecraft.options.keyUse.getTranslatedKeyMessage())
                    .withStyle(ChatFormatting.GRAY));
        }
    }

    private static boolean corpseLightAvailable(Minecraft minecraft) {
        var connection = minecraft.getConnection();
        return connection != null && connection.hasChannel(CorpseLightUsePayload.TYPE);
    }

    @SubscribeEvent
    public static void addParallelOriginTooltip(
            ItemTooltipEvent event) {
        if (D4CParallelItemService.hasParallelOriginTag(
                event.getItemStack())) {
            event.getToolTip().add(
                    Component.translatable(
                                    "rotp_d4c.tooltip.parallel_world_origin")
                            .withStyle(
                                    ChatFormatting.DARK_PURPLE,
                                    ChatFormatting.ITALIC));
        }
    }

    private static int countOwnedMinions(
            LivingEntity user) {
        return user.level().getEntitiesOfClass(
                        D4CMinionEntity.class,
                        user.getBoundingBox().inflate(
                                D4CPhase2BSpec.MINION_RADIUS),
                        minion -> minion.isAlive()
                                && minion.isOwnedBy(
                                        user.getUUID()))
                .size();
    }

    private static boolean hasAimedOwnedMinion(
            LivingEntity user) {
        double range = 20.0D * StandUserSize.stand(user).rangeScale();
        LivingEntity looker = ActionTargetRange.standLooker(user);
        Vec3 origin = looker.position();
        Vec3 look = looker.getLookAngle();
        AABB bounds = user.getBoundingBox().inflate(range);
        return user.level().getEntitiesOfClass(
                        D4CMinionEntity.class,
                        bounds,
                        minion -> {
                            Vec3 difference =
                                    minion.position()
                                            .subtract(origin);
                            return minion.isAlive()
                                    && minion.isOwnedBy(
                                            user.getUUID())
                                    && D4CRuntimeRules.inSwapCone(look.x, look.y, look.z,
                                            difference.x, difference.y, difference.z);
                        })
                .size() > 0;
    }

    @SubscribeEvent
    public static void registerParticles(
            RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(
                D4CAddon.GOLDEN_LIGHT_PILLAR.get(),
                D4CParticle.GoldenLightPillarProvider::new);
        event.registerSpriteSet(
                D4CAddon.SHORT_GOLDEN_LIGHT_PILLAR.get(),
                D4CParticle.ShortGoldenLightPillarProvider::new);
        event.registerSpriteSet(
                D4CAddon.ANNIHILATE.get(),
                D4CParticle.AnnihilateProvider::new);
        event.registerSpriteSet(
                D4CAddon.LIGHT_BALL.get(),
                D4CParticle.LightBallProvider::new);
        event.registerSpriteSet(
                D4CAddon.WIDE_GOLDEN_LIGHT_PILLAR.get(),
                D4CParticle.WideGoldenLightPillarProvider::new);
        event.registerSpriteSet(
                D4CAddon.GOLD_LIGHT.get(),
                D4CParticle.GoldLightProvider::new);
        event.registerSpriteSet(
                D4CAddon.DEVIL_SKY.get(),
                D4CParticle.DevilSkyProvider::new);
        event.registerSpriteSet(
                D4CAddon.SKULLHEAD.get(),
                D4CParticle.SkullHeadProvider::new);
    }
}
