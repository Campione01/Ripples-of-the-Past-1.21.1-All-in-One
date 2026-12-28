package rotp.addons.twentiethcenturyboy.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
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
import rotp.addons.twentiethcenturyboy.TwentiethCenturyBoyAddon;
import rotp.core.client.ClientGlobals;
import rotp.core.client.entityrender.stand.StandOpacityPolicy;
import rotp.core.client.firstperson.FirstPersonModelLayer;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.powersystem.standpower.StandPower;

import static rotp.addons.twentiethcenturyboy.client.TwentiethCenturyBoyClient.*;

final class HarnessLayer<T extends LivingEntity, M extends EntityModel<T>>
        extends RenderLayer<T, M> implements FirstPersonModelLayer {
    private static final ResourceLocation DEFAULT_TEXTURE = STAND.withPath(
            "stand_skins/" + STAND.getPath() + "/assets/" + STAND.getNamespace()
                    + "/textures/entity/" + STAND.getPath() + ".png");
    private final boolean slim;

    HarnessLayer(RenderLayerParent<T, M> parent, boolean slim) {
        super(parent);
        this.slim = slim;
    }

    @Override
    public void render(PoseStack stack, MultiBufferSource buffers, int light, T wearer,
            float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks,
            float netHeadYaw, float headPitch) {
        draw(stack, buffers, light, wearer, partialTick, null);
    }

    @Override
    public void renderHandFirstPerson(HumanoidArm side, PoseStack stack,
            MultiBufferSource buffers, int light, LivingEntity wearer,
            LivingEntityRenderer<?, ?> renderer, float partialTick) {
        Minecraft minecraft = Minecraft.getInstance();
        if (inWorld(wearer) && minecraft.player == wearer && minecraft.getCameraEntity() == wearer
                && minecraft.options.getCameraType().isFirstPerson()) {
            draw(stack, buffers, light, wearer, partialTick, side);
        }
    }

    private void draw(PoseStack stack, MultiBufferSource buffers, int light,
            LivingEntity wearer, float partialTick, HumanoidArm hand) {
        if (!inWorld(wearer) || !ClientGlobals.canSeeStands || !wearer.isAlive()
                || wearer.isInvisible() || wearer.isSpectator()
                || !(getParentModel() instanceof HumanoidModel<?> parent)) {
            return;
        }
        boolean worn = TwentiethCenturyBoyAddon.worn(wearer);
        int release = worn ? 0 : TwentiethCenturyBoyAddon.releaseTicks(wearer);
        if (!worn && release <= 0) {
            return;
        }
        float fade = worn ? 1 : Mth.clamp((release - partialTick) / RELEASE_TICKS, 0, 1);
        int alpha = Math.round(255 * StandOpacityPolicy.apply(fade, wearer));
        if (alpha == 0) {
            return;
        }

        StandSkinsLoader skins = StandSkinsLoader.getInstance();
        if (skins == null) {
            return;
        }
        StandSkin skin = skins.getSkin(StandPower.get(wearer));
        if (skin == null || !STAND.equals(skin.standTypeId)) {
            skin = skins.getDefaultSkin(STAND);
        }
        HarnessModel model = skin == null ? null : skin.getModel(STAND, HarnessModel::new);
        if (model == null) {
            return;
        }

        float age = TwentiethCenturyBoyAddon.defenseTicks(wearer) + (worn ? partialTick : 0);
        float lock = Mth.clamp(age / ENTER_TICKS, 0, 1) * fade;
        float impact = Mth.clamp((TwentiethCenturyBoyAddon.impactTicks(wearer) - partialTick)
                / IMPACT_TICKS, 0, 1);
        int color = alpha << 24 | 0xFFFFFF;
        VertexConsumer vertices = buffers.getBuffer(
                RenderType.entityTranslucentCull(skin.getStandTexture(DEFAULT_TEXTURE)));
        // Vanilla uses full-width armor sleeves on both skin types.
        boolean armored = !wearer.getItemBySlot(EquipmentSlot.CHEST).isEmpty();
        boolean narrow = slim && !armored;
        if (hand != null) {
            model.renderHand(parent, hand, narrow, armored, stack, vertices, light,
                    OverlayTexture.NO_OVERLAY, color);
            return;
        }
        model.pose(parent, narrow, armored, !wearer.getItemBySlot(EquipmentSlot.HEAD).isEmpty(),
                !wearer.getItemBySlot(EquipmentSlot.LEGS).isEmpty(),
                !wearer.getItemBySlot(EquipmentSlot.FEET).isEmpty(), lock, impact);
        model.renderToBuffer(stack, vertices, light, LivingEntityRenderer.getOverlayCoords(wearer, 0), color);
    }
}
