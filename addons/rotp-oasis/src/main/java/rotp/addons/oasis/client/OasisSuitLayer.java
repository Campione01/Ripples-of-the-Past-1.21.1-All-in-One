package rotp.addons.oasis.client;

import java.util.EnumSet;
import java.util.Set;

import javax.annotation.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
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

    private final OasisSuitModel<AbstractClientPlayer> bare;
    private final OasisSuitModel<AbstractClientPlayer> underLeggings;
    private final boolean slim;

    public OasisSuitLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent,
            OasisSuitModel<AbstractClientPlayer> bare, OasisSuitModel<AbstractClientPlayer> underLeggings, boolean slim) {
        super(parent);
        this.bare = bare;
        this.underLeggings = underLeggings;
        this.slim = slim;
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

    private VertexConsumer cloth(MultiBufferSource buffer, Look look) {
        return AlphaMultiBufferSource.wrap(buffer, look.context().effectiveAlpha())
                .getBuffer(ModRenderTypes.standTranslucent(picture(look, slim), look.context().classicOutline()));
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
        OasisSuitModel<AbstractClientPlayer> suit = leggings ? underLeggings : bare;
        WornPose.copy(body, suit);
        suit.head.visible = body.head.visible;
        suit.body.visible = body.body.visible;
        suit.rightArm.visible = body.rightArm.visible;
        suit.leftArm.visible = body.leftArm.visible;
        suit.rightLeg.visible = body.rightLeg.visible;
        suit.leftLeg.visible = body.leftLeg.visible;
        VertexConsumer cloth = cloth(buffer, look);
        int overlay = LivingEntityRenderer.getOverlayCoords(wearer, 0);
        suit.renderToBuffer(poseStack, cloth, light, overlay, 0xFFFFFFFF);

        // The barrage is a clip of the wearer's own body, and so are the arms it leaves in the air.
        BarrageSwings swings = PreFrameEntityAnimCalc.getBarrageSwings(wearer);
        if (swings != null && swings.hasSmthToRender()) {
            for (BarrageSwings.BarrageSwing swing : swings.barrageSwings) {
                swing.poseAndRender(suit, poseStack, cloth, light, overlay, 0xFFFFFFFF, headPitch);
            }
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
        bare.setAllVisible(true);
        FirstPersonModelLayer.setupForFirstPersonRender(ofAnyBody(bare), wearer, partialTick);
        FirstPersonModelLayer.renderArmAndOuter(bare, side, poseStack, cloth(buffer, look), light, OverlayTexture.NO_OVERLAY,
                0xFFFFFFFF, FirstPersonModelLayer.isRipplesAnimPlaying(bare));
    }

    @SuppressWarnings("unchecked")
    private static HumanoidModel<LivingEntity> ofAnyBody(HumanoidModel<?> model) {
        return (HumanoidModel<LivingEntity>) model;
    }
}
