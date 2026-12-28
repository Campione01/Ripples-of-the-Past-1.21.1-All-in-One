package rotp.addons.chocolatedisco.bracer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;
import rotp.core.client.entityanim.playerbend.IPlayerBendModel;
import rotp.core.client.entityanim.playerbend.PlayerModelBends;
import rotp.core.client.entityrender.ModelUtil;
import rotp.core.client.firstperson.FirstPersonModelLayer;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.mechanics.clothes.ClothesArmorPriority;
import rotp.core.powersystem.standpower.StandPower;

final class BracerLayer<T extends LivingEntity, M extends HumanoidModel<T>>
        extends RenderLayer<T, M> implements FirstPersonModelLayer {
    private static final ResourceLocation TEXTURE =
            BracerClient.id("textures/entity/stand/chocolate_disco_bracer.png");
    private final BracerModel bracer;

    BracerLayer(RenderLayerParent<T, M> parent, BracerModel bracer) {
        super(parent);
        this.bracer = bracer;
    }

    @Override
    public void render(PoseStack stack, MultiBufferSource buffer, int light, T user,
            float limbSwing, float stride, float partialTick, float age, float yaw, float pitch) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getCameraEntity() == user && mc.options.getCameraType().isFirstPerson()) {
            return;
        }
        draw(user, user.getMainArm().getOpposite(), stack, buffer, light, partialTick, false);
    }

    @Override
    public void renderHandFirstPerson(HumanoidArm side, PoseStack stack, MultiBufferSource buffer,
            int light, LivingEntity user, LivingEntityRenderer<?, ?> renderer, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getCameraEntity() == user && mc.options.getCameraType().isFirstPerson()
                && side == user.getMainArm().getOpposite()) {
            draw(user, side, stack, buffer, light, partialTick, true);
        }
    }

    private void draw(LivingEntity user, HumanoidArm side, PoseStack stack, MultiBufferSource buffer,
            int light, float partialTick, boolean firstPerson) {
        BracerPose pose = BracerPose.sample(user, partialTick);
        if (pose == null) {
            return;
        }
        M parent = getParentModel();
        ModelPart arm = FirstPersonModelLayer.getArm(parent, side);
        if (!arm.visible || arm.skipDraw) {
            return;
        }
        StandPower power = StandPower.get(user);
        StandSkin skin = power == null ? null : StandSkinsLoader.getInstance().getSkin(power);
        ResourceLocation texture = skin == null ? TEXTURE : skin.getTexture(TEXTURE);
        stack.pushPose();
        try {
            if (!firstPerson && FirstPersonModelLayer.isRipplesAnimPlaying(parent)
                    && parent instanceof IPlayerBendModel rig) {
                PlayerModelBends.translateToAnimHand1(parent, rig, side, stack);
                arm.translateAndRotate(stack);
                // Follow the forearm vertices, leaving the held item's own offset out.
                ModelPart bend = side == HumanoidArm.LEFT
                        ? rig.jojo_ripples$animLeftArmBend() : rig.jojo_ripples$animRightArmBend();
                bend.translateAndRotate(stack);
                stack.translate(0, -bend.getInitialPose().y / 16, 0);
            }
            else {
                arm.translateAndRotate(stack);
            }
            boolean armored = armored(firstPerson, user.getItemBySlot(EquipmentSlot.CHEST).getItem() instanceof ArmorItem,
                    ClothesArmorPriority.current().showsArmor(user, EquipmentSlot.CHEST));
            boolean slim = ModelUtil.isSlimModel(user);
            toCuff(stack, side, slim, armored, firstPerson);
            bracer.render(stack, buffer.getBuffer(RenderType.entityCutoutNoCull(texture)), light, pose, slim && !armored);
        }
        finally {
            stack.popPose();
        }
    }

    /**
     * The cuff sits on a worn chestplate's sleeve, a quarter wider; under clothes that hide the chestplate (the core's
     * clothes-over-armor setting) it sits on the cloth sleeve as without one.
     */
    static boolean armored(boolean firstPerson, boolean chestArmor, boolean armorShown) {
        return !firstPerson && chestArmor && armorShown;
    }

    /** From the arm's own frame to the cuff's: on the forearm, turned to face the wearer in first person. */
    static void toCuff(PoseStack stack, HumanoidArm side, boolean slim, boolean armored, boolean firstPerson) {
        float offset = slim && !armored ? 0.5F : 1;
        stack.translate((side == HumanoidArm.LEFT ? offset : -offset) / 16, (5 - (slim ? 0.5F : 0)) / 16, 0);
        if (firstPerson) stack.mulPose(Axis.ZP.rotationDegrees(180));
        if (armored) {
            stack.scale(1.25F, 1, 1.25F);
        }
    }
}
