package rotp.addons.oasis.client;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import javax.annotation.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.entity.OasisControllerEntity;
import rotp.core.api.client.render.WornPose;
import rotp.core.client.ClientGlobals;
import rotp.core.client.entityanim.PreFrameEntityAnimCalc;
import rotp.core.client.entityanim.barrage.BarrageSwings;
import rotp.core.client.entityrender.stand.StandVisualContext;
import rotp.core.client.firstperson.FirstPersonModelLayer;
import rotp.core.client.rendertype.AlphaMultiBufferSource;
import rotp.core.client.rendertype.ModRenderTypes;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.mechanics.clothes.itemdata.ClothesSlotType;

/** The suit on its wearer, limb on limb with the pose the body is drawn in, and on the bare arm of the first person view. */
public final class OasisSuitLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>>
        implements FirstPersonModelLayer {
    private static final ResourceLocation SUIT = OasisAddon.id("textures/entity/stand/oasis.png");
    private static final ResourceLocation SUIT_SLIM = OasisAddon.id("textures/entity/stand/oasis_slim.png");

    private final OasisSuitModel<AbstractClientPlayer> sewn;
    private final OasisSuitModel<AbstractClientPlayer> sewnUnderLeggings;
    private final OasisSuitModel<AbstractClientPlayer> layered;
    private final OasisSuitModel<AbstractClientPlayer> mud;
    private final boolean slim;

    public OasisSuitLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent,
            EntityModelSet models, boolean slim) {
        super(parent);
        this.slim = slim;
        sewn = new OasisSuitModel<>(models.bakeLayer(slim ? OasisSuitModel.SLIM : OasisSuitModel.WIDE), slim);
        sewnUnderLeggings = new OasisSuitModel<>(
                models.bakeLayer(slim ? OasisSuitModel.SLIM_UNDER_LEGGINGS : OasisSuitModel.WIDE_UNDER_LEGGINGS), slim);
        layered = new OasisSuitModel<>(models.bakeLayer(slim ? OasisSuitModel.SLIM_LAYERED : OasisSuitModel.WIDE_LAYERED), slim);
        mud = new OasisSuitModel<>(models.bakeLayer(slim ? OasisSuitModel.SLIM_MUD : OasisSuitModel.WIDE_MUD), slim);
    }

    record Look(OasisControllerEntity stand, StandVisualContext context) {}

    /** @return null where no suit is to be seen */
    @Nullable
    static Look look(LivingEntity wearer, float partialTick) {
        if (!ClientGlobals.canSeeStands || wearer.isInvisible() || wearer.isSpectator()) {
            return null;
        }
        OasisControllerEntity stand = OasisAddon.controller(wearer);
        if (stand == null || stand.clientStuff == null) {
            return null;
        }
        float alpha = stand.clientStuff.getAlpha(stand, partialTick);
        StandVisualContext world = StandVisualContext.world(stand, alpha);
        // The player's Stand transparency does not reach it, or skin and clothes would show through.
        StandVisualContext context = new StandVisualContext(alpha, 1, Mth.clamp(alpha, 0, 1),
                world.ownStand(), world.classicObstruction(), world.classicOutline());
        return context.effectiveAlpha() > 0 ? new Look(stand, context) : null;
    }

    /** The suit covers the whole body, but nothing yet while it still comes or goes. */
    static Set<ClothesSlotType> coveredClothes(LivingEntity wearer, boolean firstPerson) {
        Look look = wearer instanceof AbstractClientPlayer ? look(wearer, 1) : null;
        return look == null || look.context().lifecycleAlpha() < 1 ? Set.of() : EnumSet.allOf(ClothesSlotType.class);
    }

    static ResourceLocation picture(Look look, boolean slim) {
        ResourceLocation texture = slim ? SUIT_SLIM : SUIT;
        StandSkin skin = StandSkinsLoader.getInstance().getSkin(look.stand());
        return skin != null ? skin.getTexture(texture) : texture;
    }

    /** Our own suit is sewn. Any other skin is drawn as a player's is and has its shapes in its second layer. */
    private OasisSuitModel<AbstractClientPlayer> suit(Look look, boolean leggings) {
        StandSkin skin = StandSkinsLoader.getInstance().getSkin(look.stand());
        return skin != null && !skin.isDefault ? layered : leggings ? sewnUnderLeggings : sewn;
    }

    private RenderType cloth(Look look) {
        return ModRenderTypes.standTranslucent(picture(look, slim), look.context().classicOutline());
    }

    private static VertexConsumer buffer(MultiBufferSource buffer, Look look, RenderType type, float alpha) {
        return AlphaMultiBufferSource.wrap(buffer, look.context().effectiveAlpha() * alpha).getBuffer(type);
    }

    private static void wear(PlayerModel<AbstractClientPlayer> body, PlayerModel<AbstractClientPlayer> suit, boolean leggings) {
        WornPose.copy(body, suit);
        suit.hat.visible = suit.head.visible = body.head.visible;
        suit.jacket.visible = suit.body.visible = body.body.visible;
        suit.rightSleeve.visible = suit.rightArm.visible = body.rightArm.visible;
        suit.leftSleeve.visible = suit.leftArm.visible = body.leftArm.visible;
        suit.rightLeg.visible = body.rightLeg.visible;
        suit.leftLeg.visible = body.leftLeg.visible;
        // Leggings stand 0.4 off a leg, a second layer 0.45: it would come through.
        suit.rightPants.visible = body.rightLeg.visible && !leggings;
        suit.leftPants.visible = body.leftLeg.visible && !leggings;
    }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource buffer, int light, AbstractClientPlayer wearer, float limbSwing,
            float limbSwingAmount, float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
        Look look = look(wearer, partialTick);
        if (look == null) {
            return;
        }
        PlayerModel<AbstractClientPlayer> body = getParentModel();
        // As the game asks before it draws a piece of armour.
        boolean leggings = wearer.getItemBySlot(EquipmentSlot.LEGS).getItem() instanceof ArmorItem piece
                && piece.getEquipmentSlot() == EquipmentSlot.LEGS;
        OasisSuitModel<AbstractClientPlayer> suit = suit(look, leggings);
        wear(body, suit, leggings);
        RenderType clothType = cloth(look);
        VertexConsumer cloth = buffer(buffer, look, clothType, 1);
        int overlay = LivingEntityRenderer.getOverlayCoords(wearer, 0);
        suit.renderToBuffer(poseStack, cloth, light, overlay, 0xFFFFFFFF);

        // The barrage is a clip of the wearer's own body, and so are the arms it leaves in the air.
        BarrageSwings swings = PreFrameEntityAnimCalc.getBarrageSwings(wearer);
        if (swings != null && swings.hasSmthToRender()) {
            for (BarrageSwings.BarrageSwing swing : swings.barrageSwings) {
                swing.poseAndRender(suit, poseStack, cloth, light, overlay, 0xFFFFFFFF, headPitch);
            }
        }

        List<GuardMud> films = GuardMud.on(look.stand(), wearer, partialTick);
        if (!films.isEmpty()) {
            wear(body, mud, leggings);
            ModRenderTypes.drawLayersOver(clothType, () -> films.forEach(film -> mud.renderToBuffer(poseStack,
                    buffer(buffer, look, RenderType.entityTranslucent(film.picture()), film.alpha()), light, overlay, 0xFFFFFFFF)));
        }
    }

    @Override
    public void renderHandFirstPerson(HumanoidArm side, PoseStack poseStack, MultiBufferSource buffer, int light,
            LivingEntity wearer, LivingEntityRenderer<?, ?> renderer, float partialTick) {
        OasisFirstPersonSleeve.show();
        Look look = look(wearer, partialTick);
        if (look == null) {
            return;
        }
        RenderType clothType = cloth(look);
        renderArm(suit(look, false), side, poseStack, buffer(buffer, look, clothType, 1), light, wearer, partialTick);
        List<GuardMud> films = GuardMud.on(look.stand(), wearer, partialTick);
        ModRenderTypes.drawLayersOver(clothType, () -> films.forEach(film -> renderArm(mud, side, poseStack,
                buffer(buffer, look, RenderType.entityTranslucent(film.picture()), film.alpha()), light, wearer, partialTick)));
    }

    private static void renderArm(OasisSuitModel<AbstractClientPlayer> suit, HumanoidArm side, PoseStack poseStack, VertexConsumer to,
            int light, LivingEntity wearer, float partialTick) {
        suit.setAllVisible(true);
        FirstPersonModelLayer.setupForFirstPersonRender(ofAnyBody(suit), wearer, partialTick);
        FirstPersonModelLayer.renderArmAndOuter(suit, side, poseStack, to, light, OverlayTexture.NO_OVERLAY,
                0xFFFFFFFF, FirstPersonModelLayer.isRipplesAnimPlaying(suit));
    }

    @SuppressWarnings("unchecked")
    private static HumanoidModel<LivingEntity> ofAnyBody(HumanoidModel<?> model) {
        return (HumanoidModel<LivingEntity>) model;
    }
}
